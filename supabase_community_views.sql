-- ACE Injector Pro: Community Post Views & Engagement Migration
-- Run this in your existing Supabase project's SQL Editor.
-- Safe to re-run (idempotent).

create table if not exists public.feedback_views (
  post_id bigint not null references public.feedback(id) on delete cascade,
  viewer_key text not null,
  viewed_at timestamptz not null default now(),
  primary key (post_id, viewer_key)
);

create index if not exists idx_feedback_views_post on public.feedback_views(post_id);

alter table public.feedback_views enable row level security;
-- Direct table access stays locked; reads and writes go through the RPCs below.

-- Record one unique view per (post_id, viewer_key) and return total views for the post.
create or replace function public.record_feedback_view(
  p_post_id bigint,
  p_viewer_key text
)
returns int
language plpgsql
security definer
set search_path = public
as $$
declare
  v_key text := nullif(trim(coalesce(p_viewer_key, '')), '');
  v_total int;
begin
  if auth.uid() is not null then
    v_key := 'u:' || auth.uid()::text;
  elsif v_key is null then
    return 0;
  else
    v_key := left(v_key, 128);
  end if;

  insert into public.feedback_views (post_id, viewer_key)
  values (p_post_id, v_key)
  on conflict (post_id, viewer_key) do nothing;

  select count(*)::int into v_total
    from public.feedback_views
   where post_id = p_post_id;

  return coalesce(v_total, 0);
end $$;

-- Update community feed RPC to include views_count on every post.
create or replace function public.get_feedback_feed(
  p_limit int default 20,
  p_before_id bigint default null,
  p_category text default null
)
returns setof json
language plpgsql
stable
security definer
set search_path = public
as $$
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
    views as (
      select post_id,
             count(*)::int as views_count
        from public.feedback_views group by post_id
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
      'views_count', coalesce(vw.views_count, 0),
      'my_vote', coalesce(m.value, 0),
      'is_mine', (f.user_id = v_me))
    from public.feedback f
    join public.profiles p on p.id = f.user_id
    left join votes v on v.post_id = f.id
    left join views vw on vw.post_id = f.id
    left join mine m on m.post_id = f.id
    where (p_before_id is null or f.id < p_before_id)
      and (p_category is null or f.category = p_category)
    order by f.id desc
    limit least(coalesce(p_limit, 20), 50);
end $$;

grant execute on function public.record_feedback_view(bigint, text) to anon, authenticated;
grant execute on function public.get_feedback_feed(int, bigint, text) to anon, authenticated;
