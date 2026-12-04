-- fMessage v2: профили, настройки, устройства, коллекционные, Premium, fStars, Storage, функции админа.
-- Выполнять после schema.sql. Важно: ограничение phone позже заменено в v4_phone_fix.sql,
-- функции is_admin / profiles_guard / admin_grant_username переопределены в v3_gifts_admin.sql, handle_new_user дополнен здесь.
-- Восстановлено из текста, выданного в чате при релизе 1.1.

-- 0. Права (то, чего не хватало раньше)
grant usage on schema public to anon, authenticated;
grant select on public.profiles to authenticated;
grant select, insert on public.messages to authenticated;

-- 1. Каналы
create table public.channels (
  id bigint generated always as identity primary key,
  owner_id uuid not null unique references public.profiles(id) on delete cascade,
  slug text not null unique check (slug ~ '^[a-z0-9_]{3,32}$'),
  title text not null check (char_length(title) between 1 and 60),
  description text check (char_length(description) <= 300),
  created_at timestamptz not null default now()
);

-- 2. Новые поля профиля
alter table public.profiles
  add column username text,
  add column avatar_url text,
  add column banner_url text,
  add column about text check (char_length(about) <= 300),
  add column music_title text,
  add column music_artist text,
  add column music_url text,
  add column channel_id bigint references public.channels(id) on delete set null,
  add column premium_until timestamptz,
  add column stars integer not null default 0 check (stars >= 0),
  add column is_admin boolean not null default false;
create unique index profiles_username_uq on public.profiles (lower(username));

-- 3. Коллекционные имена и номера (+0...)
create table public.collectible_usernames (
  name text primary key check (name = lower(name)),
  owner_id uuid references public.profiles(id) on delete set null
);
create table public.collectible_numbers (
  number text primary key check (number ~ '^\+0[0-9]{1,14}$'),
  owner_id uuid references public.profiles(id) on delete set null
);

-- 4. Личные данные, настройки, устройства, помощь, fStars
create table public.profile_details (
  user_id uuid primary key references public.profiles(id) on delete cascade,
  phone text unique check (phone ~ '^\+[0-9]{5,15}$'),
  birthday date,
  address text check (char_length(address) <= 200),
  work_hours jsonb check (jsonb_typeof(work_hours) = 'object'),
  updated_at timestamptz not null default now()
);
-- work_hours пример: {"days":[1,2,3,4,5],"from":"09:00","to":"18:00"}

create table public.user_settings (
  user_id uuid primary key references public.profiles(id) on delete cascade,
  theme text not null default 'system' check (theme in ('system','light','dark')),
  accent text not null default 'dynamic',
  language text not null default 'ru' check (language in ('ru','en')),
  notifications boolean not null default true,
  notify_preview boolean not null default true,
  notify_sound boolean not null default true,
  show_phone boolean not null default false,
  show_birthday boolean not null default false,
  allow_messages boolean not null default true,
  auto_download_media boolean not null default true
);

create table public.devices (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null default auth.uid() references public.profiles(id) on delete cascade,
  name text not null,
  platform text,
  last_seen timestamptz not null default now(),
  created_at timestamptz not null default now()
);

create table public.faq (
  id bigint generated always as identity primary key,
  question text not null,
  answer text not null,
  sort int not null default 0
);

create table public.support_tickets (
  id bigint generated always as identity primary key,
  user_id uuid not null default auth.uid() references public.profiles(id) on delete cascade,
  subject text not null check (char_length(subject) between 1 and 100),
  body text not null check (char_length(body) between 1 and 2000),
  status text not null default 'open' check (status in ('open','closed')),
  created_at timestamptz not null default now()
);

create table public.stars_log (
  id bigint generated always as identity primary key,
  user_id uuid not null references public.profiles(id) on delete cascade,
  amount int not null,
  reason text,
  created_at timestamptz not null default now()
);

-- 5. Вспомогательные функции
create function public.is_admin() returns boolean
language sql security definer stable set search_path = public as $$
  select coalesce((select p.is_admin from profiles p where p.id = auth.uid()), false)
$$;

create function public.is_premium(uid uuid) returns boolean
language sql security definer stable set search_path = public as $$
  select coalesce((select p.premium_until > now() from profiles p where p.id = uid), false)
$$;

create function public.can_message(rcv uuid) returns boolean
language sql security definer stable set search_path = public as $$
  select coalesce((select s.allow_messages from user_settings s where s.user_id = rcv), true)
$$;

-- 6. Проверки на сервере
create function public.profiles_guard() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  if new.username is distinct from old.username and new.username is not null then
    if new.username !~ '^[A-Za-z0-9_]{2,10}$' then
      raise exception 'Имя пользователя: от 2 до 10 символов (буквы, цифры, _)';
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
create trigger profiles_guard_t before update on public.profiles
for each row execute function public.profiles_guard();

create function public.details_guard() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  if new.phone like '+0%' and (tg_op = 'INSERT' or new.phone is distinct from old.phone) then
    if not exists (select 1 from collectible_numbers n
                   where n.number = new.phone and n.owner_id = new.user_id) then
      raise exception 'Номера +0 коллекционные: их можно купить только у void_fworld';
    end if;
  end if;
  if new.birthday is not null and (new.birthday > current_date or new.birthday < date '1900-01-01') then
    raise exception 'Некорректная дата рождения';
  end if;
  if not is_premium(new.user_id) and (
       (new.address is not null and (tg_op = 'INSERT' or new.address is distinct from old.address))
    or (new.work_hours is not null and (tg_op = 'INSERT' or new.work_hours is distinct from old.work_hours))
  ) then
    raise exception 'Адрес и часы работы доступны только с fPremium';
  end if;
  new.updated_at := now();
  return new;
end $$;
create trigger details_guard_t before insert or update on public.profile_details
for each row execute function public.details_guard();

-- 7. Новые пользователи получают строки настроек и данных
create or replace function public.handle_new_user() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  insert into public.profiles (id, nick) values (new.id, lower(new.raw_user_meta_data->>'nick'));
  insert into public.profile_details (user_id) values (new.id);
  insert into public.user_settings (user_id) values (new.id);
  return new;
end $$;

-- для уже существующих аккаунтов
insert into public.profiles (id, nick)
  select id, lower(raw_user_meta_data->>'nick') from auth.users
  where raw_user_meta_data->>'nick' is not null on conflict do nothing;
insert into public.profile_details (user_id) select id from public.profiles on conflict do nothing;
insert into public.user_settings (user_id) select id from public.profiles on conflict do nothing;

-- 8. Публичный профиль с учётом приватности и Premium
create view public.profile_view with (security_invoker = false) as
select p.id, p.nick, p.username, p.avatar_url, p.banner_url, p.about,
       p.music_title, p.music_artist, p.music_url, p.channel_id, p.stars,
       coalesce(p.premium_until > now(), false) as is_premium,
       case when p.id = auth.uid() or s.show_phone then d.phone end as phone,
       case when p.id = auth.uid() or s.show_birthday then d.birthday end as birthday,
       case when p.premium_until > now() then d.address end as address,
       case when p.premium_until > now() then d.work_hours end as work_hours
from public.profiles p
left join public.profile_details d on d.user_id = p.id
left join public.user_settings s on s.user_id = p.id;

-- 9. Права и политики (RLS)
alter table public.channels enable row level security;
alter table public.collectible_usernames enable row level security;
alter table public.collectible_numbers enable row level security;
alter table public.profile_details enable row level security;
alter table public.user_settings enable row level security;
alter table public.devices enable row level security;
alter table public.faq enable row level security;
alter table public.support_tickets enable row level security;
alter table public.stars_log enable row level security;

-- профиль: менять можно только безопасные колонки (premium, stars, is_admin закрыты)
revoke update on public.profiles from authenticated;
grant update (username, avatar_url, banner_url, about, music_title, music_artist, music_url, channel_id)
  on public.profiles to authenticated;
create policy "profiles update own" on public.profiles for update to authenticated
  using (id = auth.uid()) with check (id = auth.uid());

grant select on public.profile_view, public.collectible_usernames, public.collectible_numbers,
  public.faq, public.stars_log to authenticated;
grant select, insert, update on public.profile_details, public.user_settings to authenticated;
grant select, insert, update, delete on public.devices, public.channels to authenticated;
grant select, insert on public.support_tickets to authenticated;
grant update (status) on public.support_tickets to authenticated;
grant insert, update, delete on public.faq to authenticated;

create policy "details own" on public.profile_details for all to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());
create policy "settings own" on public.user_settings for all to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());
create policy "devices own" on public.devices for all to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());
create policy "channels read" on public.channels for select to authenticated using (true);
create policy "channels write" on public.channels for all to authenticated
  using (owner_id = auth.uid()) with check (owner_id = auth.uid());
create policy "coll names read" on public.collectible_usernames for select to authenticated using (true);
create policy "coll numbers read" on public.collectible_numbers for select to authenticated using (true);
create policy "faq read" on public.faq for select to authenticated using (true);
create policy "faq admin" on public.faq for all to authenticated
  using (public.is_admin()) with check (public.is_admin());
create policy "tickets read" on public.support_tickets for select to authenticated
  using (user_id = auth.uid() or public.is_admin());
create policy "tickets create" on public.support_tickets for insert to authenticated
  with check (user_id = auth.uid());
create policy "tickets admin" on public.support_tickets for update to authenticated
  using (public.is_admin());
create policy "stars own" on public.stars_log for select to authenticated using (user_id = auth.uid());

-- запрет писать тем, кто закрыл личные сообщения
drop policy "messages send" on public.messages;
create policy "messages send" on public.messages for insert to authenticated
  with check (sender = auth.uid() and public.can_message(receiver));

-- 10. Хранилище: аватарки, баннеры, музыка (до 10 МБ, папка = id пользователя)
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('profile-media', 'profile-media', true, 10485760,
  array['image/jpeg','image/png','image/webp','audio/mpeg','audio/mp4','audio/ogg','audio/aac'])
on conflict (id) do nothing;
create policy "media read" on storage.objects for select using (bucket_id = 'profile-media');
create policy "media insert" on storage.objects for insert to authenticated
  with check (bucket_id = 'profile-media' and (storage.foldername(name))[1] = auth.uid()::text);
create policy "media update" on storage.objects for update to authenticated
  using (bucket_id = 'profile-media' and (storage.foldername(name))[1] = auth.uid()::text);
create policy "media delete" on storage.objects for delete to authenticated
  using (bucket_id = 'profile-media' and (storage.foldername(name))[1] = auth.uid()::text);

-- 11. Функции администратора (void_fworld): продажа имён, номеров, Premium, fStars
create function public.admin_grant_username(p_name text, p_nick text default null) returns void
language plpgsql security definer set search_path = public as $$
declare v uuid;
begin
  if not is_admin() then raise exception 'Только администратор'; end if;
  if lower(p_name) !~ '^[a-z0-9_]{2,10}$' then raise exception 'Некорректное имя'; end if;
  if p_nick is not null then
    select id into v from profiles where nick = lower(p_nick);
    if v is null then raise exception 'Пользователь не найден'; end if;
  end if;
  insert into collectible_usernames (name, owner_id) values (lower(p_name), v)
  on conflict (name) do update set owner_id = excluded.owner_id;
end $$;

create function public.admin_grant_number(p_number text, p_nick text default null) returns void
language plpgsql security definer set search_path = public as $$
declare v uuid;
begin
  if not is_admin() then raise exception 'Только администратор'; end if;
  if p_nick is not null then
    select id into v from profiles where nick = lower(p_nick);
    if v is null then raise exception 'Пользователь не найден'; end if;
  end if;
  insert into collectible_numbers (number, owner_id) values (p_number, v)
  on conflict (number) do update set owner_id = excluded.owner_id;
end $$;

create function public.admin_set_premium(p_nick text, p_days int) returns void
language plpgsql security definer set search_path = public as $$
begin
  if not is_admin() then raise exception 'Только администратор'; end if;
  update profiles set premium_until = greatest(coalesce(premium_until, now()), now()) + make_interval(days => p_days)
  where nick = lower(p_nick);
  if not found then raise exception 'Пользователь не найден'; end if;
end $$;

create function public.admin_grant_stars(p_nick text, p_amount int, p_reason text default null) returns void
language plpgsql security definer set search_path = public as $$
declare v uuid;
begin
  if not is_admin() then raise exception 'Только администратор'; end if;
  select id into v from profiles where nick = lower(p_nick);
  if v is null then raise exception 'Пользователь не найден'; end if;
  update profiles set stars = stars + p_amount where id = v;
  insert into stars_log (user_id, amount, reason) values (v, p_amount, p_reason);
end $$;

revoke all on function public.admin_grant_username, public.admin_grant_number,
  public.admin_set_premium, public.admin_grant_stars from public, anon;
grant execute on function public.admin_grant_username, public.admin_grant_number,
  public.admin_set_premium, public.admin_grant_stars to authenticated;

-- 12. Стартовый FAQ
insert into public.faq (question, answer, sort) values
 ('Как сменить имя пользователя?', 'Профиль → Изменить. Имя от 2 до 10 символов.', 1),
 ('Что такое fPremium?', 'Подписка с адресом и часами работы в профиле и другими возможностями.', 2),
 ('Что такое fStars?', 'Внутренняя валюта fMessage.', 3);
