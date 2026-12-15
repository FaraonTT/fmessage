-- fMessage v18: общий чат и подарок Happy Birthday.
-- Выполнять после v17. Можно запускать повторно. Сначала SQL, потом APK 1.5.

-- 1. Общий чат: обычная группа со slug 'general'. Читают и пишут все вошедшие пользователи, вступать не нужно.
-- Владелец — void_fworld (он должен существовать).
do $$
declare v_owner uuid;
begin
  if not exists (select 1 from public.group_chats where slug = 'general') then
    select id into v_owner from public.profiles where nick = 'void_fworld';
    if v_owner is null then raise exception 'Не найден профиль void_fworld: он нужен как владелец общего чата'; end if;
    insert into public.group_chats (kind, title, slug, owner_id) values ('group', 'Общий чат', 'general', v_owner);
  end if;
end $$;

create or replace function public.is_chat_member(p_chat bigint) returns boolean
language sql security definer stable set search_path = public as $$
  select exists (select 1 from public.group_members where chat_id = p_chat and user_id = auth.uid())
      or exists (select 1 from public.group_chats where id = p_chat and slug = 'general' and auth.uid() is not null);
$$;

create or replace function public.can_post_chat(p_chat bigint) returns boolean
language sql security definer stable set search_path = public as $$
  select exists (
    select 1 from public.group_members m join public.group_chats c on c.id = m.chat_id
    where m.chat_id = p_chat and m.user_id = auth.uid() and (c.kind = 'group' or m.role = 'owner'))
      or exists (select 1 from public.group_chats where id = p_chat and slug = 'general' and auth.uid() is not null);
$$;

-- Общий чат нельзя удалить (ни из приложения, ни случайно)
create or replace function public.protect_general() returns trigger
language plpgsql as $$
begin
  if old.slug = 'general' then raise exception 'Общий чат нельзя удалить'; end if;
  return old;
end $$;
drop trigger if exists protect_general_t on public.group_chats;
create trigger protect_general_t before delete on public.group_chats
for each row execute function public.protect_general();

-- Модерация: администратор может удалять сообщения групп (в приложении кнопки пока нет, только через Supabase)
drop policy if exists group_messages_admin_delete on public.group_messages;
create policy group_messages_admin_delete on public.group_messages for delete to authenticated using (public.is_admin());
grant delete on public.group_messages to authenticated;

-- 2. Подарок Happy Birthday: цена 0 ★
alter table public.gifts drop constraint if exists gifts_price_check;
alter table public.gifts add constraint gifts_price_check check (price >= 0);
insert into public.gifts (id, title, price, sort) values ('happy_birthday', 'Happy Birthday', 0, 5)
on conflict (id) do nothing;

-- Учёт: один раз в год от отправителя к получателю
create table if not exists public.birthday_gifts (
  sender_id uuid not null references public.profiles(id) on delete cascade,
  receiver_id uuid not null references public.profiles(id) on delete cascade,
  year int not null,
  primary key (sender_id, receiver_id, year)
);
alter table public.birthday_gifts enable row level security;
revoke all on public.birthday_gifts from anon, authenticated;

-- День рождения сегодня (по московскому времени) и показывается в профиле (show_birthday)
create or replace function public.is_birthday_today(p_user uuid) returns boolean
language sql security definer stable set search_path = public as $$
  select exists (
    select 1 from profile_details d
    left join user_settings s on s.user_id = d.user_id
    where d.user_id = p_user and d.birthday is not null and coalesce(s.show_birthday, false)
      and to_char(d.birthday, 'MM-DD') = to_char((now() at time zone 'Europe/Moscow')::date, 'MM-DD'));
$$;
revoke all on function public.is_birthday_today(uuid) from public, anon;
grant execute on function public.is_birthday_today(uuid) to authenticated;

-- Покупка/отправка подарка: к версии v14 добавлены правила для happy_birthday и бесплатных подарков
create or replace function public.send_gift(p_gift text, p_to uuid, p_message text default null) returns void
language plpgsql security definer set search_path = public as $$
declare v_price int; v_cost int; v_title text; v_text text := coalesce(trim(p_message), '');
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if p_to = auth.uid() then raise exception 'Нельзя подарить подарок самому себе'; end if;
  if not exists (select 1 from profiles where id = p_to) then raise exception 'Пользователь не найден'; end if;
  if exists (select 1 from blocked_users where user_id = p_to and blocked_id = auth.uid()) then
    raise exception 'Пользователь ограничил вам отправку';
  end if;
  select price, title into v_price, v_title from gifts where id = p_gift and active;
  if v_price is null then raise exception 'Подарок недоступен'; end if;
  if p_gift = 'happy_birthday' then
    if not is_birthday_today(p_to) then
      raise exception 'Этот подарок можно отправить только в день рождения получателя';
    end if;
    insert into birthday_gifts (sender_id, receiver_id, year)
      values (auth.uid(), p_to, extract(year from (now() at time zone 'Europe/Moscow'))::int)
      on conflict do nothing;
    if not found then raise exception 'Вы уже дарили этот подарок пользователю в этом году'; end if;
  end if;
  v_cost := case when is_premium(auth.uid()) then ceil(v_price * 0.9)::int else v_price end;
  update profiles set stars = stars - v_cost where id = auth.uid() and stars >= v_cost;
  if not found then raise exception 'Недостаточно fStars'; end if;
  insert into user_gifts (gift_id, sender_id, receiver_id, message, price)
    values (p_gift, auth.uid(), p_to, nullif(v_text, ''), v_price);
  if v_cost > 0 then
    insert into stars_log (user_id, amount, reason)
      values (auth.uid(), -v_cost, 'Подарок «' || v_title || '»' || case when v_cost < v_price then ' (скидка fPremium)' else '' end);
  end if;
  -- если получатель закрыл личные сообщения, в чат попадает только сам подарок, без текста
  insert into messages (sender, receiver, body, gift_id, gift_price)
  values (auth.uid(), p_to, case when can_message(p_to) then v_text else '' end, p_gift, v_price);
end $$;

-- Передача: Happy Birthday передать нельзя (иначе его получил бы не именинник)
create or replace function public.gift_transfer(p_id bigint, p_to uuid) returns void
language plpgsql security definer set search_path = public as $$
declare v_gift text; v_price int; v_used int;
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if p_to = auth.uid() then raise exception 'Нельзя передать подарок самому себе'; end if;
  if not exists (select 1 from profiles where id = p_to) then raise exception 'Пользователь не найден'; end if;
  if exists (select 1 from blocked_users where user_id = p_to and blocked_id = auth.uid()) then
    raise exception 'Пользователь ограничил вам отправку';
  end if;
  perform 1 from profiles where id = auth.uid() for update;
  select gift_id, price into v_gift, v_price from user_gifts where id = p_id and receiver_id = auth.uid() for update;
  if not found then raise exception 'Подарок не найден'; end if;
  if v_gift = 'happy_birthday' then raise exception 'Этот подарок нельзя передать'; end if;
  if not is_premium(auth.uid()) then
    select count(*) into v_used from gift_transfers where from_id = auth.uid() and created_at > now() - interval '24 hours';
    if v_used >= 5 then raise exception 'Лимит передач: 5 в сутки. С fPremium без ограничений'; end if;
  end if;
  update user_gifts set receiver_id = p_to, sender_id = auth.uid(), message = null, created_at = now() where id = p_id;
  insert into gift_transfers (gift_row, from_id, to_id) values (p_id, auth.uid(), p_to);
  insert into messages (sender, receiver, body, gift_id, gift_price) values (auth.uid(), p_to, '', v_gift, v_price);
end $$;
