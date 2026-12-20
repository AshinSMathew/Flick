-- New installs and legacy Circle upgrades: run the whole file as the project owner.
-- Existing installs: run the CIRCLE WINNER UPGRADE block, then GLOBAL UPGRADE to EOF.
begin;
create schema if not exists circle_guard;
revoke all on schema circle_guard from public, anon, authenticated;

-- Only the hash is public. The random installation secret stays in the request header.
create or replace function circle_guard.device() returns text language sql stable as $$
  select encode(sha256(convert_to(
    (current_setting('request.headers',true)::jsonb->>'x-circle-device')::uuid::text,
    'UTF8')), 'hex')
$$;
create or replace function circle_guard.today() returns date language sql stable as $$
  select (current_setting('request.headers',true)::jsonb->>'x-circle-day')::date
$$;

create table if not exists public.circle_members (
  id text primary key default circle_guard.device(),
  code integer not null check (code between 100000 and 999999),
  username text not null check (username ~ '^[A-Za-z0-9_.-]{2,24}$'),
  joined date not null default circle_guard.today(),
  creating boolean not null
);

-- Preserve existing memberships and give unnamed circles a default title.
alter table public.circle_members add column if not exists circle_name text;
update public.circle_members set circle_name='Circle ' || code where circle_name is null;
alter table public.circle_members alter column circle_name set not null;

create unique index if not exists circle_taken on public.circle_members(code,lower(username));

create table if not exists public.circle_distances (
  member text default circle_guard.device() references public.circle_members on delete cascade,
  day date,
  distance bigint not null check (distance between 0 and 1000000000000000),
  primary key (member,day)
);
create index if not exists circle_days on public.circle_distances(day);

create table if not exists public.circle_results (
  code integer,
  week_start date,
  winner text,
  total bigint,
  primary key (code,week_start)
);

create or replace function circle_guard.my_code() returns integer language sql stable
security definer set search_path='' as $$
  select code from public.circle_members where id=circle_guard.device()
$$;

alter table public.circle_members enable row level security;
alter table public.circle_distances enable row level security;
alter table public.circle_results enable row level security;
revoke all on public.circle_members,public.circle_distances,public.circle_results from public,anon,authenticated;
grant select on public.circle_members,public.circle_distances,public.circle_results to anon;
grant insert (code,username,creating,circle_name), delete on public.circle_members to anon;
grant insert (day,distance) on public.circle_distances to anon;
grant insert (week_start) on public.circle_results to anon;

drop policy if exists peers on public.circle_members;
create policy peers on public.circle_members for select to anon using (code=circle_guard.my_code());
drop policy if exists enroll on public.circle_members;
create policy enroll on public.circle_members for insert to anon with check (id=circle_guard.device());
drop policy if exists leave_self on public.circle_members;
create policy leave_self on public.circle_members for delete to anon using (id=circle_guard.device());
drop policy if exists scores on public.circle_distances;
create policy scores on public.circle_distances for select to anon using (
  exists (select from public.circle_members where id=member)
);
drop policy if exists submit on public.circle_distances;
create policy submit on public.circle_distances for insert to anon with check (
  member=circle_guard.device() and abs(circle_guard.today()-(now() at time zone 'UTC')::date)<=1
  and day between circle_guard.today()-7 and circle_guard.today()-1
  and exists (select from public.circle_members where id=member and joined<=day)
);
drop policy if exists results on public.circle_results;
create policy results on public.circle_results for select to anon using (code=circle_guard.my_code());
drop policy if exists close_week on public.circle_results;
create policy close_week on public.circle_results for insert to anon with check (code=circle_guard.my_code());

-- Serialize competing creates and joins. Keep failed invite attempts out of the public API.
create table if not exists circle_guard.attempts (bucket bytea primary key, expires timestamptz, hits integer);
alter table circle_guard.attempts enable row level security;
revoke all on circle_guard.attempts from public,anon,authenticated;
-- CIRCLE WINNER UPGRADE (existing guard_leave trigger calls this function)
create or replace function circle_guard.membership() returns trigger language plpgsql
security definer set search_path='' as $$
declare
  headers jsonb := current_setting('request.headers',true)::jsonb;
  tries integer;
  size integer;
begin
  if tg_op='DELETE' then
    perform pg_advisory_xact_lock(old.code);
    if exists(select from public.circle_members where code=old.code) then
      -- Keep the finalized week. Spaces are invalid in member usernames.
      update public.circle_results set winner='Former member', total=null
        where code=old.code and winner=old.username;
    else
      -- A new circle may reuse this code.
      delete from public.circle_results where code=old.code;
    end if;
    return old;
  end if;
  if abs(new.joined-(now() at time zone 'UTC')::date)>1 then raise exception 'circle_clock'; end if;
  delete from circle_guard.attempts where expires<=now();
  insert into circle_guard.attempts as a values (
    sha256(convert_to(coalesce(headers->>'cf-connecting-ip', headers->>'x-real-ip',
      headers->>'x-forwarded-for','local') || date_trunc('hour',now())::text,'UTF8')),
    now()+interval '1 hour',1)
    on conflict(bucket) do update set hits=a.hits+1 returning hits into tries;
  if tries>30 then raise exception 'circle_limit'; end if;
  perform pg_advisory_xact_lock(new.code);
  select count(*) into size from public.circle_members where code=new.code;
  if new.creating and size>0 then return null; end if;
  if not new.creating and size=0 then return null; end if;
  if size>=100 then raise exception 'circle_limit'; end if;

  -- A join always inherits the stored circle name.
  if new.creating then
    new.circle_name := coalesce(nullif(btrim(new.circle_name),''), 'Circle ' || new.code);
  else
    select circle_name into strict new.circle_name from public.circle_members
      where code=new.code limit 1;
  end if;
  if length(new.circle_name)>40 or new.circle_name ~ '[[:cntrl:]]' then
    raise exception 'Invalid circle name';
  end if;
  return new;
end $$;

-- END CIRCLE WINNER UPGRADE

-- Retire the separate naming trigger used by the two-file setup.
drop trigger if exists name_circle on public.circle_members;
drop function if exists circle_guard.assign_name();
create or replace trigger guard_join before insert on public.circle_members
  for each row execute function circle_guard.membership();
create or replace trigger guard_leave after delete on public.circle_members
  for each row execute function circle_guard.membership();

-- A phone may request a result but cannot choose its winner or submit a forged total.
create or replace function circle_guard.freeze_result() returns trigger language plpgsql
security definer set search_path='' as $$
declare
  utc_day date := (now() at time zone 'UTC')::date;
  finish date := new.week_start+7;
begin
  new.code := circle_guard.my_code();
  if new.code is null then raise exception 'circle_missing'; end if;
  if extract(dow from finish)<>0 or finish not between utc_day-7 and utc_day+1
     or finish>circle_guard.today() then raise exception 'circle_clock'; end if;
  perform pg_advisory_xact_lock(new.code);
  if utc_day<finish+1 and exists (
    select from public.circle_members m where m.code=new.code and m.joined<finish
      and not exists(select from public.circle_distances d where d.member=m.id and d.day=finish-1)
  ) then raise exception 'circle_pending'; end if;
  select m.username,sum(d.distance) into new.winner,new.total
    from public.circle_members m join public.circle_distances d on m.id=d.member
    where m.code=new.code and d.day>=new.week_start and d.day<finish
    group by m.id having sum(d.distance)>0
    order by sum(d.distance) desc,lower(m.username) collate "C" limit 1;
  return new;
end $$;
create or replace trigger shared_result before insert on public.circle_results
  for each row execute function circle_guard.freeze_result();

create or replace function circle_guard.expire() returns trigger language plpgsql
security definer set search_path='' as $$
begin
  delete from public.circle_distances where day<(now() at time zone 'UTC')::date-14;
  delete from public.circle_results where week_start<(now() at time zone 'UTC')::date-14;
  return null;
end $$;
create or replace trigger trim_history after insert on public.circle_distances
  for each statement execute function circle_guard.expire();

commit;

-- GLOBAL UPGRADE
-- Standalone for the current REST schema. No Circle policies, triggers or scores are replaced.
begin;
-- The existing membership trigger and the new RPC run as the table owner.
-- No API role needs direct access to rate-limit counters.
alter table circle_guard.attempts enable row level security;
revoke all on circle_guard.attempts from public,anon,authenticated;
create index if not exists attempt_expiry on circle_guard.attempts(expires);

-- Global Leaderboard. Only the API below can access these private tables.
create table if not exists circle_guard.global_players (
  player text primary key,
  username text not null check(username ~ '^[A-Za-z0-9_.-]{2,24}$'),
  country text not null,
  joined date not null
);
-- One row per week. Each set bit acknowledges a completed local date (Sunday = bit 0).
-- No second copy of individual daily distances or app-level statistics.
create table if not exists circle_guard.global_scores (
  week date not null,
  player text references circle_guard.global_players on delete cascade,
  entry bigint generated always as identity,
  days integer not null check(days between 1 and 127),
  total bigint not null check(total >= 0),
  synced timestamptz not null,
  review boolean not null default false,
  final_rank bigint,
  primary key (player,week)
);
create index if not exists global_order on circle_guard.global_scores(week,total desc,entry);
create index if not exists global_unfrozen on circle_guard.global_scores(week) where final_rank is null;
alter table circle_guard.global_players enable row level security;
alter table circle_guard.global_scores enable row level security;
revoke all on circle_guard.global_players,circle_guard.global_scores from public,anon,authenticated;

-- One public result per completed week. Keep the winning profile as it was
-- at finalization, independently of later profile edits or score retention.
create table if not exists circle_guard.global_winners (
  week date primary key,
  player text references circle_guard.global_players,
  username text,
  country text,
  check ((player is null) = (username is null) and (player is null) = (country is null))
);
alter table circle_guard.global_winners enable row level security;
revoke all on circle_guard.global_winners from public,anon,authenticated;
create index if not exists global_winner_player on circle_guard.global_winners(player);

-- Opaque report references cannot authorize membership or score changes.
alter table circle_guard.global_players add column if not exists safety_ref uuid not null default gen_random_uuid();
create unique index if not exists global_safety_ref on circle_guard.global_players(safety_ref);

create table if not exists circle_guard.reports (
  id bigint generated always as identity primary key,
  created timestamptz not null default now(),
  reporter text not null,
  subject text not null,
  category text not null check(category in ('global','winner','member','circle')),
  content text not null,
  reason text not null check(reason in ('Abuse','Impersonation','Spam','Other')),
  decision text check(decision in ('dismiss','remove')),
  unique(reporter,subject,category,content)
);
alter table circle_guard.reports enable row level security;
revoke all on circle_guard.reports from public,anon,authenticated;
create index if not exists reports_age on circle_guard.reports(created);
create index if not exists reports_actions on circle_guard.reports(subject) where decision='remove';

-- Read the reported value on the server. A client cannot submit arbitrary report text.
create or replace function public.flick_report(kind text, reference text, reason_code text, winning_week date default null)
returns jsonb language plpgsql security definer set search_path='' as $$
declare
  actor text := circle_guard.device();
  target text;
  evidence text;
  network text := current_setting('request.headers',true)::jsonb->>'x-forwarded-for';
  hits_now integer;
begin
  if actor is null or reference is null or length(reference)>64 or reason_code is null or
     reason_code not in ('Abuse','Impersonation','Spam','Other') then return '{"error":"invalid"}'; end if;
  insert into circle_guard.attempts as a values(
    sha256(convert_to('reports:'||coalesce(split_part(network,',',1),actor)||date_trunc('hour',now())::text,'UTF8')),
    now()+interval '1 hour',1)
    on conflict(bucket) do update set hits=a.hits+1 returning hits into hits_now;
  if hits_now>60 then return '{"error":"limit"}'; end if;
  if kind='member' then
    select id,username into target,evidence from public.circle_members
    where code=circle_guard.my_code() and username=reference;
  elsif kind='circle' then
    select 'circle:'||code,circle_name into target,evidence from public.circle_members where id=actor;
  elsif kind='global' and exists(select from circle_guard.global_players where player=actor) then
    select player,username into target,evidence from circle_guard.global_players where safety_ref=reference::uuid;
  elsif kind='winner' then
    select p.player,h.username into target,evidence from circle_guard.global_winners h
    join circle_guard.global_players p using(player) where week=winning_week and p.safety_ref=reference::uuid;
  end if;
  if target is null then return '{"error":"missing"}'; end if;
  insert into circle_guard.reports(reporter,subject,category,content,reason)
    values(actor,target,kind,evidence,reason_code) on conflict do nothing;
  return '{"ok":true}';
end $$;
revoke all on function public.flick_report(text,text,text,date) from public,anon,authenticated;
grant execute on function public.flick_report(text,text,text,date) to anon;

create or replace function circle_guard.check_submission() returns trigger
language plpgsql security definer set search_path='' as $$
declare
  actor text := circle_guard.device();
begin
  if lower(new.username) in ('admin','moderator','flick','flicksupport','flickofficial','flickadmin')
    or exists(select from circle_guard.reports where subject=actor and decision='remove' and category<>'circle')
    then raise exception 'circle_profile'; end if;
  return new;
end $$;
create or replace trigger validate_profile before insert or update of username on circle_guard.global_players
  for each row execute function circle_guard.check_submission();
create or replace trigger validate_member before insert or update of username on public.circle_members
  for each row execute function circle_guard.check_submission();

-- Recover already published first places without promoting runners-up.
insert into circle_guard.global_winners(week,player,username,country)
select s.week,s.player,p.username,p.country from circle_guard.global_scores s
join circle_guard.global_players p using(player) where s.final_rank=1
on conflict(week) do nothing;

-- Freeze on first access after Tuesday 00:00 UTC. Also run before a departure,
-- so deleting a participant never renumbers published results.
create or replace function circle_guard.freeze_global(w date) returns void
language plpgsql set search_path='' as $$
begin
  if (clock_timestamp() at time zone 'UTC')::date < w+9 or
     not exists(select from circle_guard.global_scores where week=w and final_rank is null) then return; end if;
  perform pg_advisory_xact_lock(41827,w-date '2000-01-01');
  with places as (
    select player,row_number() over(order by total desc,entry) as n
    from circle_guard.global_scores where week=w
  )
  update circle_guard.global_scores s set final_rank=p.n from places p
    where s.week=w and s.final_rank is null and s.player=p.player;
  insert into circle_guard.global_winners(week,player,username,country)
  select w,s.player,p.username,p.country from circle_guard.global_scores s
  join circle_guard.global_players p using(player) where s.week=w and s.final_rank=1
  on conflict(week) do nothing;
end $$;

-- Only a trusted database operator may resolve reports, never the mobile client.
create or replace function circle_guard.review_report(report_id bigint, action text) returns void
language plpgsql security invoker set search_path='' as $$
declare
  r circle_guard.reports%rowtype;
  w date;
begin
  if action is null or action not in ('dismiss','remove') then raise exception 'Invalid decision'; end if;
  select * into strict r from circle_guard.reports where id=report_id and decision is null for update;
  if action='remove' then
    if r.category='circle' then
      update public.circle_members set circle_name='Circle '||code
        where code=split_part(r.subject,':',2)::integer and circle_name=r.content;
    elsif r.category='member' then
      delete from public.circle_members where id=r.subject;
    else
      perform pg_advisory_xact_lock(41828,hashtext(r.subject));
      for w in select week from circle_guard.global_scores where player=r.subject and final_rank is null order by week
      loop perform circle_guard.freeze_global(w); end loop;
      update circle_guard.global_winners set player=null,username=null,country=null where player=r.subject;
      delete from circle_guard.global_players where player=r.subject;
    end if;
  end if;
  update circle_guard.reports set decision=action where id=report_id;
end $$;
revoke all on function circle_guard.review_report(bigint,text) from public,anon,authenticated;

create or replace function public.global_leaderboard(
  operation text, display_name text default null, country_code text default null,
  score_day date default null, distance_um bigint default null,
  target_week date default null, page_offset integer default 0
) returns jsonb language plpgsql security definer set search_path='' as $$
declare
  uid text := circle_guard.device();
  today date := circle_guard.today();
  utc_now timestamp := clock_timestamp() at time zone 'UTC';
  current_sunday date := utc_now::date - extract(dow from utc_now)::int;
  w date := coalesce(target_week,current_sunday);
  closed boolean;
  me circle_guard.global_players%rowtype;
  bitmask int;
  payload jsonb;
  hits_now int;
  headers jsonb := current_setting('request.headers',true)::jsonb;
  bucket_id bytea;
  device_bucket bytea;
  network text := coalesce(headers->>'cf-connecting-ip',headers->>'x-real-ip',
                          split_part(headers->>'x-forwarded-for',',',1));
begin
  if uid is null or operation is null or operation not in ('join','profile','leave','submit','read','hall') then
    return '{"error":"unauthorized"}';
  end if;
  -- Short-lived, separate network and installation budgets. Leave is always available.
  if operation <> 'leave' then
    device_bucket := sha256(convert_to('global:'||uid||date_trunc('minute',utc_now)::text,'UTF8'));
    foreach bucket_id in array array[
      device_bucket,
      sha256(convert_to('network:'||coalesce(network,uid)||date_trunc('minute',utc_now)::text,'UTF8'))
    ] loop
      insert into circle_guard.attempts as a values(bucket_id,now()+interval '2 minutes',1)
      on conflict(bucket) do update set hits=a.hits+1 returning hits into hits_now;
      if hits_now > (case when bucket_id=device_bucket
                          then 60 else 600 end) then return '{"error":"limit"}'; end if;
    end loop;
    if random()<0.02 then delete from circle_guard.attempts where expires<now(); end if;
  end if;
  -- Visitors can see only finalized winners, without enrolling or reading member data.
  if operation='hall' then
    if page_offset is null or page_offset<0 or page_offset%25<>0 then return '{"error":"invalid"}'; end if;
    for w in select distinct week from circle_guard.global_scores
      where final_rank is null and week <= utc_now::date-9 order by week
    loop perform circle_guard.freeze_global(w); end loop;
    select jsonb_build_object('winners',coalesce(jsonb_agg(
        jsonb_build_object('week',week,'name',username,'country',country,'ref',safety_ref) order by week desc
      ),'[]'::jsonb)) into payload
    -- Week 1 starts with the v1.3.0 launch week. Row 26 signals another page.
    from (select week,h.username,h.country,p.safety_ref from circle_guard.global_winners h left join circle_guard.global_players p using(player)
          where week between date '2026-12-13' and utc_now::date-9
          order by week desc limit 26 offset page_offset) winners;
    return payload;
  end if;
  if operation <> 'read' then perform pg_advisory_xact_lock(41828,hashtext(uid)); end if;
  select * into me from circle_guard.global_players where player=uid;
  if me.player is not null and operation in ('join','profile','leave') then
    for w in select week from circle_guard.global_scores where player=uid
      and final_rank is null and week<=utc_now::date-9 order by week
    loop perform circle_guard.freeze_global(w); end loop;
  end if;
  if operation='leave' then
    update circle_guard.global_winners set player=null,username=null,country=null where player=uid;
    delete from circle_guard.global_players where player=uid;
    return '{"ok":true}';
  end if;
  if operation<>'join' and me.player is null then return '{"error":"missing"}'; end if;

  if operation in ('join','submit') and (today is null or today not between
      (utc_now-interval '12 hours')::date and (utc_now+interval '14 hours')::date)
    then return '{"error":"clock"}'; end if;
  if operation in ('join','profile') then
    -- ISO 3166-1 alpha-2, generated from java.util.Locale.getISOCountries().
    if display_name is null or display_name !~ '^[A-Za-z0-9_.-]{2,24}$'
       or country_code is null or country_code <> all(string_to_array(
       'AD AE AF AG AI AL AM AO AQ AR AS AT AU AW AX AZ BA BB BD BE BF BG BH BI BJ BL BM BN BO BQ BR BS BT BV BW BY BZ CA CC CD CF CG CH CI CK CL CM CN CO CR CU CV CW CX CY CZ DE DJ DK DM DO DZ EC EE EG EH ER ES ET FI FJ FK FM FO FR GA GB GD GE GF GG GH GI GL GM GN GP GQ GR GS GT GU GW GY HK HM HN HR HT HU ID IE IL IM IN IO IQ IR IS IT JE JM JO JP KE KG KH KI KM KN KP KR KW KY KZ LA LB LC LI LK LR LS LT LU LV LY MA MC MD ME MF MG MH MK ML MM MN MO MP MQ MR MS MT MU MV MW MX MY MZ NA NC NE NF NG NI NL NO NP NR NU NZ OM PA PE PF PG PH PK PL PM PN PR PS PT PW PY QA RE RO RS RU RW SA SB SC SD SE SG SH SI SJ SK SL SM SN SO SR SS ST SV SX SY SZ TC TD TF TG TH TJ TK TL TM TN TO TR TT TV TW TZ UA UG UM US UY UZ VA VC VE VG VI VN VU WF WS YE YT ZA ZM ZW', ' '))
      then return '{"error":"profile"}'; end if;
    insert into circle_guard.global_players(player,username,country,joined) values(uid,display_name,country_code,today)
      on conflict(player) do update set username=excluded.username,country=excluded.country
      returning * into me;
    return jsonb_build_object('joined',me.joined);
  end if;

  if operation='submit' then
    if score_day is null or not isfinite(score_day) or score_day>=today or score_day<me.joined
       or distance_um is null or distance_um<0 then return '{"error":"invalid"}'; end if;
    w := score_day-extract(dow from score_day)::int;
    perform pg_advisory_xact_lock_shared(41827,w-date '2000-01-01');
    if (clock_timestamp() at time zone 'UTC')::date >= w+9 then return '{"expired":true}'; end if;
    -- Same corruption guard as Circle (one million km/day). Flag >1 m/s averaged
    -- over 24 hours for review without automatically excluding the score.
    if distance_um>1000000000000000 then return '{"error":"invalid"}'; end if;
    bitmask := 1 << (score_day-w);
    insert into circle_guard.global_scores as s(week,player,days,total,synced,review)
      values(w,uid,bitmask,distance_um,clock_timestamp(),distance_um>86400000000)
      on conflict(player,week) do update set days=s.days|excluded.days,
        total=s.total+excluded.total,synced=excluded.synced,review=s.review or excluded.review
      where (s.days & excluded.days)=0 and s.final_rank is null;
    return '{"ok":true}';
  end if;

  if w is null or not isfinite(w) or extract(dow from w)<>0 or w>current_sunday
     or page_offset is null or page_offset<0 or page_offset%25<>0 then return '{"error":"invalid"}'; end if;
  closed := utc_now::date>=w+9;
  if w<current_sunday and not closed then
    return jsonb_build_object('week',w,'pending',true);
  end if;
  if closed then perform circle_guard.freeze_global(w); end if;

  -- Fetch only the requested page, podium and personal row from the ordering index.
  with slice as (
    select * from circle_guard.global_scores where week=w
      order by total desc,entry limit 25 offset page_offset
  ), podium as (
    select * from circle_guard.global_scores where week=w order by total desc,entry limit 3
  ), chosen as (
    select 'rows' as part,player,total,coalesce(final_rank,page_offset+row_number() over(order by total desc,entry)) as place from slice
    union all
    select 'top',player,total,coalesce(final_rank,row_number() over(order by total desc,entry)) from podium
    union all
    select 'mine',s.player,s.total,coalesce(s.final_rank,1+(select count(*) from circle_guard.global_scores x
      where x.week=w and (x.total>s.total or (x.total=s.total and x.entry<s.entry))))
    from circle_guard.global_scores s where s.week=w and s.player=uid
  ), ranked as (
    select part,place,jsonb_build_object('rank',place,'ref',p.safety_ref,'name',p.username,'country',p.country,'distance',c.total) as item
      from chosen c join circle_guard.global_players p using(player)
  )
  select jsonb_build_object('week',w,'final',closed,'checked',floor(extract(epoch from clock_timestamp())*1000)::bigint,
    'count',(select count(*) from circle_guard.global_scores where week=w),
    'rows',coalesce(jsonb_agg(item order by place) filter(where part='rows'),'[]'::jsonb),
    'top',coalesce(jsonb_agg(item order by place) filter(where part='top' and place<=3),'[]'::jsonb),
    'mine',(select item from ranked where part='mine')) into payload from ranked;
  return payload;
end $$;

revoke all on function public.global_leaderboard(text,text,text,date,bigint,date,integer) from public,anon,authenticated;
grant execute on function public.global_leaderboard(text,text,text,date,bigint,date,integer) to anon;

-- Run independently of phone uploads. Global results close on Tuesday (Sunday + 9).
-- Retain the full standings for 30 days after that cutoff, including late uploads.
create or replace function circle_guard.retire_scores() returns void
language plpgsql security invoker set search_path='' as $$
declare
  today_utc date := (now() at time zone 'UTC')::date;
  w date;
begin
  -- Finalize even if nobody opens the leaderboard. The archive and purge share
  -- one transaction, so an archive failure cannot lose a week's standings.
  for w in select distinct week from circle_guard.global_scores
    where final_rank is null and week <= today_utc - 9 order by week
  loop
    perform circle_guard.freeze_global(w);
  end loop;

  -- A winner who left before the Hall upgrade may already be absent.
  -- Preserve that week anonymously rather than awarding it to second place.
  insert into circle_guard.global_winners(week)
  select s.week from circle_guard.global_scores s
  where s.week <= today_utc - 9 - 30
    and not exists (select 1 from circle_guard.global_winners h where h.week=s.week)
  group by s.week having count(s.final_rank)=count(*) and min(s.final_rank)>1
  on conflict(week) do nothing;

  delete from circle_guard.global_scores s
  using circle_guard.global_winners h
  where s.week=h.week and s.week <= today_utc - 9 - 30 and s.final_rank is not null;

  delete from circle_guard.reports where created <= now() - interval '90 days';
  -- Match the existing Circle upload trigger even during inactive periods.
  delete from public.circle_distances where day < today_utc - 14;
  delete from public.circle_results where week_start < today_utc - 14;
  delete from circle_guard.attempts where expires <= now();
end $$;
revoke all on function circle_guard.retire_scores() from public,anon,authenticated;

-- Supabase Cron replaces a job of the same name when this upgrade is rerun.
create extension if not exists pg_cron with schema pg_catalog;
select cron.schedule('flick-retire-scores', '15 0 * * *', 'select circle_guard.retire_scores()');

notify pgrst, 'reload schema';
commit;
