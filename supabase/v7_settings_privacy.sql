-- fMessage v7: чёрный список, отчёты о прочтении, удаление аккаунта.
-- Выполнить ДО установки приложения 2.0. Можно запускать повторно.

-- 1. Отчёты о прочтении: можно отключить
alter table public.user_settings add column if not exists read_receipts boolean not null default true;

-- 2. Чёрный список (виден и меняется только владельцем)
create table if not exists public.blocked_users (
  user_id uuid not null default auth.uid() references public.profiles(id) on delete cascade,
  blocked_id uuid not null references public.profiles(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (user_id, blocked_id),
  check (user_id <> blocked_id)
);
alter table public.blocked_users enable row level security;
grant select, insert, delete on public.blocked_users to authenticated;
drop policy if exists "blocked own" on public.blocked_users;
create policy "blocked own" on public.blocked_users for all to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());

-- 3. До какого сообщения прочитан чат (виден только владельцу, пишет только mark_read)
create table if not exists public.chat_reads (
  user_id uuid not null references public.profiles(id) on delete cascade,
  peer_id uuid not null references public.profiles(id) on delete cascade,
  last_id bigint not null default 0,
  primary key (user_id, peer_id)
);
alter table public.chat_reads enable row level security;
grant select on public.chat_reads to authenticated;
drop policy if exists "reads own" on public.chat_reads;
create policy "reads own" on public.chat_reads for select to authenticated using (user_id = auth.uid());

create or replace function public.mark_read(p_peer uuid) returns void
language plpgsql security definer set search_path = public as $$
declare v bigint;
begin
  select max(id) into v from messages where sender = p_peer and receiver = auth.uid();
  if v is null then return; end if;
  insert into chat_reads (user_id, peer_id, last_id) values (auth.uid(), p_peer, v)
  on conflict (user_id, peer_id) do update set last_id = greatest(chat_reads.last_id, excluded.last_id);
  if coalesce((select read_receipts from user_settings where user_id = auth.uid()), true) then
    update messages set read_at = now()
    where receiver = auth.uid() and sender = p_peer and read_at is null and id <= v;
  end if;
end $$;

-- 4. Кому можно писать: не заблокирован, и личные сообщения открыты либо собеседник сам вам писал
create or replace function public.can_message(rcv uuid) returns boolean
language sql security definer stable set search_path = public as $$
  select not exists (select 1 from blocked_users b where b.user_id = rcv and b.blocked_id = auth.uid())
     and (coalesce((select s.allow_messages from user_settings s where s.user_id = rcv), true)
          or exists (select 1 from messages m where m.sender = rcv and m.receiver = auth.uid()))
$$;

-- 5. Заблокированный не может прислать и подарок
create or replace function public.send_gift(p_gift text, p_to uuid, p_message text default null) returns void
language plpgsql security definer set search_path = public as $$
declare v_price int; v_title text; v_text text := coalesce(trim(p_message), '');
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if p_to = auth.uid() then raise exception 'Нельзя подарить подарок самому себе'; end if;
  if not exists (select 1 from profiles where id = p_to) then raise exception 'Пользователь не найден'; end if;
  if exists (select 1 from blocked_users where user_id = p_to and blocked_id = auth.uid()) then
    raise exception 'Пользователь ограничил вам отправку';
  end if;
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

-- 6. Удаление своего аккаунта со всеми данными
create or replace function public.delete_account() returns void
language plpgsql security definer set search_path = public as $$
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if exists (select 1 from profiles where id = auth.uid() and nick = 'void_fworld') then
    raise exception 'Аккаунт администратора удалить нельзя';
  end if;
  update profiles set username = null where id = auth.uid();
  delete from auth.users where id = auth.uid();
end $$;

revoke all on function public.mark_read, public.send_gift, public.delete_account from public, anon;
grant execute on function public.mark_read, public.send_gift, public.delete_account to authenticated;
