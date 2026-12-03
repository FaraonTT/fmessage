create table public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  nick text not null unique check (nick ~ '^[a-z0-9_]{3,20}$'),
  created_at timestamptz not null default now()
);

create table public.messages (
  id bigint generated always as identity primary key,
  sender uuid not null default auth.uid() references public.profiles(id) on delete cascade,
  receiver uuid not null references public.profiles(id) on delete cascade,
  body text not null check (char_length(body) between 1 and 4000),
  created_at timestamptz not null default now()
);
create index on public.messages (sender, id desc);
create index on public.messages (receiver, id desc);

alter table public.profiles enable row level security;
alter table public.messages enable row level security;

create policy "profiles read" on public.profiles for select to authenticated using (true);
create policy "messages read" on public.messages for select to authenticated using (auth.uid() in (sender, receiver));
create policy "messages send" on public.messages for insert to authenticated with check (sender = auth.uid());

create or replace function public.handle_new_user() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  insert into public.profiles (id, nick) values (new.id, lower(new.raw_user_meta_data->>'nick'));
  return new;
end $$;

create trigger on_auth_user_created after insert on auth.users
for each row execute function public.handle_new_user();

alter publication supabase_realtime add table public.messages;
