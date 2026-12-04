-- fMessage v5: функции чата — статусы прочтения, ответы, фото, редактирование и удаление сообщений.
-- Выполнить ДО установки приложения 1.6, иначе чаты не загрузятся.
alter table public.messages
  add column if not exists read_at timestamptz,
  add column if not exists reply_to bigint references public.messages(id) on delete set null,
  add column if not exists image_url text,
  add column if not exists edited_at timestamptz;

alter table public.messages drop constraint if exists messages_body_check;
alter table public.messages add constraint messages_body_check
  check (char_length(body) <= 4000 and (char_length(body) >= 1 or image_url is not null));

grant delete on public.messages to authenticated;
drop policy if exists "messages delete own" on public.messages;
create policy "messages delete own" on public.messages for delete to authenticated using (sender = auth.uid());

create or replace function public.mark_read(p_peer uuid) returns void
language sql security definer set search_path = public as $$
  update messages set read_at = now()
  where receiver = auth.uid() and sender = p_peer and read_at is null;
$$;

create or replace function public.edit_message(p_id bigint, p_body text) returns void
language plpgsql security definer set search_path = public as $$
begin
  if char_length(trim(p_body)) not between 1 and 4000 then
    raise exception 'Сообщение пустое или слишком длинное';
  end if;
  update messages set body = trim(p_body), edited_at = now()
  where id = p_id and sender = auth.uid() and image_url is null;
  if not found then raise exception 'Нельзя изменить это сообщение'; end if;
end $$;

revoke all on function public.mark_read, public.edit_message from public, anon;
grant execute on function public.mark_read, public.edit_message to authenticated;
