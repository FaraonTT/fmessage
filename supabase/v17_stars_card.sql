-- fMessage v17: перевод fStars показывается в чате карточкой, как подарок, но в профиль не попадает.
-- Выполнить ДО установки приложения 3.4. Можно запускать повторно.
--
-- Как устроено: карточка перевода - это сообщение с gift_id = 'stars' и gift_price = сумма.
-- Служебный подарок 'stars' неактивен, поэтому в магазине его нет; в user_gifts (профиль) ничего не пишется.
-- Подделать такое сообщение с клиента нельзя: политика "messages send" (v6) запрещает вставку сообщений с gift_id.

insert into public.gifts (id, title, price, active, sort)
values ('stars', 'Перевод fStars', 1, false, 0)
on conflict (id) do nothing;

create or replace function public.stars_send(p_to uuid, p_amount int, p_note text default null) returns void
language plpgsql security definer set search_path = public as $$
declare
  v_me text; v_to text;
  v_note text := nullif(trim(coalesce(p_note, '')), '');
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if p_to = auth.uid() then raise exception 'Нельзя отправить fStars самому себе'; end if;
  if p_amount is null or p_amount < 1 then raise exception 'Сумма должна быть больше нуля'; end if;
  if char_length(coalesce(v_note, '')) > 100 then raise exception 'Комментарий: до 100 символов'; end if;
  select nick into v_to from profiles where id = p_to;
  if v_to is null then raise exception 'Пользователь не найден'; end if;
  if exists (select 1 from blocked_users where user_id = p_to and blocked_id = auth.uid()) then
    raise exception 'Пользователь ограничил вам отправку';
  end if;
  -- обе строки блокируются в одном порядке: встречные переводы не зависают
  perform 1 from profiles where id in (auth.uid(), p_to) order by id for update;
  if (select stars::bigint from profiles where id = p_to) + p_amount > 2000000000 then
    raise exception 'У получателя слишком много fStars';
  end if;
  update profiles set stars = stars - p_amount where id = auth.uid() and stars >= p_amount;
  if not found then raise exception 'Недостаточно fStars'; end if;
  update profiles set stars = stars + p_amount where id = p_to;
  select nick into v_me from profiles where id = auth.uid();
  insert into stars_log (user_id, amount, reason) values
    (auth.uid(), -p_amount, 'Перевод @' || v_to),
    (p_to, p_amount, 'Перевод от @' || v_me);
  -- карточка перевода в чате; если получатель закрыл личные сообщения, комментарий не передаётся (как у подарков)
  insert into messages (sender, receiver, body, gift_id, gift_price)
  values (auth.uid(), p_to, case when can_message(p_to) then coalesce(v_note, '') else '' end, 'stars', p_amount);
end $$;

revoke all on function public.stars_send(uuid, int, text) from public, anon;
grant execute on function public.stars_send(uuid, int, text) to authenticated;
