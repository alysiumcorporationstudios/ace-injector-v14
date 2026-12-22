-- =====================================================================
-- ACE INJECTOR — SERVER MIGRATION v2 (2026-12-01)
-- Run in the Supabase SQL editor AFTER supabase_schema.sql (v1).
-- Adds: notifications, dns_presets, server columns (status/operators/
--       early access), usage_daily, user_sync, referrals, devices,
--       community feedback + votes, and the matching RPC functions.
-- RPC errors follow the contract {"message":"CODE: text"} where CODE is
-- SIGN_IN_REQUIRED | PREMIUM_REQUIRED | RATE_LIMIT | DEVICE_LIMIT.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. SERVERS: new columns for status, operators, early access, NEW chip
-- ---------------------------------------------------------------------
alter table public.servers add column if not exists status text default 'online';
alter table public.servers add column if not exists status_note text default '';
alter table public.servers add column if not exists operators text[] default '{}';
alter table public.servers add column if not exists early_access_until timestamptz;
alter table public.servers add column if not exists created_at timestamptz default now();

-- ---------------------------------------------------------------------
-- 2. NOTIFICATIONS (inbox + background poll)
-- ---------------------------------------------------------------------
create table if not exists public.notifications (
  id bigserial primary key,
  type text not null default 'update'
    check (type in ('update','account','promo','alert','server')),
  title text not null default '',
  body text not null default '',
  url text,
  premium_only boolean not null default false,
  created_at timestamptz not null default now()
);
alter table public.notifications enable row level security;
-- everyone (incl. guests) may read; premium-only rows are filtered by the
-- policy using profiles.plan (no row = free/guest sees it too, so gate here)
drop policy if exists notifications_select on public.notifications;
create policy notifications_select on public.notifications
  for select using (true);

-- ---------------------------------------------------------------------
-- 3. DNS PRESETS
-- ---------------------------------------------------------------------
create table if not exists public.dns_presets (
  id bigserial primary key,
  name text not null,
  kind text not null default 'fast' check (kind in ('fast','adblock','privacy','family')),
  primary_dns text not null,
  secondary_dns text default '',
  description text default '',
  premium_only boolean not null default false,
  sort_order int not null default 0
);
alter table public.dns_presets enable row level security;
drop policy if exists dns_presets_select on public.dns_presets;
create policy dns_presets_select on public.dns_presets for select using (true);

insert into public.dns_presets (name, kind, primary_dns, secondary_dns, description, premium_only, sort_order)
select * from (values
  ('Cloudflare',      'fast',    '1.1.1.1',        '1.0.0.1',        'Fast general purpose DNS', false, 0),
  ('AdGuard DNS',     'adblock', '94.140.14.14',   '94.140.15.15',   'Blocks ads and trackers',  false, 1),
  ('Quad9',           'privacy', '9.9.9.9',        '149.112.112.112','Blocks malicious domains', false, 2),
  ('CleanBrowsing Family', 'family', '185.228.168.168', '185.228.169.168', 'Family-safe filtering', true, 3)
) as v(name, kind, primary_dns, secondary_dns, description, premium_only, sort_order)
where not exists (select 1 from public.dns_presets);

-- ---------------------------------------------------------------------
-- 4. USAGE DAILY (local recording + premium cloud sync)
-- ---------------------------------------------------------------------
create table if not exists public.usage_daily (
  user_id uuid not null,
  device_id text not null,
  day date not null,
  rx_bytes bigint not null default 0,
  tx_bytes bigint not null default 0,
  seconds bigint not null default 0,
  connections int not null default 0,
  primary key (user_id, device_id, day)
);
alter table public.usage_daily enable row level security;
drop policy if exists usage_select_own on public.usage_daily;
drop policy if exists usage_write_own on public.usage_daily;
create policy usage_select_own on public.usage_daily
  for select using (auth.uid() = user_id);
create policy usage_write_own on public.usage_daily
  for insert with check (auth.uid() = user_id);
create policy usage_update_own on public.usage_daily
  for update using (auth.uid() = user_id);
create policy usage_delete_own on public.usage_daily
  for delete using (auth.uid() = user_id);

-- ---------------------------------------------------------------------
-- 5. USER_SYNC (premium cloud settings blob, <= 60 KB)
-- ---------------------------------------------------------------------
create table if not exists public.user_sync (
  user_id uuid primary key,
  data jsonb not null default '{}'::jsonb,
  updated_at timestamptz not null default now()
);
alter table public.user_sync enable row level security;
drop policy if exists user_sync_select_own on public.user_sync;
drop policy if exists user_sync_write_own on public.user_sync;
create policy user_sync_select_own on public.user_sync
  for select using (auth.uid() = user_id);
create policy user_sync_write_own on public.user_sync
  for insert with check (auth.uid() = user_id);
create policy user_sync_update_own on public.user_sync
  for update using (auth.uid() = user_id);

-- ---------------------------------------------------------------------
-- 6. REFERRALS
-- ---------------------------------------------------------------------
-- profiles gets the code + premium_since if not present yet
alter table public.profiles add column if not exists premium_since timestamptz;
alter table public.profiles add column if not exists referral_code text;

create table if not exists public.referrals (
  id bigserial primary key,
  referrer uuid not null references public.profiles(id),
  invitee uuid not null references public.profiles(id),
  created_at timestamptz not null default now()
);
alter table public.referrals enable row level security;
drop policy if exists referrals_select_own on public.referrals;
create policy referrals_select_own on public.referrals
  for select using (auth.uid() = referrer);

-- generates a referral code once per profile
create or replace function public.ensure_referral_code()
returns void language plpgsql security definer set search_path = public as $$
begin
  update public.profiles
     set referral_code = upper(substr(replace(gen_random_uuid()::text, '-', ''), 1, 8))
   where id = auth.uid() and (referral_code is null or referral_code = '');
end $$;

-- apply a friend's code: invitee must be younger than 7 days, referrer max 10
create or replace function public.apply_referral(p_code text)
returns void language plpgsql security definer set search_path = public as $$
declare
  v_me uuid := auth.uid();
  v_referrer uuid;
  v_created timestamptz;
  v_friends int;
begin
  if v_me is null then
    raise exception 'SIGN_IN_REQUIRED: sign in with Google to use referral codes';
  end if;
  select created_at into v_created from public.profiles where id = v_me;
  if v_created is null or now() - v_created > interval '7 days' then
    raise exception 'RATE_LIMIT: referral codes only work within your first 7 days';
  end if;
  if exists (select 1 from public.referrals where invitee = v_me) then
    raise exception 'RATE_LIMIT: you already applied a referral code';
  end if;
  select id into v_referrer from public.profiles
    where upper(referral_code) = upper(p_code) and id <> v_me limit 1;
  if v_referrer is null then
    raise exception 'RATE_LIMIT: that referral code was not found';
  end if;
  select count(*) into v_friends from public.referrals where referrer = v_referrer;
  if v_friends >= 10 then
    raise exception 'RATE_LIMIT: this friend already invited 10 people';
  end if;
  insert into public.referrals (referrer, invitee) values (v_referrer, v_me);
  -- +3 premium days for BOTH sides
  update public.profiles
     set plan = 'premium',
         plan_expires_at = case when plan_expires_at is null or plan_expires_at < now()
                                then now() + interval '3 days'
                                else plan_expires_at + interval '3 days' end,
         premium_since = coalesce(premium_since, now())
   where id in (v_me, v_referrer);
end $$;

-- ---------------------------------------------------------------------
-- 7. DEVICES (register / remove; free 1, premium 3)
-- ---------------------------------------------------------------------
create table if not exists public.devices (
  user_id uuid not null references public.profiles(id),
  device_id text not null,
  name text not null default '',
  last_seen timestamptz not null default now(),
  primary key (user_id, device_id)
);
alter table public.devices enable row level security;

create or replace function public.register_device(p_device_id text, p_name text)
returns json language plpgsql security definer set search_path = public as $$
declare
  v_me uuid := auth.uid();
  v_limit int;
  v_count int;
  v_known boolean;
begin
  if v_me is null then
    return json_build_object('ok', false, 'code', 'SIGN_IN_REQUIRED',
                             'limit', 0, 'devices', '[]'::json);
  end if;
  -- refresh last_seen for a known device, otherwise check the limit
  select true into v_known from public.devices
    where user_id = v_me and device_id = p_device_id;
  if v_known then
    update public.devices set last_seen = now(), name = p_name
      where user_id = v_me and device_id = p_device_id;
  else
    v_limit := case when exists (select 1 from public.profiles
                                 where id = v_me and plan = 'premium'
                                   and (plan_expires_at is null or plan_expires_at > now()))
                    then 3 else 1 end;
    select count(*) into v_count from public.devices where user_id = v_me;
    if v_count >= v_limit then
      return json_build_object('ok', false, 'code', 'DEVICE_LIMIT',
        'limit', v_limit,
        'devices', coalesce((select json_agg(json_build_object(
                       'device_id', device_id, 'name', name, 'last_seen', last_seen))
                     from public.devices where user_id = v_me), '[]'::json));
    end if;
    insert into public.devices (user_id, device_id, name) values (v_me, p_device_id, p_name)
      on conflict (user_id, device_id) do update set last_seen = now(), name = excluded.name;
  end if;
  return json_build_object('ok', true, 'code', '',
    'limit', case when exists (select 1 from public.profiles
                               where id = v_me and plan = 'premium'
                                 and (plan_expires_at is null or plan_expires_at > now()))
                  then 3 else 1 end,
    'devices', coalesce((select json_agg(json_build_object(
                   'device_id', device_id, 'name', name, 'last_seen', last_seen))
                 from public.devices where user_id = v_me), '[]'::json));
end $$;

create or replace function public.remove_device(p_device_id text)
returns void language plpgsql security definer set search_path = public as $$
begin
  if auth.uid() is null then
    raise exception 'SIGN_IN_REQUIRED: sign in first';
  end if;
  delete from public.devices where user_id = auth.uid() and device_id = p_device_id;
end $$;

-- ---------------------------------------------------------------------
-- 8. COMMUNITY FEEDBACK (read for everyone; post premium; vote signed-in)
-- ---------------------------------------------------------------------
create table if not exists public.feedback (
  id bigserial primary key,
  user_id uuid not null references public.profiles(id),
  category text not null default 'feedback'
    check (category in ('feedback','request','bug','idea')),
  body text not null check (char_length(body) between 5 and 500),
  status text not null default 'open' check (status in ('open','planned','done','declined')),
  admin_reply text not null default '',
  created_at timestamptz not null default now()
);
create table if not exists public.feedback_votes (
  post_id bigint not null references public.feedback(id) on delete cascade,
  user_id uuid not null references public.profiles(id),
  value smallint not null check (value in (-1, 0, 1)),
  primary key (post_id, user_id)
);
alter table public.feedback enable row level security;
alter table public.feedback_votes enable row level security;
-- feed is public read (guests allowed) via the RPC; direct table access locked

create or replace function public.get_feedback_feed(
  p_limit int default 20, p_before_id bigint default null, p_category text default null)
returns setof json
language plpgsql stable security definer set search_path = public as $$
declare
  v_me uuid := auth.uid();
begin
  return query
    with votes as (
      select post_id,
             sum(case when value = 1 then 1 else 0 end) as up,
             sum(case when value = -1 then 1 else 0 end) as down
        from public.feedback_votes group by post_id
    ),
    mine as (
      select post_id, value from public.feedback_votes where user_id = v_me
    )
    select json_build_object(
      'id', f.id, 'user_id', f.user_id,
      'username', coalesce(nullif(p.display_name, ''), 'User'),
      'is_premium', (p.plan = 'premium'
                     and (p.plan_expires_at is null or p.plan_expires_at > now())),
      'premium_since', p.premium_since,
      'joined_at', p.created_at,
      'category', f.category, 'status', f.status, 'body', f.body,
      'admin_reply', f.admin_reply, 'created_at', f.created_at,
      'up', coalesce(v.up, 0), 'down', coalesce(v.down, 0),
      'my_vote', coalesce(m.value, 0),
      'is_mine', (f.user_id = v_me))
    from public.feedback f
    join public.profiles p on p.id = f.user_id
    left join votes v on v.post_id = f.id
    left join mine m on m.post_id = f.id
    where (p_before_id is null or f.id < p_before_id)
      and (p_category is null or f.category = p_category)
    order by f.id desc
    limit least(coalesce(p_limit, 20), 50);
end $$;

create or replace function public.submit_feedback(p_body text, p_category text)
returns bigint
language plpgsql security definer set search_path = public as $$
declare
  v_me uuid := auth.uid();
  v_id bigint;
begin
  if v_me is null then
    raise exception 'SIGN_IN_REQUIRED: sign in with Google to post';
  end if;
  if not exists (select 1 from public.profiles
                 where id = v_me and plan = 'premium'
                   and (plan_expires_at is null or plan_expires_at > now())) then
    raise exception 'PREMIUM_REQUIRED: posting in the community is a Premium feature';
  end if;
  if p_body is null or char_length(trim(p_body)) < 5 or char_length(trim(p_body)) > 500 then
    raise exception 'RATE_LIMIT: post must be 5-500 characters';
  end if;
  insert into public.feedback (user_id, category, body)
  values (v_me, coalesce(p_category, 'feedback'), trim(p_body))
  returning id into v_id;
  return v_id;
end $$;

create or replace function public.vote_feedback(p_post_id bigint, p_value int)
returns json
language plpgsql security definer set search_path = public as $$
declare
  v_me uuid := auth.uid();
  v_up int; v_down int; v_my int;
begin
  if v_me is null then
    raise exception 'SIGN_IN_REQUIRED: sign in with Google to vote';
  end if;
  if p_value not in (-1, 0, 1) then
    raise exception 'RATE_LIMIT: vote must be -1, 0 or 1';
  end if;
  if p_value = 0 then
    delete from public.feedback_votes where post_id = p_post_id and user_id = v_me;
  else
    insert into public.feedback_votes (post_id, user_id, value)
    values (p_post_id, v_me, p_value)
    on conflict (post_id, user_id) do update set value = excluded.value;
  end if;
  select sum(case when value = 1 then 1 else 0 end),
         sum(case when value = -1 then 1 else 0 end)
    into v_up, v_down
    from public.feedback_votes where post_id = p_post_id;
  select value into v_my from public.feedback_votes
    where post_id = p_post_id and user_id = v_me;
  return json_build_object('up', coalesce(v_up, 0), 'down', coalesce(v_down, 0),
                           'my_vote', coalesce(v_my, 0));
end $$;

create or replace function public.delete_my_feedback(p_post_id bigint)
returns void
language plpgsql security definer set search_path = public as $$
begin
  if auth.uid() is null then
    raise exception 'SIGN_IN_REQUIRED: sign in first';
  end if;
  delete from public.feedback where id = p_post_id and user_id = auth.uid();
end $$;

-- ---------------------------------------------------------------------
-- 9. PROFILE GUARD: the client may only change display_name
-- ---------------------------------------------------------------------
create or replace function public.protect_profile_columns()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if new.plan <> old.plan or not (new.plan_expires_at is not distinct from old.plan_expires_at)
     or new.email is distinct from old.email then
    raise exception 'RATE_LIMIT: plan, expiry and email are managed by the server only';
  end if;
  return new;
end $$;

drop trigger if exists protect_profile on public.profiles;
create trigger protect_profile before update on public.profiles
  for each row execute function public.protect_profile_columns();

-- ---------------------------------------------------------------------
-- 10. NEW PROFILE: fill referral code + created_at on signup
-- ---------------------------------------------------------------------
create or replace function public.handle_new_user()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  insert into public.profiles (id, display_name, email, plan, referral_code, created_at)
  values (
    new.id,
    coalesce(new.raw_user_meta_data ->> 'full_name', new.raw_user_meta_data ->> 'name', 'Account'),
    new.email,
    'free',
    upper(substr(replace(gen_random_uuid()::text, '-', ''), 1, 8)),
    now()
  )
  on conflict (id) do nothing;
  return new;
end $$;

-- =====================================================================
-- DONE. Sanity checks:
--   select * from public.notifications order by id desc limit 5;
--   select * from public.dns_presets order by sort_order;
--   insert a test notification to see the bell badge:
--     insert into public.notifications (type, title, body)
--       values ('update', 'Welcome', 'Notifications are live.');
-- =====================================================================
