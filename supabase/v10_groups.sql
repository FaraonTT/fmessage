-- fMessage v10: группы и каналы (текстовые сообщения). Выполнять после v9. Можно запускать повторно.
-- Группа: пишут все участники. Канал: пишет только владелец, остальные читают. Вступление по адресу (slug).
-- Таблица channels (канал в профиле) не трогается.

create table if not exists public.group_chats (
  id bigserial primary key,
  kind text not null check (kind in ('group', 'channel')),
  title text not null check (char_length(title) between 1 and 60),
  slug text not null unique check (slug ~ '^[a-z0-9_]{3,32}$'),
  owner_id uuid not null references public.profiles(id) on delete cascade,
  created_at timestamptz not null default now()
);

create table if not exists public.group_members (
  chat_id bigint not null references public.group_chats(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  role text not null default 'member' check (role in ('owner', 'member')),
  joined_at timestamptz not null default now(),
  primary key (chat_id, user_id)
);

create table if not exists public.group_messages (
  id bigserial primary key,
  chat_id bigint not null references public.group_chats(id) on delete cascade,
  sender_id uuid not null references public.profiles(id) on delete cascade,
  body text not null check (char_length(body) between 1 and 2000),
  created_at timestamptz not null default now()
);
create index if not exists group_messages_chat_idx on public.group_messages (chat_id, id desc);
create index if not exists group_members_user_idx on public.group_members (user_id);

alter table public.group_chats enable row level security;
alter table public.group_members enable row level security;
alter table public.group_messages enable row level security;

-- Помощники (security definer без рекурсии в политиках)
create or replace function public.is_chat_member(p_chat bigint) returns boolean
language sql security definer stable set search_path = public as $$
  select exists (select 1 from public.group_members where chat_id = p_chat and user_id = auth.uid());
$$;

create or replace function public.can_post_chat(p_chat bigint) returns boolean
language sql security definer stable set search_path = public as $$
  select exists (
    select 1 from public.group_members m join public.group_chats c on c.id = m.chat_id
    where m.chat_id = p_chat and m.user_id = auth.uid() and (c.kind = 'group' or m.role = 'owner'));
$$;

-- Политики
drop policy if exists group_chats_select on public.group_chats;
create policy group_chats_select on public.group_chats for select to authenticated
  using (owner_id = auth.uid() or public.is_chat_member(id));
drop policy if exists group_chats_delete on public.group_chats;
create policy group_chats_delete on public.group_chats for delete to authenticated
  using (owner_id = auth.uid());

drop policy if exists group_members_select on public.group_members;
create policy group_members_select on public.group_members for select to authenticated
  using (user_id = auth.uid() or public.is_chat_member(chat_id));
drop policy if exists group_members_delete on public.group_members;
create policy group_members_delete on public.group_members for delete to authenticated
  using (user_id = auth.uid() and role <> 'owner');

drop policy if exists group_messages_select on public.group_messages;
create policy group_messages_select on public.group_messages for select to authenticated
  using (public.is_chat_member(chat_id));
drop policy if exists group_messages_insert on public.group_messages;
create policy group_messages_insert on public.group_messages for insert to authenticated
  with check (sender_id = auth.uid() and public.can_post_chat(chat_id));

-- Создание (только через функцию: сразу добавляет владельца в участники)
create or replace function public.create_chat(p_kind text, p_title text, p_slug text) returns bigint
language plpgsql security definer set search_path = public as $$
declare
  v_id bigint;
  v_slug text := lower(trim(coalesce(p_slug, '')));
  v_title text := trim(coalesce(p_title, ''));
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if p_kind not in ('group', 'channel') then raise exception 'Неверный тип'; end if;
  if char_length(v_title) < 1 or char_length(v_title) > 60 then raise exception 'Название: от 1 до 60 символов'; end if;
  if v_slug !~ '^[a-z0-9_]{3,32}$' then raise exception 'Адрес: a-z, 0-9, _, от 3 до 32 символов'; end if;
  if (select count(*) from public.group_chats where owner_id = auth.uid()) >= 10 then
    raise exception 'Можно создать не больше 10 групп и каналов';
  end if;
  if exists (select 1 from public.group_chats where slug = v_slug) then raise exception 'Адрес уже занят'; end if;
  insert into public.group_chats (kind, title, slug, owner_id) values (p_kind, v_title, v_slug, auth.uid()) returning id into v_id;
  insert into public.group_members (chat_id, user_id, role) values (v_id, auth.uid(), 'owner');
  return v_id;
end $$;

-- Вступление по адресу
create or replace function public.join_by_slug(p_slug text) returns bigint
language plpgsql security definer set search_path = public as $$
declare v_id bigint;
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  select id into v_id from public.group_chats where slug = lower(trim(coalesce(p_slug, '')));
  if v_id is null then raise exception 'Группа или канал не найдены'; end if;
  insert into public.group_members (chat_id, user_id) values (v_id, auth.uid()) on conflict do nothing;
  return v_id;
end $$;

-- Права
revoke all on function public.is_chat_member(bigint), public.can_post_chat(bigint),
  public.create_chat(text, text, text), public.join_by_slug(text) from public;
grant execute on function public.is_chat_member(bigint), public.can_post_chat(bigint),
  public.create_chat(text, text, text), public.join_by_slug(text) to authenticated;
grant select, delete on public.group_chats to authenticated;
grant select, delete on public.group_members to authenticated;
grant select, insert on public.group_messages to authenticated;
grant usage, select on sequence public.group_messages_id_seq to authenticated;
