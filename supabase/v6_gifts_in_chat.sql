-- fMessage v6: подарок появляется сообщением в чате; перенос коллекционного имени снимает его у прежнего владельца.
-- Выполнить ДО установки приложения 1.8, иначе чаты не загрузятся. Можно запускать повторно.

-- 1. Поля сообщения-подарка
alter table public.messages
  add column if not exists gift_id text references public.gifts(id),
  add column if not exists gift_price int;

alter table public.messages drop constraint if exists messages_body_check;
alter table public.messages add constraint messages_body_check
  check (char_length(body) <= 4000 and (char_length(body) >= 1 or image_url is not null or gift_id is not null));

-- 2. Сообщение-подарок создаёт только send_gift: вручную подделать или удалить нельзя
drop policy if exists "messages send" on public.messages;
create policy "messages send" on public.messages for insert to authenticated
  with check (sender = auth.uid() and public.can_message(receiver) and gift_id is null and gift_price is null);

drop policy if exists "messages delete own" on public.messages;
create policy "messages delete own" on public.messages for delete to authenticated
  using (sender = auth.uid() and gift_id is null);

create or replace function public.edit_message(p_id bigint, p_body text) returns void
language plpgsql security definer set search_path = public as $$
begin
  if char_length(trim(p_body)) not between 1 and 4000 then
    raise exception 'Сообщение пустое или слишком длинное';
  end if;
  update messages set body = trim(p_body), edited_at = now()
  where id = p_id and sender = auth.uid() and image_url is null and gift_id is null;
  if not found then raise exception 'Нельзя изменить это сообщение'; end if;
end $$;

-- 3. Покупка подарка: списывает fStars, сохраняет подарок и пишет его в чат
create or replace function public.send_gift(p_gift text, p_to uuid, p_message text default null) returns void
language plpgsql security definer set search_path = public as $$
declare v_price int; v_title text; v_text text := coalesce(trim(p_message), '');
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if p_to = auth.uid() then raise exception 'Нельзя подарить подарок самому себе'; end if;
  if not exists (select 1 from profiles where id = p_to) then raise exception 'Пользователь не найден'; end if;
  select price, title into v_price, v_title from gifts where id = p_gift and active;
  if v_price is null then raise exception 'Подарок недоступен'; end if;
  update profiles set stars = stars - v_price where id = auth.uid() and stars >= v_price;
  if not found then raise exception 'Недостаточно fStars'; end if;
  insert into user_gifts (gift_id, sender_id, receiver_id, message) values (p_gift, auth.uid(), p_to, nullif(v_text, ''));
  insert into stars_log (user_id, amount, reason) values (auth.uid(), -v_price, 'Подарок «' || v_title || '»');
  -- если получатель закрыл личные сообщения, в чат попадает только сам подарок, без текста
  insert into messages (sender, receiver, body, gift_id, gift_price)
  values (auth.uid(), p_to, case when can_message(p_to) then v_text else '' end, p_gift, v_price);
end $$;

revoke all on function public.send_gift, public.edit_message from public, anon;
grant execute on function public.send_gift, public.edit_message to authenticated;

-- 4. Коллекционное имя сменило владельца: убрать его из основного имени у прежнего
create or replace function public.collectible_name_moved() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  update profiles set username = null
  where lower(username) = new.name and id is distinct from new.owner_id;
  return new;
end $$;
drop trigger if exists collectible_name_moved_t on public.collectible_usernames;
create trigger collectible_name_moved_t after insert or update of owner_id on public.collectible_usernames
for each row execute function public.collectible_name_moved();
