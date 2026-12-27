-- fMessage v19: поиск и подарки самому себе. Выполнять после v18. Можно запускать повторно. Сначала SQL, потом APK 1.6.

-- 1. Поиск людей по нику и имени пользователя
create or replace function public.search_people(p_q text)
returns table(id uuid, nick text, username text)
language sql security definer stable set search_path = public as $$
  select p.id, p.nick, p.username from profiles p
  where auth.uid() is not null and p.id <> auth.uid()
    and char_length(ltrim(trim(p_q), '@')) >= 2
    and (strpos(p.nick, lower(ltrim(trim(p_q), '@'))) > 0
      or strpos(lower(coalesce(p.username, '')), lower(ltrim(trim(p_q), '@'))) > 0)
  order by (p.nick = lower(ltrim(trim(p_q), '@'))) desc, p.nick
  limit 20
$$;

-- 2. Поиск групп и каналов по названию и адресу
create or replace function public.search_chats(p_q text)
returns table(id bigint, kind text, title text, slug text, members bigint)
language sql security definer stable set search_path = public as $$
  select c.id, c.kind::text, c.title::text, c.slug::text,
         (select count(*) from group_members m where m.chat_id = c.id)
  from group_chats c
  where auth.uid() is not null and c.slug <> 'general'
    and char_length(ltrim(trim(p_q), '@')) >= 2
    and (strpos(lower(c.title), lower(ltrim(trim(p_q), '@'))) > 0
      or strpos(c.slug, lower(ltrim(trim(p_q), '@'))) > 0)
  order by 5 desc
  limit 20
$$;

-- 3. Поиск по своим личным сообщениям
create or replace function public.search_messages(p_q text)
returns table(id bigint, peer uuid, nick text, body text, created_at timestamptz)
language sql security definer stable set search_path = public as $$
  select m.id, p.id, p.nick, m.body, m.created_at
  from messages m
  join profiles p on p.id = case when m.sender = auth.uid() then m.receiver else m.sender end
  where (m.sender = auth.uid() or m.receiver = auth.uid())
    and char_length(trim(p_q)) >= 2
    and strpos(lower(m.body), lower(trim(p_q))) > 0
  order by m.id desc
  limit 30
$$;

revoke all on function public.search_people(text), public.search_chats(text), public.search_messages(text) from public, anon;
grant execute on function public.search_people(text), public.search_chats(text), public.search_messages(text) to authenticated;

-- 4. Подарок можно отправить самому себе (копия send_gift из v18; себе сообщение в чат не создаётся)
create or replace function public.send_gift(p_gift text, p_to uuid, p_message text default null) returns void
language plpgsql security definer set search_path = public as $$
declare v_price int; v_cost int; v_title text; v_text text := coalesce(trim(p_message), '');
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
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
  if p_to <> auth.uid() then
    insert into messages (sender, receiver, body, gift_id, gift_price)
    values (auth.uid(), p_to, case when can_message(p_to) then v_text else '' end, p_gift, v_price);
  end if;
end $$;
