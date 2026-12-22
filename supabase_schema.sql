-- ============================================================================
-- ACE INJECTOR — SUPABASE BACKEND SCHEMA
-- Project: https://oukmmlkobspzmkbjxect.supabase.co
-- Owner:   Toxic Dee Modder  (WhatsApp +27 83 363 4491 / realtoxicdeemodder@gmail.com)
--
-- HOW TO INSTALL
--   1. Open your Supabase project -> SQL Editor -> New query.
--   2. Paste this whole file and press RUN. Safe to re-run (idempotent).
--
-- AUTH SETUP (Authentication -> Providers -> Google)
--   - Enable the Google provider with your OAuth client ID/secret.
--   - Authentication -> URL Configuration -> Redirect URLs must include:
--         aceinjector://auth/callback
--     (This matches the deep link registered for OnboardingActivity in the app.)
--
-- HOW PREMIUM REDEEM CODES WORK
--   - You create codes here (see the example at the bottom of this file).
--   - You send a code to a buyer on WhatsApp; they sign in with Google in the
--     app and redeem it in Account & Plan. Guests CANNOT redeem: the RPC
--     rejects any call without an authenticated Supabase session.
--   - duration_days = 30 -> 30 days of premium; 0 -> lifetime (no expiry).
-- ============================================================================

-- ------------------------------------------------------------------
-- 1. PROFILES  (one row per signed-in user; plan lives here)
-- ------------------------------------------------------------------
create table if not exists public.profiles (
    id              uuid primary key references auth.users (id) on delete cascade,
    display_name    text not null default 'Account',
    email           text not null default '',
    plan            text not null default 'free' check (plan in ('free', 'premium')),
    plan_expires_at timestamptz,           -- null while free / lifetime premium
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now()
);

comment on table public.profiles is
    'App account + entitlement. plan_expires_at null means free OR lifetime premium.';

-- Auto-create a profile whenever a user signs up (Google or otherwise).
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
    insert into public.profiles (id, display_name, email)
    values (
        new.id,
        coalesce(new.raw_user_meta_data ->> 'full_name',
                 new.raw_user_meta_data ->> 'name', 'Account'),
        coalesce(new.email, '')
    )
    on conflict (id) do nothing;
    return new;
end;
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
    after insert on auth.users
    for each row execute function public.handle_new_user();

-- ------------------------------------------------------------------
-- 2. PREMIUM CODES  (you generate these; buyers redeem in-app)
-- ------------------------------------------------------------------
create table if not exists public.premium_codes (
    id           uuid primary key default gen_random_uuid(),
    code         text not null unique,
    duration_days int  not null default 30,   -- 0 = lifetime
    max_uses     int  not null default 1,
    uses         int  not null default 0,
    active       boolean not null default true,
    created_by   text not null default 'toxicdeemodder',
    note         text not null default '',   -- e.g. 'Sold to buyer X on WhatsApp'
    redeemed_by  uuid references auth.users (id) on delete set null,
    redeemed_at  timestamptz,
    created_at   timestamptz not null default now()
);

comment on table public.premium_codes is
    'Single-use (or multi-use) premium voucher codes sold outside the app.';

-- ------------------------------------------------------------------
-- 3. REDEEM RPC  (the app calls POST /rest/v1/rpc/redeem_premium_code
--    with body {"input_code": "..."} and reads {"expires_at": ...})
--    SECURITY DEFINER + authenticated-only = guests can never bypass sign-in.
-- ------------------------------------------------------------------
create or replace function public.redeem_premium_code(input_code text)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_user    uuid := auth.uid();
    v_code    public.premium_codes;
    v_base    timestamptz;
    v_expires timestamptz;
begin
    -- Never allow guests (users who bypassed sign-in) to redeem.
    if v_user is null then
        raise exception 'SIGN_IN_REQUIRED: sign in with Google to redeem a premium code';
    end if;

    if input_code is null or length(btrim(input_code)) = 0 then
        raise exception 'Enter a code';
    end if;

    select * into v_code
    from public.premium_codes
    where code = upper(btrim(input_code))
    for update;

    if not found then
        raise exception 'Invalid code';
    end if;
    if not v_code.active then
        raise exception 'This code was deactivated';
    end if;
    if v_code.uses >= v_code.max_uses then
        raise exception 'This code has already been used';
    end if;

    -- Mark the code as used (supports multi-use codes via max_uses).
    update public.premium_codes
       set uses        = uses + 1,
           redeemed_by = v_user,
           redeemed_at = now()
     where id = v_code.id;

    -- Renewal stacking: extend from the current expiry if still premium.
    select plan_expires_at into v_base
    from public.profiles
    where id = v_user
    for update;

    if v_code.duration_days <= 0 then
        v_expires := null;   -- lifetime
    else
        if v_base is not null and v_base > now() then
            v_expires := v_base + make_interval(days => v_code.duration_days);
        else
            v_expires := now() + make_interval(days => v_code.duration_days);
        end if;
    end if;

    insert into public.profiles (id, display_name, email, plan, plan_expires_at)
    values (v_user, 'Account', coalesce((select email from auth.users where id = v_user), ''),
            'premium', v_expires)
    on conflict (id) do update
        set plan            = 'premium',
            plan_expires_at = v_expires,
            updated_at      = now();

    return jsonb_build_object(
        'plan', 'premium',
        'expires_at', case when v_expires is null then null
                           else to_char(v_expires at time zone 'UTC',
                                        'YYYY-MM-DD"T"HH24:MI:SS.MS"Z"') end
    );
end;
$$;

revoke all on function public.redeem_premium_code(text) from public, anon;
grant execute on function public.redeem_premium_code(text) to authenticated;

-- ------------------------------------------------------------------
-- 4. ADS  (the Supabase-driven ad system: banners, launch/reward videos,
--    server-list promos and the +1-hour timer reward all read from here)
-- ------------------------------------------------------------------
create table if not exists public.ads (
    id           uuid primary key default gen_random_uuid(),
    placement    text not null,   -- banner | launcher | reward | server_list | offline_configs | timer_extra
    badge        text not null default '',
    title        text not null,
    body         text not null default '',
    cta          text not null default 'Open',
    url          text,            -- must start with https:// to be shown
    image_url    text,
    video_url    text,            -- when empty the app plays its bundled promo video
    skip_seconds int  not null default 5,
    active       boolean not null default true,
    sort_order   int  not null default 0,
    created_at   timestamptz not null default now()
);

comment on table public.ads is
    'Ad creatives. Premium users never see placements - the client hides them.';

alter table public.ads enable row level security;
drop policy if exists ads_public_read on public.ads;
create policy ads_public_read on public.ads
    for select to anon, authenticated using (true);
-- No insert/update/delete policies: only the service role (dashboard) writes ads.

-- ------------------------------------------------------------------
-- 5. APP STATS  (anonymous, opt-in usage analytics queue target)
-- ------------------------------------------------------------------
create table if not exists public.app_stats (
    id           bigint generated always as identity primary key,
    install_id   uuid,
    event_id     uuid not null default gen_random_uuid(),
    device_key   text,
    launch_count int,
    session_count int,
    days_active  int,
    first_seen   bigint,          -- epoch ms
    event        text,
    method       text,
    app_version  text,
    android      int,
    device       text,
    country_code text,
    country      text,
    error        text,
    duration_sec bigint,
    rx_bytes     bigint,
    tx_bytes     bigint,
    created_at   timestamptz not null default now()
);

alter table public.app_stats enable row level security;
drop policy if exists app_stats_anon_insert on public.app_stats;
create policy app_stats_anon_insert on public.app_stats
    for insert to anon, authenticated with check (true);
-- No read/update policies: stats are write-only for clients.

-- ------------------------------------------------------------------
-- 6. RLS FOR PROFILES & PREMIUM CODES
-- ------------------------------------------------------------------
alter table public.profiles enable row level security;
drop policy if exists profiles_select_own on public.profiles;
create policy profiles_select_own on public.profiles
    for select to authenticated using (id = auth.uid());
-- No client update policy: plan changes only happen through the RPC above.

alter table public.premium_codes enable row level security;
-- No policies at all: clients (anon AND authenticated) can never read the
-- codes table directly; they only interact through redeem_premium_code().
revoke all on public.premium_codes from anon, authenticated;

-- ------------------------------------------------------------------
-- 7. EXAMPLES FOR THE OWNER (commented out - edit then run)
-- ------------------------------------------------------------------

-- Generate a batch of 10 single-use 30-day codes:
-- insert into public.premium_codes (code, duration_days, note)
-- select
--     'ACE-' || upper(substr(md5(random()::text || g), 1, 4)) || '-'
--            || upper(substr(md5(g || random()::text), 1, 4)),
--     30, 'Batch Nov-2026'
-- from generate_series(1, 10) g;

-- One lifetime code:
-- insert into public.premium_codes (code, duration_days, note)
-- values ('ACE-FRIENDS4LIFE', 0, 'Giveaway');

-- A banner ad (title and https url required, everything else optional):
-- insert into public.ads (placement, badge, title, body, cta, url)
-- values ('banner', 'PROMO', 'Fast servers are live', 'Try the new config list', 'Open',
--         'https://example.com/servers');

-- A +1-hour timer reward video (falls back to the bundled promo if video_url is empty):
-- insert into public.ads (placement, title, body, cta, video_url, skip_seconds)
-- values ('timer_extra', 'Watch and win', '+1 hour of free connection time', 'Watch', '', 25);

-- Deactivate a sold-out / leaked code:
-- update public.premium_codes set active = false where code = 'ACE-XXXX-XXXX';

-- List who redeemed what (dashboard only):
-- select code, uses, max_uses, redeemed_by, redeemed_at from public.premium_codes order by redeemed_at desc nulls last;
