-- fMessage v11: fGames (крестики-нолики с другом, Memory, Угадай слово, Reaction). Выполнять после v10. Можно запускать повторно.
-- Крестики-нолики: все ходы и победа проверяются на сервере (ttt_move). Одиночные игры: результат пишет клиент
-- (game_submit проверяет диапазоны и частоту, но не может доказать, что игра была сыграна честно).

create table if not exists public.ttt_games (
  id bigserial primary key,
  x_id uuid not null references public.profiles(id) on delete cascade,
  o_id uuid not null references public.profiles(id) on delete cascade,
  board text not null default '---------' check (char_length(board) = 9),
  turn uuid not null,
  status text not null default 'active' check (status in ('active', 'won', 'draw')),
  winner uuid references public.profiles(id) on delete set null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  check (x_id <> o_id)
);
create index if not exists ttt_games_x_idx on public.ttt_games (x_id);
create index if not exists ttt_games_o_idx on public.ttt_games (o_id);

create table if not exists public.game_results (
  id bigserial primary key,
  user_id uuid not null references public.profiles(id) on delete cascade,
  game text not null check (game in ('ttt', 'memory', 'word', 'reaction')),
  outcome text not null check (outcome in ('win', 'loss', 'draw', 'done')),
  score int,
  opponent_id uuid references public.profiles(id) on delete set null,
  created_at timestamptz not null default now()
);
create index if not exists game_results_user_idx on public.game_results (user_id, id desc);
create index if not exists game_results_game_idx on public.game_results (game, user_id);

alter table public.ttt_games enable row level security;
alter table public.game_results enable row level security;

drop policy if exists ttt_games_select on public.ttt_games;
create policy ttt_games_select on public.ttt_games for select to authenticated
  using (auth.uid() in (x_id, o_id));
drop policy if exists game_results_select on public.game_results;
create policy game_results_select on public.game_results for select to authenticated
  using (user_id = auth.uid());

-- Начать игру (если с этим игроком уже есть активная, вернётся она)
create or replace function public.ttt_start(p_opponent uuid) returns bigint
language plpgsql security definer set search_path = public as $$
declare v_id bigint;
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if p_opponent is null or p_opponent = auth.uid() then raise exception 'Выберите другого игрока'; end if;
  if not exists (select 1 from public.profiles where id = p_opponent) then raise exception 'Игрок не найден'; end if;
  select id into v_id from public.ttt_games
    where status = 'active'
      and ((x_id = auth.uid() and o_id = p_opponent) or (x_id = p_opponent and o_id = auth.uid()))
    limit 1;
  if v_id is not null then return v_id; end if;
  if (select count(*) from public.ttt_games where status = 'active' and (x_id = auth.uid() or o_id = auth.uid())) >= 20 then
    raise exception 'Слишком много активных игр';
  end if;
  insert into public.ttt_games (x_id, o_id, turn) values (auth.uid(), p_opponent, auth.uid()) returning id into v_id;
  return v_id;
end $$;

-- Ход (клетка 0..8). Сервер проверяет очередь, занятость клетки, победу и ничью
create or replace function public.ttt_move(p_game bigint, p_cell int) returns void
language plpgsql security definer set search_path = public as $$
declare
  g public.ttt_games%rowtype;
  lines int[] := array[1,2,3, 4,5,6, 7,8,9, 1,4,7, 2,5,8, 3,6,9, 1,5,9, 3,5,7];
  sym text;
  nb text;
  other uuid;
  won boolean := false;
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  select * into g from public.ttt_games where id = p_game for update;
  if not found then raise exception 'Игра не найдена'; end if;
  if auth.uid() not in (g.x_id, g.o_id) then raise exception 'Игра не найдена'; end if;
  if g.status <> 'active' then raise exception 'Игра уже окончена'; end if;
  if g.turn <> auth.uid() then raise exception 'Сейчас не ваш ход'; end if;
  if p_cell is null or p_cell < 0 or p_cell > 8 then raise exception 'Неверная клетка'; end if;
  if substr(g.board, p_cell + 1, 1) <> '-' then raise exception 'Клетка занята'; end if;
  sym := case when auth.uid() = g.x_id then 'X' else 'O' end;
  other := case when auth.uid() = g.x_id then g.o_id else g.x_id end;
  nb := overlay(g.board placing sym from p_cell + 1 for 1);
  for i in 0..7 loop
    if substr(nb, lines[i*3+1], 1) = sym and substr(nb, lines[i*3+2], 1) = sym and substr(nb, lines[i*3+3], 1) = sym then
      won := true;
    end if;
  end loop;
  if won then
    update public.ttt_games set board = nb, status = 'won', winner = auth.uid(), updated_at = now() where id = g.id;
    insert into public.game_results (user_id, game, outcome, opponent_id) values
      (auth.uid(), 'ttt', 'win', other), (other, 'ttt', 'loss', auth.uid());
  elsif position('-' in nb) = 0 then
    update public.ttt_games set board = nb, status = 'draw', updated_at = now() where id = g.id;
    insert into public.game_results (user_id, game, outcome, opponent_id) values
      (auth.uid(), 'ttt', 'draw', other), (other, 'ttt', 'draw', auth.uid());
  else
    update public.ttt_games set board = nb, turn = other, updated_at = now() where id = g.id;
  end if;
end $$;

-- Результат одиночной игры: memory (ходы 8..200), word (win/loss, ошибок 0..6), reaction (мс 80..5000)
create or replace function public.game_submit(p_game text, p_outcome text, p_score int) returns void
language plpgsql security definer set search_path = public as $$
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if p_game not in ('memory', 'word', 'reaction') then raise exception 'Неверная игра'; end if;
  if p_score is null then raise exception 'Нет результата'; end if;
  if p_game = 'reaction' and not (p_outcome = 'done' and p_score between 80 and 5000) then raise exception 'Неверный результат'; end if;
  if p_game = 'memory' and not (p_outcome = 'done' and p_score between 8 and 200) then raise exception 'Неверный результат'; end if;
  if p_game = 'word' and not (p_outcome in ('win', 'loss') and p_score between 0 and 6) then raise exception 'Неверный результат'; end if;
  if exists (select 1 from public.game_results where user_id = auth.uid() and game = p_game and created_at > now() - interval '2 seconds') then
    raise exception 'Слишком часто';
  end if;
  insert into public.game_results (user_id, game, outcome, score) values (auth.uid(), p_game, p_outcome, p_score);
end $$;

-- Таблица лучших: reaction и memory — лучший результат (меньше лучше), ttt и word — число побед
create or replace function public.game_leaderboard(p_game text) returns table (nick text, val int)
language plpgsql security definer stable set search_path = public as $$
begin
  if auth.uid() is null then raise exception 'Нужно войти'; end if;
  if p_game in ('reaction', 'memory') then
    return query
      select p.nick::text, min(r.score)::int from public.game_results r
      join public.profiles p on p.id = r.user_id
      where r.game = p_game and r.score is not null
      group by p.nick order by 2 asc limit 10;
  elsif p_game in ('ttt', 'word') then
    return query
      select p.nick::text, count(*)::int from public.game_results r
      join public.profiles p on p.id = r.user_id
      where r.game = p_game and r.outcome = 'win'
      group by p.nick order by 2 desc limit 10;
  else
    raise exception 'Неверная игра';
  end if;
end $$;

revoke all on function public.ttt_start(uuid), public.ttt_move(bigint, int),
  public.game_submit(text, text, int), public.game_leaderboard(text) from public;
grant execute on function public.ttt_start(uuid), public.ttt_move(bigint, int),
  public.game_submit(text, text, int), public.game_leaderboard(text) to authenticated;
grant select on public.ttt_games to authenticated;
grant select on public.game_results to authenticated;
