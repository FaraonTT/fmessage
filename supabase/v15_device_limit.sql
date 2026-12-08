-- fMessage v15: не больше 4 аккаунтов на одном устройстве (проверка на сервере).
-- Выполнять после v14. Можно запускать повторно.
-- Устройство определяется по хэшу ANDROID_ID (IMEI обычным приложениям недоступен с Android 10).

create table if not exists public.device_accounts (
  hw text not null check (hw ~ '^[0-9a-f]{64}$'),
  user_id uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (hw, user_id)
);
alter table public.device_accounts enable row level security;
revoke all on public.device_accounts from anon, authenticated;

-- Занимает место на устройстве для текущего аккаунта. Если уже 4 других аккаунта, отказывает.
create or replace function public.device_claim(p_hw text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare
  v_uid uuid := auth.uid();
  n int;
  lim constant int := 4;
begin
  if v_uid is null then
    return jsonb_build_object('ok', false, 'error', 'Нет доступа');
  end if;
  if p_hw is null or p_hw !~ '^[0-9a-f]{64}$' then
    return jsonb_build_object('ok', false, 'error', 'Неверный код устройства');
  end if;
  perform pg_advisory_xact_lock(hashtext(p_hw));
  select count(*) into n from public.device_accounts where hw = p_hw;
  if exists (select 1 from public.device_accounts where hw = p_hw and user_id = v_uid) then
    return jsonb_build_object('ok', true, 'used', n, 'limit', lim);
  end if;
  if n >= lim then
    return jsonb_build_object('ok', false, 'used', n, 'limit', lim,
      'error', 'Устройство заняло ' || n || '/' || lim || ' аккаунтов');
  end if;
  insert into public.device_accounts (hw, user_id) values (p_hw, v_uid);
  return jsonb_build_object('ok', true, 'used', n + 1, 'limit', lim);
end $$;

-- Освобождает место (выход из аккаунта на этом устройстве)
create or replace function public.device_release(p_hw text) returns void
language sql security definer set search_path = public as $$
  delete from public.device_accounts where hw = p_hw and user_id = auth.uid();
$$;

revoke all on function public.device_claim(text), public.device_release(text) from public;
grant execute on function public.device_claim(text), public.device_release(text) to authenticated;
