-- fMessage v14: fStars (переводы, покупка fPremium), подарки (продажа, передача, удаление), расширенный fPremium.
-- Выполнять после v13. Можно запускать повторно. Сначала SQL, потом APK 2.9.

-- 1. Новые поля
alter table public.user_settings
  add column if not exists ghost_story_views boolean not null default false,
  add column if not exists hide_gifts boolean not null default false;

alter table public.user_gifts add column if not exists price int not null default 0;
update public.user_gifts u set price = g.price from public.gifts g where g.id = u.gift_id and u.price = 0;

-- Подарок переживает удаление аккаунта отправителя (после передачи отправитель - прежний владелец)
alter table public.user_gifts alter column sender_id drop not null;
alter table public.user_gifts drop constraint if exists user_gifts_sender_id_fkey;
alter table public.user_gifts add constraint user_gifts_sender_id_fkey
  foreign key (sender_id) references public.profiles(id) on delete set null;

-- 2. Тарифы fPremium (цены в fStars, менять можно прямо в таблице)
create table if not exists public.premium_plans (
  id text primary key,
  title text not null,
  months int not null check (months > 0),
  price int not null check (price > 0),
  sort int not null default 0
);
insert into public.premium_plans (id, title, months, price, sort) values
  ('1m', '1 месяц', 1, 299, 1),
  ('3m', '3 месяца', 3, 599, 2),
  ('6m', '6 месяцев', 6, 899, 3),
  ('12m', '1 год', 12, 1500, 4)
on conflict (id) do nothing;

-- Ежедневный бонус fPremium и журнал передач подарков
create table if not exists public.daily_bonus (
  user_id uuid primary key references public.profiles(id) on delete cascade,
  last_claim timestamptz not null
);
create table if not exists public.gift_transfers (
  id bigint generated always as identity primary key,
  gift_row bigint not null,
  from_id uuid not null references public.profiles(id) on delete cascade,
  to_id uuid not null references public.profiles(id) on delete cascade,
  created_at timestamptz not null default now()
);
create index if not exists gift_transfers_from_idx on public.gift_transfers (from_id, created_at desc);

alter table public.premium_plans enable row level security;
alter table public.daily_bonus enable row level security;
alter table public.gift_transfers enable row level security;
grant select on public.premium_plans, public.daily_bonus, public.gift_transfers to authenticated;
drop policy if exists premium_plans_select on public.premium_plans;
create policy premium_plans_select on public.premium_plans for select to authenticated using (true);
drop policy if exists daily_bonus_select on public.daily_bonus;
create policy daily_bonus_select on public.daily_bonus for select to authenticated using (user_id = auth.uid());
drop policy if exists gift_transfers_select on public.gift_transfers;
create policy gift_transfers_select on public.gift_transfers for select to authenticated using (from_id = auth.uid());

-- 3. fPremium: скрытые подарки (прячет только при активной подписке)
create or replace function public.gifts_hidden(p_user uuid) returns boolean
language sql security definer stable set search_path = public as $$
  select coalesce((select s.hide_gifts from user_settings s where s.user_id = p_user), false) and is_premium(p_user)
$$;
drop policy if exists "user_gifts read" on public.user_gifts;
create policy "user_gifts read" on public.user_gifts for select to authenticated
  using (receiver_id = auth.uid() or not public.gifts_hidden(receiver_id));

-- 4. fStars: покупка fPremium (подписка продлевается с даты окончания)
create or replace function public.buy_premium(p_plan text) returns timestamptz
language plpgsql security definer set search_path = public as $$
declare v_months int; v_price int; v_title text; v_until timestamptz;
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  select months, price, title into v_months, v_price, v_title from premium_plans where id = p_plan;
  if v_price is null then raise exception 'Тариф не найден'; end if;
  update profiles set stars = stars - v_price where id = auth.uid() and stars >= v_price;
  if not found then raise exception 'Недостаточно fStars'; end if;
  update profiles
    set premium_until = greatest(coalesce(premium_until, now()), now()) + make_interval(months => v_months)
    where id = auth.uid() returning premium_until into v_until;
  insert into stars_log (user_id, amount, reason) values (auth.uid(), -v_price, 'fPremium: ' || v_title);
  return v_until;
end $$;

-- 5. fStars: перевод любой суммы другому пользователю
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
  if can_message(p_to) then
    insert into messages (sender, receiver, body)
    values (auth.uid(), p_to, '★ ' || p_amount || ' fStars' || coalesce(' — ' || v_note, ''));
  end if;
end $$;

-- 6. fPremium: ежедневный бонус (+3 fStars раз в 24 часа)
create or replace function public.claim_daily_bonus() returns int
language plpgsql security definer set search_path = public as $$
declare v_bonus constant int := 3; v_last timestamptz; v_left numeric;
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if not is_premium(auth.uid()) then raise exception 'Ежедневный бонус доступен с fPremium'; end if;
  insert into daily_bonus (user_id, last_claim) values (auth.uid(), now() - interval '2 days')
    on conflict (user_id) do nothing;
  select last_claim into v_last from daily_bonus where user_id = auth.uid() for update;
  if v_last > now() - interval '24 hours' then
    v_left := ceil(extract(epoch from (v_last + interval '24 hours' - now())) / 3600);
    raise exception 'Бонус уже получен. Следующий через % ч', v_left::int;
  end if;
  update daily_bonus set last_claim = now() where user_id = auth.uid();
  update profiles set stars = stars + v_bonus where id = auth.uid();
  insert into stars_log (user_id, amount, reason) values (auth.uid(), v_bonus, 'Ежедневный бонус fPremium');
  return v_bonus;
end $$;

-- 7. Подарки: продажа за 85% цены, удаление, передача (5 в сутки, у fPremium без лимита)
create or replace function public.gift_sell(p_id bigint) returns int
language plpgsql security definer set search_path = public as $$
declare v_gift text; v_price int; v_get int; v_title text;
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  delete from user_gifts where id = p_id and receiver_id = auth.uid() returning gift_id, price into v_gift, v_price;
  if not found then raise exception 'Подарок не найден'; end if;
  v_get := (v_price::bigint * 85 / 100)::int;
  if v_get < 1 then raise exception 'Этот подарок нельзя продать, его можно только удалить'; end if;
  select title into v_title from gifts where id = v_gift;
  update profiles set stars = stars + v_get where id = auth.uid();
  insert into stars_log (user_id, amount, reason)
    values (auth.uid(), v_get, 'Продажа подарка «' || coalesce(v_title, v_gift) || '»');
  return v_get;
end $$;

create or replace function public.gift_delete(p_id bigint) returns void
language plpgsql security definer set search_path = public as $$
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  delete from user_gifts where id = p_id and receiver_id = auth.uid();
  if not found then raise exception 'Подарок не найден'; end if;
end $$;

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
  -- строка профиля блокируется, чтобы параллельные передачи не обошли лимит
  perform 1 from profiles where id = auth.uid() for update;
  select gift_id, price into v_gift, v_price from user_gifts where id = p_id and receiver_id = auth.uid() for update;
  if not found then raise exception 'Подарок не найден'; end if;
  if not is_premium(auth.uid()) then
    select count(*) into v_used from gift_transfers where from_id = auth.uid() and created_at > now() - interval '24 hours';
    if v_used >= 5 then raise exception 'Лимит передач: 5 в сутки. С fPremium без ограничений'; end if;
  end if;
  update user_gifts set receiver_id = p_to, sender_id = auth.uid(), message = null, created_at = now() where id = p_id;
  insert into gift_transfers (gift_row, from_id, to_id) values (p_id, auth.uid(), p_to);
  insert into messages (sender, receiver, body, gift_id, gift_price) values (auth.uid(), p_to, '', v_gift, v_price);
end $$;

-- 8. Покупка подарка: у fPremium скидка 10%, цена подарка запоминается для продажи и передачи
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
  v_cost := case when is_premium(auth.uid()) then ceil(v_price * 0.9)::int else v_price end;
  update profiles set stars = stars - v_cost where id = auth.uid() and stars >= v_cost;
  if not found then raise exception 'Недостаточно fStars'; end if;
  insert into user_gifts (gift_id, sender_id, receiver_id, message, price)
    values (p_gift, auth.uid(), p_to, nullif(v_text, ''), v_price);
  insert into stars_log (user_id, amount, reason)
    values (auth.uid(), -v_cost, 'Подарок «' || v_title || '»' || case when v_cost < v_price then ' (скидка fPremium)' else '' end);
  -- если получатель закрыл личные сообщения, в чат попадает только сам подарок, без текста
  insert into messages (sender, receiver, body, gift_id, gift_price)
  values (auth.uid(), p_to, case when can_message(p_to) then v_text else '' end, p_gift, v_price);
end $$;

-- 9. fPremium: группы и каналы (30 вместо 10)
create or replace function public.create_chat(p_kind text, p_title text, p_slug text) returns bigint
language plpgsql security definer set search_path = public as $$
declare
  v_id bigint;
  v_slug text := lower(trim(coalesce(p_slug, '')));
  v_title text := trim(coalesce(p_title, ''));
  v_limit int := case when is_premium(auth.uid()) then 30 else 10 end;
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if p_kind not in ('group', 'channel') then raise exception 'Неверный тип'; end if;
  if char_length(v_title) < 1 or char_length(v_title) > 60 then raise exception 'Название: от 1 до 60 символов'; end if;
  if v_slug !~ '^[a-z0-9_]{3,32}$' then raise exception 'Адрес: a-z, 0-9, _, от 3 до 32 символов'; end if;
  if (select count(*) from public.group_chats where owner_id = auth.uid()) >= v_limit then
    raise exception 'Можно создать не больше % групп и каналов', v_limit;
  end if;
  if exists (select 1 from public.group_chats where slug = v_slug) then raise exception 'Адрес уже занят'; end if;
  insert into public.group_chats (kind, title, slug, owner_id) values (p_kind, v_title, v_slug, auth.uid()) returning id into v_id;
  insert into public.group_members (chat_id, user_id, role) values (v_id, auth.uid(), 'owner');
  return v_id;
end $$;

-- 10. fPremium: истории (100 в сутки вместо 30, живут 48 часов вместо 24) и анонимный просмотр
create or replace function public.story_create(p_kind text, p_body text, p_image text, p_color text, p_audience text) returns bigint
language plpgsql security definer set search_path = public as $$
declare
  v_id bigint;
  v_body text := nullif(trim(coalesce(p_body, '')), '');
  v_prem boolean := is_premium(auth.uid());
  v_limit int := case when is_premium(auth.uid()) then 100 else 30 end;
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
  if (select count(*) from public.stories where user_id = auth.uid() and created_at > now() - interval '24 hours') >= v_limit then
    raise exception 'Не больше % историй в сутки', v_limit;
  end if;
  insert into public.stories (user_id, kind, body, image_url, color, audience, expires_at)
    values (auth.uid(), p_kind, v_body, case when p_kind = 'photo' then p_image else null end, p_color, p_audience,
            now() + case when v_prem then interval '48 hours' else interval '24 hours' end)
    returning id into v_id;
  return v_id;
end $$;

create or replace function public.story_view(p_story bigint) returns void
language plpgsql security definer set search_path = public as $$
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if not public.can_see_story(p_story) then raise exception 'История недоступна'; end if;
  -- анонимный просмотр: только при активном fPremium
  if is_premium(auth.uid())
     and coalesce((select s.ghost_story_views from user_settings s where s.user_id = auth.uid()), false) then
    return;
  end if;
  insert into public.story_views (story_id, viewer_id)
    select id, auth.uid() from public.stories where id = p_story and user_id <> auth.uid()
    on conflict do nothing;
end $$;

-- 11. fPremium: стикеры (30 наборов вместо 10, 120 стикеров в наборе вместо 60, 100 добавленных наборов вместо 30)
create or replace function public.sticker_pack_create(p_title text, p_slug text) returns bigint
language plpgsql security definer set search_path = public as $$
declare
  v_id bigint;
  v_slug text := lower(trim(coalesce(p_slug, '')));
  v_title text := trim(coalesce(p_title, ''));
  v_limit int := case when is_premium(auth.uid()) then 30 else 10 end;
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if char_length(v_title) < 1 or char_length(v_title) > 40 then raise exception 'Название: от 1 до 40 символов'; end if;
  if v_slug !~ '^[a-z0-9_]{3,32}$' then raise exception 'Адрес: a-z, 0-9, _, от 3 до 32 символов'; end if;
  if (select count(*) from public.sticker_packs where owner_id = auth.uid()) >= v_limit then
    raise exception 'Можно создать не больше % наборов', v_limit;
  end if;
  if exists (select 1 from public.sticker_packs where slug = v_slug) then raise exception 'Адрес уже занят'; end if;
  insert into public.sticker_packs (owner_id, title, slug) values (auth.uid(), v_title, v_slug) returning id into v_id;
  insert into public.user_sticker_packs (user_id, pack_id) values (auth.uid(), v_id);
  return v_id;
end $$;

create or replace function public.sticker_add(p_pack bigint, p_image text, p_emoji text) returns bigint
language plpgsql security definer set search_path = public as $$
declare v_id bigint; v_limit int := case when is_premium(auth.uid()) then 120 else 60 end;
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if not exists (select 1 from public.sticker_packs where id = p_pack and owner_id = auth.uid()) then
    raise exception 'Это не ваш набор';
  end if;
  if p_image is null or p_image not like ('%/profile-media/' || auth.uid()::text || '/sticker-%') then
    raise exception 'Неверная картинка';
  end if;
  if (select count(*) from public.stickers where pack_id = p_pack) >= v_limit then
    raise exception 'В наборе не больше % стикеров', v_limit;
  end if;
  insert into public.stickers (pack_id, image_url, emoji) values (p_pack, p_image, nullif(trim(coalesce(p_emoji, '')), ''))
    returning id into v_id;
  return v_id;
end $$;

create or replace function public.sticker_pack_install(p_slug text) returns bigint
language plpgsql security definer set search_path = public as $$
declare v_id bigint; v_limit int := case when is_premium(auth.uid()) then 100 else 30 end;
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  select id into v_id from public.sticker_packs where slug = lower(trim(coalesce(p_slug, '')));
  if v_id is null then raise exception 'Набор не найден'; end if;
  if (select count(*) from public.user_sticker_packs where user_id = auth.uid()) >= v_limit then
    raise exception 'Не больше % наборов', v_limit;
  end if;
  insert into public.user_sticker_packs (user_id, pack_id) values (auth.uid(), v_id) on conflict do nothing;
  return v_id;
end $$;

-- 12. fPremium: обращения в поддержку помечаются звёздочкой (видно администратору)
create or replace function public.ticket_priority() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  if is_premium(new.user_id) and left(new.subject, 1) <> '★' then
    new.subject := '★ ' || left(new.subject, 96);
  end if;
  return new;
end $$;
drop trigger if exists ticket_priority_t on public.support_tickets;
create trigger ticket_priority_t before insert on public.support_tickets
for each row execute function public.ticket_priority();

-- 13. Права на новые функции
revoke all on function public.buy_premium(text), public.stars_send(uuid, int, text), public.claim_daily_bonus(),
  public.gift_sell(bigint), public.gift_delete(bigint), public.gift_transfer(bigint, uuid),
  public.gifts_hidden(uuid) from public, anon;
grant execute on function public.buy_premium(text), public.stars_send(uuid, int, text), public.claim_daily_bonus(),
  public.gift_sell(bigint), public.gift_delete(bigint), public.gift_transfer(bigint, uuid),
  public.gifts_hidden(uuid) to authenticated;

-- 14. Вопросы в FAQ
insert into public.faq (question, answer, sort)
select v.q, v.a, v.s from (values
  ('Как купить fPremium?', 'Настройки → fPremium → выберите тариф. Оплата в fStars: месяц 299, 3 месяца 599, 6 месяцев 899, год 1500. Подписка продлевается с даты окончания.', 20),
  ('Как отправить fStars другому пользователю?', 'Настройки → fStars → «Отправить ★» или кнопка «Отправить ★» в профиле человека. Сумма любая, она списывается с вашего баланса.', 21),
  ('Что можно делать с подарками?', 'Откройте подарок в профиле: продать за 85% цены, передать другому пользователю (5 в сутки, у fPremium без ограничений) или удалить.', 22)
) as v(q, a, s)
where not exists (select 1 from public.faq f where f.question = v.q);
