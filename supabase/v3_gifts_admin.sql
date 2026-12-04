-- fMessage v3: подарки, имя пользователя 4-16, админ строго void_fworld.
-- Выполнять после v2. Можно запускать повторно.

-- 1. Админом считается только void_fworld (даже если флаг is_admin поставят кому-то ещё)
create or replace function public.is_admin() returns boolean
language sql security definer stable set search_path = public as $$
  select coalesce((select p.is_admin and p.nick = 'void_fworld' from profiles p where p.id = auth.uid()), false)
$$;

-- 2. Имя пользователя 4-16 символов
create or replace function public.profiles_guard() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  if new.username is distinct from old.username and new.username is not null then
    if new.username !~ '^[A-Za-z0-9_]{4,16}$' then
      raise exception 'Имя пользователя: от 4 до 16 символов (буквы, цифры, _)';
    end if;
    if exists (select 1 from collectible_usernames c
               where c.name = lower(new.username) and c.owner_id is distinct from new.id) then
      raise exception 'Это коллекционное имя: его можно купить только у void_fworld';
    end if;
  end if;
  if new.channel_id is distinct from old.channel_id and new.channel_id is not null then
    if not exists (select 1 from channels ch where ch.id = new.channel_id and ch.owner_id = new.id) then
      raise exception 'Можно привязать только свой канал';
    end if;
  end if;
  return new;
end $$;

create or replace function public.admin_grant_username(p_name text, p_nick text default null) returns void
language plpgsql security definer set search_path = public as $$
declare v uuid;
begin
  if not is_admin() then raise exception 'Только администратор'; end if;
  if lower(p_name) !~ '^[a-z0-9_]{4,16}$' then raise exception 'Имя: 4-16 символов (a-z, 0-9, _)'; end if;
  if p_nick is not null then
    select id into v from profiles where nick = lower(p_nick);
    if v is null then raise exception 'Пользователь не найден'; end if;
  end if;
  insert into collectible_usernames (name, owner_id) values (lower(p_name), v)
  on conflict (name) do update set owner_id = excluded.owner_id;
end $$;

-- 3. Подарки
create table if not exists public.gifts (
  id text primary key check (id ~ '^[a-z0-9_]{2,30}$'),
  title text not null,
  price int not null check (price > 0),
  active boolean not null default true,
  sort int not null default 0
);
create table if not exists public.user_gifts (
  id bigint generated always as identity primary key,
  gift_id text not null references public.gifts(id),
  sender_id uuid not null references public.profiles(id) on delete cascade,
  receiver_id uuid not null references public.profiles(id) on delete cascade,
  message text check (char_length(message) <= 200),
  created_at timestamptz not null default now()
);
create index if not exists user_gifts_receiver_idx on public.user_gifts (receiver_id, id desc);

insert into public.gifts (id, title, price, sort) values ('void_star', 'Void Star', 15, 1)
on conflict (id) do nothing;

alter table public.gifts enable row level security;
alter table public.user_gifts enable row level security;

grant select, insert, update, delete on public.gifts to authenticated;
grant select on public.user_gifts to authenticated;

drop policy if exists "gifts read" on public.gifts;
drop policy if exists "gifts admin" on public.gifts;
drop policy if exists "user_gifts read" on public.user_gifts;
create policy "gifts read" on public.gifts for select to authenticated using (true);
create policy "gifts admin" on public.gifts for all to authenticated
  using (public.is_admin()) with check (public.is_admin());
create policy "user_gifts read" on public.user_gifts for select to authenticated using (true);

-- Покупка подарка: списывает fStars у отправителя (единственный способ, прямой insert запрещён)
create or replace function public.send_gift(p_gift text, p_to uuid, p_message text default null) returns void
language plpgsql security definer set search_path = public as $$
declare v_price int; v_title text;
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if p_to = auth.uid() then raise exception 'Нельзя подарить подарок самому себе'; end if;
  if not exists (select 1 from profiles where id = p_to) then raise exception 'Пользователь не найден'; end if;
  select price, title into v_price, v_title from gifts where id = p_gift and active;
  if v_price is null then raise exception 'Подарок недоступен'; end if;
  update profiles set stars = stars - v_price where id = auth.uid() and stars >= v_price;
  if not found then raise exception 'Недостаточно fStars'; end if;
  insert into user_gifts (gift_id, sender_id, receiver_id, message) values (p_gift, auth.uid(), p_to, nullif(trim(p_message), ''));
  insert into stars_log (user_id, amount, reason) values (auth.uid(), -v_price, 'Подарок «' || v_title || '»');
end $$;

revoke all on function public.send_gift from public, anon;
grant execute on function public.send_gift to authenticated;
