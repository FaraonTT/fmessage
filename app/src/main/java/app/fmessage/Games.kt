@file:OptIn(ExperimentalMaterial3Api::class)

package app.fmessage

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Spellcheck
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Раздел fGames (SQL v11): крестики-нолики с другом (ходы проверяет сервер), Memory, Угадай слово, Reaction,
 * личная статистика, история и таблица лучших.
 */
private data class TttGame(
    val id: Long, val x: String, val o: String, val board: String, val turn: String, val status: String, val winner: String?
)

private fun tttOf(o: JSONObject) = TttGame(
    o.getLong("id"), o.getString("x_id"), o.getString("o_id"), o.getString("board"), o.getString("turn"), o.getString("status"),
    if (o.isNull("winner")) null else o.getString("winner")
)

private const val TTT_COLS = "id,x_id,o_id,board,turn,status,winner"

private suspend fun loadTttGames(): List<TttGame>? = runCatching {
    val a = Api.rows("ttt_games?select=$TTT_COLS&order=updated_at.desc&limit=30")
    List(a.length()) { tttOf(a.getJSONObject(it)) }
}.getOrNull()

private suspend fun loadTttGame(id: Long): TttGame? = runCatching {
    tttOf(Api.rows("ttt_games?id=eq.$id&select=$TTT_COLS").getJSONObject(0))
}.getOrNull()

private fun tttStatus(g: TttGame) = when (g.status) {
    "active" -> if (g.turn == Api.uid) "Ваш ход" else "Ход соперника"
    "draw" -> "Ничья"
    else -> if (g.winner == Api.uid) "Вы победили" else "Вы проиграли"
}

private fun gameName(g: String) = when (g) {
    "ttt" -> "Крестики-нолики"
    "memory" -> "Memory"
    "word" -> "Угадай слово"
    else -> "Reaction"
}

/** Результат одиночной игры уходит на сервер по мере возможности (ошибка сети игру не прерывает) */
private suspend fun submitSolo(game: String, outcome: String, score: Int) {
    Api.rest("POST", "rpc/game_submit", JSONObject().put("p_game", game).put("p_outcome", outcome).put("p_score", score))
}

@Composable
fun GamesTab() {
    var screen by remember { mutableStateOf("menu") }
    var tttId by remember { mutableStateOf(0L) }
    BackHandler(enabled = screen != "menu") { screen = if (screen == "ttt_game") "ttt" else "menu" }
    when (screen) {
        "menu" -> GamesMenu { screen = it }
        "ttt" -> TttList(onBack = { screen = "menu" }, onOpen = { tttId = it; screen = "ttt_game" })
        "ttt_game" -> TttBoard(tttId, onBack = { screen = "ttt" })
        "memory" -> MemoryGame { screen = "menu" }
        "word" -> WordGame { screen = "menu" }
        "reaction" -> ReactionGame { screen = "menu" }
        else -> GameStats { screen = "menu" }
    }
}

@Composable
private fun GamesMenu(onOpen: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HeroCard(Icons.Outlined.SportsEsports, "fGames", "Мини-игры")
        Section("Играть") {
            NavRow(Icons.Outlined.GridOn, "Крестики-нолики", "С другом, ходы проверяет сервер") { onOpen("ttt") }
            NavRow(Icons.Outlined.Extension, "Memory", "Найдите все пары за меньшее число ходов") { onOpen("memory") }
            NavRow(Icons.Outlined.Spellcheck, "Угадай слово", "Шесть ошибок, потом игра окончена") { onOpen("word") }
            NavRow(Icons.Outlined.Bolt, "Reaction", "Нажмите, как только экран станет зёлёным") { onOpen("reaction") }
        }
        Section("Результаты") {
            NavRow(Icons.Outlined.EmojiEvents, "Статистика и таблицы", "Ваши результаты, история, лучшие игроки") { onOpen("stats") }
        }
    }
}

@Composable
private fun GameScreen(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Scaffold(containerColor = Color.Transparent, topBar = {
        TopAppBar(
            title = { Text(title) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } }
        )
    }) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
            content = content
        )
    }
}

// ---------- Крестики-нолики ----------

@Composable
private fun TttList(onBack: () -> Unit, onOpen: (Long) -> Unit) {
    var list by remember { mutableStateOf<List<TttGame>?>(null) }
    var dlg by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick) {
        while (true) {
            val l = loadTttGames()
            if (l != null) {
                l.flatMap { listOf(it.x, it.o) }.distinct().filter { it !in Api.nicks }.forEach { Api.loadPeer(it) }
                list = l
            } else if (list == null) list = emptyList()
            delay(4000)
        }
    }
    GameScreen("Крестики-нолики", onBack) {
        Button(onClick = { dlg = true }, modifier = Modifier.fillMaxWidth()) { Text("Новая игра с другом") }
        val l = list
        if (l == null) CircularProgressIndicator()
        else if (l.isEmpty()) Text("Игр пока нет. Начните новую, указав ник друга.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        else Section("Мои игры") {
            l.forEach { g ->
                val opp = if (g.x == Api.uid) g.o else g.x
                ListItem(
                    headlineContent = { Text("@" + (Api.nicks[opp] ?: "…")) },
                    supportingContent = { Text(tttStatus(g)) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable { onOpen(g.id) }
                )
            }
        }
    }
    if (dlg) FormDialog(
        title = "Новая игра", labels = listOf("Ник друга"),
        onDismiss = { dlg = false }, onDone = { dlg = false; tick++ }
    ) { v ->
        val id = Api.findUser(v[0]) ?: return@FormDialog bad("Игрок не найден")
        Api.rest("POST", "rpc/ttt_start", JSONObject().put("p_opponent", id))
    }
}

@Composable
private fun TttBoard(id: Long, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val sc = rememberCoroutineScope()
    var g by remember { mutableStateOf<TttGame?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(id) {
        while (true) {
            val r = loadTttGame(id)
            if (r == null) {
                if (g == null) failed = true
            } else {
                listOf(r.x, r.o).filter { it !in Api.nicks }.forEach { Api.loadPeer(it) }
                g = r; failed = false
            }
            delay(2000)
        }
    }
    GameScreen("Крестики-нолики", onBack) {
        val cur = g
        if (cur == null) {
            if (failed) Text("Игра не найдена") else CircularProgressIndicator()
        } else {
            val opp = if (cur.x == Api.uid) cur.o else cur.x
            val mySym = if (cur.x == Api.uid) "X" else "O"
            Text("Соперник: @" + (Api.nicks[opp] ?: "…") + " · вы играете за $mySym", style = MaterialTheme.typography.bodyLarge)
            Text(tttStatus(cur), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.widthIn(max = 360.dp)) {
                for (r in 0..2) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (c in 0..2) {
                        val cell = r * 3 + c
                        val ch = cur.board[cell]
                        val canTap = cur.status == "active" && cur.turn == Api.uid && ch == '-'
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable(enabled = canTap) {
                                    sc.launch {
                                        val e = Api.problem(Api.rest("POST", "rpc/ttt_move", JSONObject().put("p_game", id).put("p_cell", cell)))
                                        if (e != null) toast(ctx, e)
                                        loadTttGame(id)?.let { n -> g = n }
                                    }
                                },
                            Alignment.Center
                        ) {
                            if (ch != '-') Text(
                                ch.toString(), fontSize = 44.sp, fontWeight = FontWeight.Bold,
                                color = if (ch == 'X') MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------- Memory ----------

@Composable
private fun MemoryGame(onBack: () -> Unit) {
    val symbols = listOf("🍎", "🚀", "🐱", "🎈", "🌙", "⚽", "🎧", "🍕")
    var seed by remember { mutableIntStateOf(0) }
    val cards = remember(seed) { (symbols + symbols).shuffled() }
    var open by remember(seed) { mutableStateOf(listOf<Int>()) }
    var matched by remember(seed) { mutableStateOf(setOf<Int>()) }
    var moves by remember(seed) { mutableIntStateOf(0) }
    var locked by remember(seed) { mutableStateOf(false) }
    var sent by remember(seed) { mutableStateOf(false) }
    val sc = rememberCoroutineScope()
    val done = matched.size == cards.size
    fun tap(i: Int) {
        if (locked || done || i in matched || i in open) return
        val now = open + i
        open = now
        if (now.size == 2) {
            moves++
            if (cards[now[0]] == cards[now[1]]) {
                matched = matched + now
                open = emptyList()
            } else {
                locked = true
                sc.launch { delay(800); open = emptyList(); locked = false }
            }
        }
    }
    LaunchedEffect(done) {
        if (done && !sent) { sent = true; submitSolo("memory", "done", moves.coerceIn(8, 200)) }
    }
    val c = MaterialTheme.colorScheme
    GameScreen("Memory", onBack) {
        Text(if (done) "Готово! Ходов: $moves" else "Ходов: $moves", style = MaterialTheme.typography.titleLarge)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.widthIn(max = 360.dp)) {
            for (r in 0..3) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (col in 0..3) {
                    val i = r * 4 + col
                    val up = i in open || i in matched
                    Box(
                        Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(14.dp))
                            .background(if (i in matched) c.tertiaryContainer else if (up) c.secondaryContainer else c.primaryContainer)
                            .clickable { tap(i) },
                        Alignment.Center
                    ) { Text(if (up) cards[i] else "?", fontSize = 28.sp) }
                }
            }
        }
        Button(onClick = { seed++ }) { Text("Заново") }
    }
}

// ---------- Угадай слово ----------

private val wordList = listOf(
    "корабль", "планета", "телефон", "радуга", "библиотека", "компьютер", "гитара", "шоколад",
    "океан", "водопад", "маяк", "самокат", "паровоз", "лимонад", "тропинка", "фонарь",
    "календарь", "магнит", "конфета", "облако", "подушка", "ракета", "мороженое", "костюм",
    "чемодан", "якорь", "барабан", "букварь", "вулкан", "пингвин", "крокодил", "снеговик",
    "мандарин", "сковорода", "портфель", "лабиринт", "телескоп", "компас", "парашют", "метеорит"
)

private const val LETTERS = "абвгдежзийклмнопрстуфхцчшщъыьэюя"

@Composable
private fun WordGame(onBack: () -> Unit) {
    var seed by remember { mutableIntStateOf(0) }
    val word = remember(seed) { wordList.random() }
    var guessed by remember(seed) { mutableStateOf(setOf<Char>()) }
    var sent by remember(seed) { mutableStateOf(false) }
    val wrong = guessed.count { it !in word }
    val won = word.all { it in guessed }
    val lost = wrong >= 6
    LaunchedEffect(won, lost) {
        if ((won || lost) && !sent) { sent = true; submitSolo("word", if (won) "win" else "loss", wrong.coerceIn(0, 6)) }
    }
    GameScreen("Угадай слово", onBack) {
        Text(
            word.map { if (it in guessed || lost) it else '_' }.joinToString(" ").uppercase(),
            style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
        )
        Text("Ошибок: $wrong из 6")
        if (won) Text("Победа!", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        if (lost) Text("Не угадали", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.error)
        LETTERS.chunked(8).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { ch ->
                    FilledTonalButton(
                        onClick = { guessed = guessed + ch }, enabled = ch !in guessed && !won && !lost,
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(0.dp)
                    ) { Text(ch.uppercase()) }
                }
            }
        }
        if (won || lost) Button(onClick = { seed++ }) { Text("Новое слово") }
    }
}

// ---------- Reaction ----------

@Composable
private fun ReactionGame(onBack: () -> Unit) {
    var phase by remember { mutableStateOf("idle") }
    var ms by remember { mutableIntStateOf(0) }
    var best by remember { mutableIntStateOf(0) }
    var startedAt by remember { mutableLongStateOf(0L) }
    var job by remember { mutableStateOf<Job?>(null) }
    val sc = rememberCoroutineScope()
    DisposableEffect(Unit) { onDispose { job?.cancel() } }
    val c = MaterialTheme.colorScheme
    val bg = when (phase) {
        "wait" -> Color(0xFFB3261E)
        "go" -> Color(0xFF2E7D32)
        else -> c.primaryContainer
    }
    val fg = if (phase == "wait" || phase == "go") Color.White else c.onPrimaryContainer
    GameScreen("Reaction", onBack) {
        Box(
            Modifier.fillMaxWidth().height(380.dp).clip(RoundedCornerShape(28.dp)).background(bg).clickable {
                when (phase) {
                    "wait" -> { job?.cancel(); phase = "early" }
                    "go" -> {
                        ms = (SystemClock.elapsedRealtime() - startedAt).toInt()
                        phase = "done"
                        if (best == 0 || ms < best) best = ms
                        val score = ms.coerceIn(80, 5000)
                        sc.launch { submitSolo("reaction", "done", score) }
                    }
                    else -> {
                        phase = "wait"
                        job = sc.launch {
                            delay((1500..4000).random().toLong())
                            startedAt = SystemClock.elapsedRealtime()
                            phase = "go"
                        }
                    }
                }
            },
            Alignment.Center
        ) {
            Text(
                when (phase) {
                    "idle" -> "Нажмите, чтобы начать"
                    "wait" -> "Ждите зелёного…"
                    "go" -> "Жмите!"
                    "early" -> "Слишком рано! Нажмите, чтобы повторить"
                    else -> "$ms мс\nНажмите, чтобы повторить"
                },
                color = fg, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
                modifier = Modifier.padding(24.dp)
            )
        }
        if (best > 0) Text("Лучший результат за сессию: $best мс")
    }
}

// ---------- Статистика, история, таблица лучших ----------

private fun outcomeText(o: String) = when (o) {
    "win" -> "победа"
    "loss" -> "поражение"
    "draw" -> "ничья"
    else -> "результат"
}

private fun unit(g: String) = when (g) {
    "reaction" -> "мс"
    "memory" -> "ходов"
    else -> "побед"
}

@Composable
private fun GameStats(onBack: () -> Unit) {
    var rows by remember { mutableStateOf<List<JSONObject>?>(null) }
    var game by remember { mutableStateOf("reaction") }
    var board by remember { mutableStateOf<List<Pair<String, Int>>?>(null) }
    LaunchedEffect(Unit) {
        rows = runCatching {
            val a = Api.rows("game_results?user_id=eq.${Api.uid}&select=game,outcome,score,created_at&order=id.desc&limit=300")
            List(a.length()) { a.getJSONObject(it) }
        }.getOrDefault(emptyList())
    }
    LaunchedEffect(game) {
        board = null
        board = runCatching {
            val a = JSONArray(Api.rest("POST", "rpc/game_leaderboard", JSONObject().put("p_game", game)).second)
            List(a.length()) { a.getJSONObject(it).getString("nick") to a.getJSONObject(it).getInt("val") }
        }.getOrDefault(emptyList())
    }
    GameScreen("Статистика", onBack) {
        val r = rows
        if (r == null) CircularProgressIndicator() else {
            Section("Моя статистика") {
                listOf("ttt", "memory", "word", "reaction").forEach { g ->
                    val mine = r.filter { it.getString("game") == g }
                    val wins = mine.count { it.getString("outcome") == "win" }
                    val scores = mine.filter { !it.isNull("score") }.map { it.getInt("score") }
                    val extra = when (g) {
                        "reaction" -> "лучшее: " + (scores.minOrNull()?.let { "$it мс" } ?: "—")
                        "memory" -> "лучшее: " + (scores.minOrNull()?.let { "$it ходов" } ?: "—")
                        else -> "побед: $wins"
                    }
                    ListItem(
                        headlineContent = { Text(gameName(g)) },
                        supportingContent = { Text("Игр: ${mine.size} · $extra") },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScrollRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("reaction", "memory", "ttt", "word").forEach { g ->
                FilterChip(selected = game == g, onClick = { game = g }, label = { Text(gameName(g)) })
            }
        }
        Section("Лучшие игроки: " + gameName(game)) {
            val b = board
            if (b == null) Text("Загружаю…", Modifier.padding(16.dp))
            else if (b.isEmpty()) Text("Пока нет результатов", Modifier.padding(16.dp))
            else b.forEachIndexed { i, (nick, v) ->
                ListItem(
                    headlineContent = { Text("${i + 1}. @$nick") },
                    trailingContent = { Text("$v ${unit(game)}") },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }
        }
        val hist = rows.orEmpty().take(15)
        if (hist.isNotEmpty()) Section("Последние игры") {
            hist.forEach { h ->
                val s = if (h.isNull("score")) "" else " · " + h.getInt("score")
                ListItem(
                    headlineContent = { Text(gameName(h.getString("game"))) },
                    supportingContent = { Text(outcomeText(h.getString("outcome")) + s + " · " + h.getString("created_at").take(10)) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }
        }
    }
}

/** Горизонтальная прокрутка ряда фильтров */
@Composable
private fun Modifier.horizontalScrollRow(): Modifier = this.then(Modifier.horizontalScroll(rememberScrollState()))
