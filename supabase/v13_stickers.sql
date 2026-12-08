-- fMessage v13: стикеры. Выполнять после v12. Можно запускать повторно.
-- Набор (sticker_packs) содержит картинки (stickers), лежащие в bucket profile-media в папке автора под именем sticker-*.
-- Наборы общедоступны: любой пользователь добавляет чужой набор по адресу (slug). Стикер в чате — сообщение
-- с image_url и пустым текстом; отдельной таблицы для этого не нужно.

create table if not exists public.sticker_packs (
  id bigserial primary key,
  owner_id uuid not null references public.profiles(id) on delete cascade,
  title text not null check (char_length(title) between 1 and 40),
  slug text not null unique check (slug ~ '^[a-z0-9_]{3,32}$'),
  created_at timestamptz not null default now()
);

create table if not exists public.stickers (
  id bigserial primary key,
  pack_id bigint not null references public.sticker_packs(id) on delete cascade,
  image_url text not null,
  emoji text check (emoji is null or char_length(emoji) <= 8),
  created_at timestamptz not null default now()
);
create index if not exists stickers_pack_idx on public.stickers (pack_id, id);

create table if not exists public.user_sticker_packs (
  user_id uuid not null references public.profiles(id) on delete cascade,
  pack_id bigint not null references public.sticker_packs(id) on delete cascade,
  added_at timestamptz not null default now(),
  primary key (user_id, pack_id)
);

alter table public.sticker_packs enable row level security;
alter table public.stickers enable row level security;
alter table public.user_sticker_packs enable row level security;

drop policy if exists sticker_packs_select on public.sticker_packs;
create policy sticker_packs_select on public.sticker_packs for select to authenticated using (true);
drop policy if exists sticker_packs_delete on public.sticker_packs;
create policy sticker_packs_delete on public.sticker_packs for delete to authenticated using (owner_id = auth.uid());

drop policy if exists stickers_select on public.stickers;
create policy stickers_select on public.stickers for select to authenticated using (true);
drop policy if exists stickers_delete on public.stickers;
create policy stickers_delete on public.stickers for delete to authenticated using (
  exists (select 1 from public.sticker_packs p where p.id = pack_id and p.owner_id = auth.uid()));

drop policy if exists user_sticker_packs_select on public.user_sticker_packs;
create policy user_sticker_packs_select on public.user_sticker_packs for select to authenticated using (user_id = auth.uid());
drop policy if exists user_sticker_packs_delete on public.user_sticker_packs;
create policy user_sticker_packs_delete on public.user_sticker_packs for delete to authenticated using (user_id = auth.uid());

-- Создать набор (сразу добавляется владельцу). Лимит: 10 наборов на владельца
create or replace function public.sticker_pack_create(p_title text, p_slug text) returns bigint
language plpgsql security definer set search_path = public as $$
declare
  v_id bigint;
  v_slug text := lower(trim(coalesce(p_slug, '')));
  v_title text := trim(coalesce(p_title, ''));
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if char_length(v_title) < 1 or char_length(v_title) > 40 then raise exception 'Название: от 1 до 40 символов'; end if;
  if v_slug !~ '^[a-z0-9_]{3,32}$' then raise exception 'Адрес: a-z, 0-9, _, от 3 до 32 символов'; end if;
  if (select count(*) from public.sticker_packs where owner_id = auth.uid()) >= 10 then
    raise exception 'Можно создать не больше 10 наборов';
  end if;
  if exists (select 1 from public.sticker_packs where slug = v_slug) then raise exception 'Адрес уже занят'; end if;
  insert into public.sticker_packs (owner_id, title, slug) values (auth.uid(), v_title, v_slug) returning id into v_id;
  insert into public.user_sticker_packs (user_id, pack_id) values (auth.uid(), v_id);
  return v_id;
end $$;

-- Добавить стикер в свой набор: картинка должна лежать в папке автора и называться sticker-*, максимум 60 в наборе
create or replace function public.sticker_add(p_pack bigint, p_image text, p_emoji text) returns bigint
language plpgsql security definer set search_path = public as $$
declare v_id bigint;
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if not exists (select 1 from public.sticker_packs where id = p_pack and owner_id = auth.uid()) then
    raise exception 'Это не ваш набор';
  end if;
  if p_image is null or p_image not like ('%/profile-media/' || auth.uid()::text || '/sticker-%') then
    raise exception 'Неверная картинка';
  end if;
  if (select count(*) from public.stickers where pack_id = p_pack) >= 60 then raise exception 'В наборе не больше 60 стикеров'; end if;
  insert into public.stickers (pack_id, image_url, emoji) values (p_pack, p_image, nullif(trim(coalesce(p_emoji, '')), ''))
    returning id into v_id;
  return v_id;
end $$;

-- Добавить чужой (или свой) набор по адресу. Не больше 30 наборов у пользователя
create or replace function public.sticker_pack_install(p_slug text) returns bigint
language plpgsql security definer set search_path = public as $$
declare v_id bigint;
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  select id into v_id from public.sticker_packs where slug = lower(trim(coalesce(p_slug, '')));
  if v_id is null then raise exception 'Набор не найден'; end if;
  if (select count(*) from public.user_sticker_packs where user_id = auth.uid()) >= 30 then
    raise exception 'Не больше 30 наборов';
  end if;
  insert into public.user_sticker_packs (user_id, pack_id) values (auth.uid(), v_id) on conflict do nothing;
  return v_id;
end $$;

revoke all on function public.sticker_pack_create(text, text), public.sticker_add(bigint, text, text),
  public.sticker_pack_install(text) from public;
grant execute on function public.sticker_pack_create(text, text), public.sticker_add(bigint, text, text),
  public.sticker_pack_install(text) to authenticated;
grant select, delete on public.sticker_packs to authenticated;
grant select, delete on public.stickers to authenticated;
grant select, delete on public.user_sticker_packs to authenticated;
