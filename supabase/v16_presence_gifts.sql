-- fMessage v16: онлайн-статус, «печатает…» и четыре новых подарка.
-- Выполнить ДО установки приложения 3.2. Можно запускать повторно.

-- 1. Присутствие: когда пользователь был в сети и кому он сейчас печатает.
-- Таблицу напрямую не читает и не пишет никто: только функции ниже.
create table if not exists public.presence (
  user_id uuid primary key references public.profiles(id) on delete cascade,
  seen_at timestamptz not null default now(),
  typing_to uuid,
  typing_at timestamptz
);
alter table public.presence enable row level security;
revoke all on public.presence from anon, authenticated;

-- p_keep = true: только «я в сети» (раз в 25 секунд), не трогая признак набора текста
create or replace function public.presence_ping(p_typing_to uuid default null, p_keep boolean default false) returns void
language plpgsql security definer set search_path = public as $$
begin
  if auth.uid() is null then return; end if;
  insert into presence (user_id, seen_at, typing_to, typing_at)
  values (
    auth.uid(), now(),
    case when p_keep then null else p_typing_to end,
    case when p_keep or p_typing_to is null then null else now() end
  )
  on conflict (user_id) do update set
    seen_at = now(),
    typing_to = case when p_keep then presence.typing_to else excluded.typing_to end,
    typing_at = case when p_keep then presence.typing_at else excluded.typing_at end;
end $$;

-- Состояние до 100 пользователей. Тем, кто вас заблокировал, статус не виден.
-- online: был в сети менее 60 секунд назад; typing: печатает именно вам (последние 6 секунд)
create or replace function public.presence_get(p_ids uuid[]) returns table(user_id uuid, online boolean, ago_s int, typing boolean)
language sql security definer stable set search_path = public as $$
  select p.user_id,
         p.seen_at > now() - interval '60 seconds',
         least(extract(epoch from now() - p.seen_at), 2000000000)::int,
         coalesce(p.typing_to = auth.uid() and p.typing_at > now() - interval '6 seconds', false)
  from presence p
  where p.user_id = any (p_ids[1:100])
    and auth.uid() is not null
    and not exists (select 1 from blocked_users b where b.user_id = p.user_id and b.blocked_id = auth.uid())
$$;

revoke all on function public.presence_ping, public.presence_get from public, anon;
grant execute on function public.presence_ping, public.presence_get to authenticated;

-- 2. Подарки. Существующие строки не трогаем (цены и названия правятся в админ-панели).
-- Void Star и FPV Drone обновлены только в приложении (картинка и звук).
insert into public.gifts (id, title, price, sort) values
  ('void_star', 'Void Star', 15, 1),
  ('fpv_drone', 'FPV Drone', 20, 2),
  ('tnt', 'TNT', 25, 10),
  ('glass', 'Glass', 30, 11),
  ('portal', 'Portal', 40, 12),
  ('totem', 'Totem', 50, 13)
on conflict (id) do nothing;
