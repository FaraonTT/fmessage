-- fMessage v8: регистрация с почтой, вход по нику или почте, защита от перебора и мусорных аккаунтов.
-- Выполнять после v7. Можно запускать повторно.
-- Дополнительно в панели Supabase: Auth -> Providers -> Email: Confirm email = ВКЛ; шаблон «Confirm signup» с {{ .Token }} (см. task.md).

-- 1. Журнал неудачных входов по нику (доступен только функциям ниже)
create table if not exists public.login_attempts (
  key text primary key,
  fails int not null default 0,
  first_at timestamptz not null default now(),
  locked_until timestamptz
);
alter table public.login_attempts enable row level security;
revoke all on public.login_attempts from anon, authenticated;

-- 2. Свободен ли ник (неподтверждённые аккаунты старше 3 часов считаются свободными)
create or replace function public.nick_free(p_nick text) returns boolean
language sql security definer stable set search_path = public, auth as $$
  select lower(coalesce(p_nick, '')) ~ '^[a-z0-9_]{3,20}$' and not exists (
    select 1 from public.profiles p join auth.users u on u.id = p.id
    where p.nick = lower(p_nick)
      and (u.email_confirmed_at is not null or u.created_at > now() - interval '3 hours'));
$$;

-- 3. Вход по нику: проверяет пароль на сервере и отдаёт почту аккаунта ТОЛЬКО при верном пароле.
--    После 8 неверных попыток за 15 минут ник блокируется на 15 минут.
create or replace function public.login_email(p_nick text, p_password text) returns jsonb
language plpgsql security definer set search_path = public, auth, extensions as $$
declare
  v_nick text := lower(trim(coalesce(p_nick, '')));
  a public.login_attempts;
  v_email text;
  v_hash text;
begin
  select * into a from public.login_attempts where key = v_nick;
  if found and a.locked_until is not null and a.locked_until > now() then
    return jsonb_build_object('error',
      'Слишком много попыток. Повторите через ' || ceil(extract(epoch from (a.locked_until - now())) / 60)::int || ' мин.');
  end if;
  select u.email, u.encrypted_password into v_email, v_hash
    from public.profiles p join auth.users u on u.id = p.id where p.nick = v_nick;
  if v_hash is null or v_hash <> crypt(coalesce(p_password, ''), v_hash) then
    if v_hash is not null then
      insert into public.login_attempts as l (key, fails, first_at) values (v_nick, 1, now())
      on conflict (key) do update set
        fails = case when l.first_at < now() - interval '15 minutes' then 1 else l.fails + 1 end,
        first_at = case when l.first_at < now() - interval '15 minutes' then now() else l.first_at end,
        locked_until = null;
      update public.login_attempts set locked_until = now() + interval '15 minutes'
        where key = v_nick and fails >= 8;
    end if;
    return jsonb_build_object('error', 'Неверный ник или пароль');
  end if;
  delete from public.login_attempts where key = v_nick;
  return jsonb_build_object('email', v_email);
end $$;

revoke all on function public.nick_free(text), public.login_email(text, text) from public;
grant execute on function public.nick_free(text), public.login_email(text, text) to anon, authenticated;

-- 4. Новый пользователь: заодно удаляются неподтверждённые аккаунты старше 3 часов (освобождают ник)
create or replace function public.handle_new_user() returns trigger
language plpgsql security definer set search_path = public, auth as $$
begin
  delete from auth.users where email_confirmed_at is null and created_at < now() - interval '3 hours' and id <> new.id;
  insert into public.profiles (id, nick) values (new.id, lower(new.raw_user_meta_data->>'nick'));
  insert into public.profile_details (user_id) values (new.id);
  insert into public.user_settings (user_id) values (new.id);
  return new;
end $$;
