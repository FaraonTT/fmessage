-- fMessage v9: убираем 3-часовой «кулдаун» на ник и удаление неподтверждённых аккаунтов по таймеру.
-- Выполнять после v8. Можно запускать повторно. Изменений в приложении не требует.

-- 1. Ник занят только тем аккаунтом, у которого подтверждена почта. Неподтверждённый никого не блокирует.
create or replace function public.nick_free(p_nick text) returns boolean
language sql security definer stable set search_path = public, auth as $$
  select lower(coalesce(p_nick, '')) ~ '^[a-z0-9_]{3,20}$' and not exists (
    select 1 from public.profiles p join auth.users u on u.id = p.id
    where p.nick = lower(p_nick) and u.email_confirmed_at is not null);
$$;

-- 2. Новый пользователь: неподтверждённый аккаунт с тем же ником освобождает его сразу,
--    без ожидания и без удаления аккаунтов «по таймеру».
create or replace function public.handle_new_user() returns trigger
language plpgsql security definer set search_path = public, auth as $$
begin
  delete from auth.users u using public.profiles p
   where p.id = u.id
     and p.nick = lower(new.raw_user_meta_data->>'nick')
     and u.email_confirmed_at is null
     and u.id <> new.id;
  insert into public.profiles (id, nick) values (new.id, lower(new.raw_user_meta_data->>'nick'));
  insert into public.profile_details (user_id) values (new.id);
  insert into public.user_settings (user_id) values (new.id);
  return new;
end $$;
