-- fMessage v4: коллекционные номера короче 5 цифр (например +0000) можно сохранить в профиле.
-- Обычные номера по-прежнему 5-15 цифр и не начинаются с +0; +0... пропускает только триггер (нужно быть владельцем).
alter table public.profile_details drop constraint if exists profile_details_phone_check;
alter table public.profile_details add constraint profile_details_phone_check
  check (phone ~ '^\+[1-9][0-9]{4,14}$' or phone ~ '^\+0[0-9]{1,14}$');
