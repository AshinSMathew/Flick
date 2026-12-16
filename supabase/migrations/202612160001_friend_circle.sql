begin;
create schema circle_private;
revoke all on schema circle_private from public, anon, authenticated;

create table circle_private.circles (
  code integer primary key check (code between 100000 and 999999)
);
create table circle_private.members (
  id uuid primary key default gen_random_uuid(),
  device_hash bytea unique not null,
  code integer not null references circle_private.circles,
  username text not null,
  joined date not null
);
create unique index circle_names on circle_private.members(code, lower(username));
create table circle_private.distances (
  member uuid references circle_private.members on delete cascade,
  day date,
  micrometres bigint not null check (micrometres >= 0),
  primary key(member, day)
);
-- Limit code guessing without retaining raw addresses.
create table circle_private.attempts (
  bucket bytea primary key, expires timestamptz not null, hits integer not null
);

create function public.friend_circle(
  device uuid, action text, local_day date, username_input text default null,
  invite integer default null, score_day date default null, distance_um bigint default null
) returns jsonb language plpgsql security definer set search_path = '' as $$
declare
  fingerprint bytea := sha256(uuid_send(device));
  me circle_private.members%rowtype;
  chosen integer;
  tries integer;
  utc_day date := (now() at time zone 'UTC')::date;
  headers jsonb := coalesce(nullif(current_setting('request.headers', true), ''), '{}')::jsonb;
begin
  if device is null or local_day is null or abs(local_day - utc_day) > 1 then
    return '{"error":"clock"}';
  end if;
  perform pg_advisory_xact_lock(hashtext(device::text));
  select * into me from circle_private.members where device_hash = fingerprint;
  if action = 'leave' then
    if me.id is not null then
      perform 1 from circle_private.circles where code = me.code for update;
      delete from circle_private.members where id = me.id;
      delete from circle_private.circles c where c.code = me.code
        and not exists (select from circle_private.members m where m.code = c.code);
    end if;
    return '{}';
  end if;

  if me.id is null and action in ('create','join') then
    username_input := btrim(username_input);
    if username_input is null or username_input !~ '^[A-Za-z0-9_.-]{2,24}$' then
      return '{"error":"name"}';
    end if;
    delete from circle_private.attempts where expires <= now();
    insert into circle_private.attempts as a values (
      sha256(convert_to(coalesce(headers->>'cf-connecting-ip', headers->>'x-real-ip',
        headers->>'x-forwarded-for', 'local') || date_trunc('hour', now())::text, 'UTF8')),
      now() + interval '1 hour', 1)
      on conflict (bucket) do update set hits = a.hits + 1 returning hits into tries;
    if tries > 30 then return '{"error":"limit"}'; end if;
    if action = 'create' then
      for i in 1..32 loop
        chosen := 100000 + floor(random()*900000)::integer;
        insert into circle_private.circles values (chosen) on conflict do nothing;
        exit when found;
        chosen := null;
      end loop;
      if chosen is null then return '{"error":"limit"}'; end if;
    else
      select code into chosen from circle_private.circles where code = invite for update;
      if chosen is null then return '{"error":"invite"}'; end if;
    end if;
    insert into circle_private.members(device_hash,code,username,joined)
      values(fingerprint,chosen,username_input,local_day)
      on conflict do nothing returning * into me;
    if me.id is null then return '{"error":"taken"}'; end if;
  end if;
  if me.id is null then return '{"error":"missing"}'; end if;

  if action = 'submit' then
    if score_day is null or score_day < greatest(me.joined, local_day - 7)
       or score_day >= local_day or distance_um is null or distance_um < 0 then
      return '{"error":"day"}';
    end if;
    insert into circle_private.distances values(me.id,score_day,distance_um)
      on conflict (member,day) do nothing;
    delete from circle_private.distances where day < utc_day - 8;
    return '{}';
  end if;
  score_day := coalesce(score_day,local_day - 1);
  if score_day < local_day - 7 or score_day >= local_day then return '{"error":"day"}'; end if;
  return jsonb_build_object('code',me.code,'id',me.id,'joined',me.joined,
    'members', (select jsonb_agg(jsonb_build_object('name',m.username,'self',m.id=me.id,
      'total',d.micrometres) order by d.micrometres nulls last, lower(m.username))
      from circle_private.members m left join circle_private.distances d
        on d.member = m.id and d.day = score_day where m.code = me.code));
end;
$$;
revoke all on function public.friend_circle(uuid,text,date,text,integer,date,bigint) from public, authenticated;
grant execute on function public.friend_circle(uuid,text,date,text,integer,date,bigint) to anon;
commit;
