-- Run this entire file in Supabase SQL Editor for new or existing REST databases.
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
create or replace function circle_guard.membership() returns trigger language plpgsql
security definer set search_path='' as $$
declare
  headers jsonb := current_setting('request.headers',true)::jsonb;
  tries integer;
  size integer;
begin
  if tg_op='DELETE' then
    perform pg_advisory_xact_lock(old.code);
    delete from public.circle_results where code=old.code and
      (winner=old.username or not exists(select from public.circle_members where code=old.code));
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

notify pgrst, 'reload schema';
commit;
