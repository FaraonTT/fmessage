-- fMessage v12: fStories (истории на 24 часа: текст и фото, реакции, просмотры, архив, аудитория). Выполнять после v11. Можно запускать повторно.
-- Аудитория: everyone (все), chats (только те, с кем есть личная переписка), only_me (только автор). Права проверяются в RLS.
-- Ответ на историю уходит обычным личным сообщением (таблица messages), отдельной таблицы нет.

create table if not exists public.stories (
  id bigserial primary key,
  user_id uuid not null references public.profiles(id) on delete cascade,
  kind text not null check (kind in ('text', 'photo')),
  body text check (body is null or char_length(body) <= 300),
  image_url text,
  color text not null default 'violet' check (color in ('violet', 'blue', 'green', 'orange', 'rose')),
  audience text not null default 'everyone' check (audience in ('everyone', 'chats', 'only_me')),
  created_at timestamptz not null default now(),
  expires_at timestamptz not null default now() + interval '24 hours',
  check ((kind = 'text' and body is not null) or (kind = 'photo' and image_url is not null))
);
create index if not exists stories_user_idx on public.stories (user_id, id desc);
create index if not exists stories_exp_idx on public.stories (expires_at);

create table if not exists public.story_views (
  story_id bigint not null references public.stories(id) on delete cascade,
  viewer_id uuid not null references public.profiles(id) on delete cascade,
  viewed_at timestamptz not null default now(),
  primary key (story_id, viewer_id)
);

create table if not exists public.story_reactions (
  story_id bigint not null references public.stories(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  emoji text not null check (emoji in ('👍', '🔥', '😂', '😮', '😍')),
  created_at timestamptz not null default now(),
  primary key (story_id, user_id)
);

alter table public.stories enable row level security;
alter table public.story_views enable row level security;
alter table public.story_reactions enable row level security;

-- Есть ли личная переписка с пользователем (для аудитории chats)
create or replace function public.has_chat_with(p_user uuid) returns boolean
language sql security definer stable set search_path = public as $$
  select exists (
    select 1 from public.messages
    where (sender = auth.uid() and receiver = p_user) or (sender = p_user and receiver = auth.uid()));
$$;

create or replace function public.can_see_story(p_story bigint) returns boolean
language sql security definer stable set search_path = public as $$
  select exists (
    select 1 from public.stories s
    where s.id = p_story and (
      s.user_id = auth.uid()
      or (s.expires_at > now() and (s.audience = 'everyone' or (s.audience = 'chats' and public.has_chat_with(s.user_id))))));
$$;

-- Политики
drop policy if exists stories_select on public.stories;
create policy stories_select on public.stories for select to authenticated using (
  user_id = auth.uid()
  or (expires_at > now() and (audience = 'everyone' or (audience = 'chats' and public.has_chat_with(user_id)))));
drop policy if exists stories_delete on public.stories;
create policy stories_delete on public.stories for delete to authenticated using (user_id = auth.uid());

drop policy if exists story_views_select on public.story_views;
create policy story_views_select on public.story_views for select to authenticated using (
  viewer_id = auth.uid()
  or exists (select 1 from public.stories s where s.id = story_id and s.user_id = auth.uid()));

drop policy if exists story_reactions_select on public.story_reactions;
create policy story_reactions_select on public.story_reactions for select to authenticated using (
  user_id = auth.uid()
  or exists (select 1 from public.stories s where s.id = story_id and s.user_id = auth.uid()));

-- Публикация (прямой INSERT запрещён): проверяется тип, длина, что фото лежит в папке автора, лимит 30 в сутки
create or replace function public.story_create(p_kind text, p_body text, p_image text, p_color text, p_audience text) returns bigint
language plpgsql security definer set search_path = public as $$
declare
  v_id bigint;
  v_body text := nullif(trim(coalesce(p_body, '')), '');
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if p_kind not in ('text', 'photo') then raise exception 'Неверный тип истории'; end if;
  if p_color not in ('violet', 'blue', 'green', 'orange', 'rose') then raise exception 'Неверный цвет'; end if;
  if p_audience not in ('everyone', 'chats', 'only_me') then raise exception 'Неверная аудитория'; end if;
  if v_body is not null and char_length(v_body) > 300 then raise exception 'Текст до 300 символов'; end if;
  if p_kind = 'text' and v_body is null then raise exception 'Введите текст'; end if;
  if p_kind = 'photo' and (p_image is null or p_image not like ('%/profile-media/' || auth.uid()::text || '/%')) then
    raise exception 'Неверное фото';
  end if;
  if (select count(*) from public.stories where user_id = auth.uid() and created_at > now() - interval '24 hours') >= 30 then
    raise exception 'Не больше 30 историй в сутки';
  end if;
  insert into public.stories (user_id, kind, body, image_url, color, audience)
    values (auth.uid(), p_kind, v_body, case when p_kind = 'photo' then p_image else null end, p_color, p_audience)
    returning id into v_id;
  return v_id;
end $$;

-- Просмотр (свои истории не считаются)
create or replace function public.story_view(p_story bigint) returns void
language plpgsql security definer set search_path = public as $$
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if not public.can_see_story(p_story) then raise exception 'История недоступна'; end if;
  insert into public.story_views (story_id, viewer_id)
    select id, auth.uid() from public.stories where id = p_story and user_id <> auth.uid()
    on conflict do nothing;
end $$;

-- Реакция (одна на пользователя, повтор меняет её)
create or replace function public.story_react(p_story bigint, p_emoji text) returns void
language plpgsql security definer set search_path = public as $$
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if p_emoji not in ('👍', '🔥', '😂', '😮', '😍') then raise exception 'Неверная реакция'; end if;
  if not public.can_see_story(p_story) then raise exception 'История недоступна'; end if;
  insert into public.story_reactions (story_id, user_id, emoji) values (p_story, auth.uid(), p_emoji)
    on conflict (story_id, user_id) do update set emoji = excluded.emoji, created_at = now();
end $$;

revoke all on function public.has_chat_with(uuid), public.can_see_story(bigint),
  public.story_create(text, text, text, text, text), public.story_view(bigint), public.story_react(bigint, text) from public;
grant execute on function public.has_chat_with(uuid), public.can_see_story(bigint),
  public.story_create(text, text, text, text, text), public.story_view(bigint), public.story_react(bigint, text) to authenticated;
grant select, delete on public.stories to authenticated;
grant select on public.story_views to authenticated;
grant select on public.story_reactions to authenticated;
