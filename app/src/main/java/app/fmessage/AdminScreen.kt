@file:OptIn(ExperimentalMaterial3Api::class)

package app.fmessage

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONObject

fun bad(msg: String): Pair<Int, String> = 400 to JSONObject().put("message", msg).toString()
fun nz(s: String): Any = if (s.isBlank()) JSONObject.NULL else s.trim()

/** Форма для админ-действий: поля -> запрос к Supabase, ошибки сервера показываются в диалоге */
@Composable
fun FormDialog(
    title: String, labels: List<String>, initial: List<String> = emptyList(),
    onDismiss: () -> Unit, onDone: () -> Unit, run: suspend (List<String>) -> Pair<Int, String>
) {
    val ctx = LocalContext.current
    val sc = rememberCoroutineScope()
    val vals = remember { mutableStateListOf<String>().apply { labels.indices.forEach { add(initial.getOrElse(it) { "" }) } } }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                labels.forEachIndexed { i, l -> OutlinedTextField(vals[i], { vals[i] = it }, label = { Text(l) }, maxLines = 4) }
                if (err.isNotEmpty()) Text(err, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && vals.first().isNotBlank(), onClick = {
                busy = true; err = ""
                sc.launch {
                    val e = Api.problem(run(vals.toList()))
                    busy = false
                    if (e == null) { toast(ctx, "Готово"); onDone() } else err = e
                }
            }) { Text("Выполнить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

fun adminTitle(s: String) = when (s) {
    "users" -> "Пользователи"
    "tickets" -> "Обращения"
    "faq" -> "Вопросы (FAQ)"
    "gifts" -> "Подарки"
    else -> "Коллекционные"
}

@Composable
fun AdminScreen() {
    var sub by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = sub != null) { sub = null }
    AnimatedContent(
        targetState = sub,
        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
        label = "admin"
    ) { s ->
        if (s == null) AdminHome { sub = it } else {
            Scaffold(topBar = {
                TopAppBar(
                    title = { Text(adminTitle(s)) },
                    navigationIcon = { IconButton(onClick = { sub = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } }
                )
            }) { pad ->
                Column(
                    Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (s) {
                        "users" -> AdminUsers()
                        "tickets" -> AdminTickets()
                        "faq" -> AdminFaq()
                        "gifts" -> AdminGifts()
                        else -> AdminCollectibles()
                    }
                }
            }
        }
    }
}

@Composable
fun AdminHome(onOpen: (String) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Text("Админ-панель", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 24.dp, start = 12.dp))
        Text(
            "Только для void_fworld", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp)
        )
        Section("Управление") {
            NavRow(Icons.Outlined.People, "Пользователи", "fStars, Premium, имена и номера") { onOpen("users") }
            NavRow(Icons.Outlined.SupportAgent, "Обращения", "Сообщения в поддержку") { onOpen("tickets") }
            NavRow(Icons.Outlined.QuestionAnswer, "Вопросы (FAQ)", null) { onOpen("faq") }
            NavRow(Icons.Outlined.CardGiftcard, "Подарки", "Каталог и цены") { onOpen("gifts") }
            NavRow(Icons.Outlined.Tag, "Коллекционные", "Имена и номера +0") { onOpen("collect") }
        }
    }
}

@Composable
fun AdminUsers() {
    val sc = rememberCoroutineScope()
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    var u by remember { mutableStateOf<JSONObject?>(null) }
    var recent by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var dlg by remember { mutableStateOf<String?>(null) }
    suspend fun open(nick: String) {
        runCatching {
            val a = Api.rows("profiles?nick=eq.${nick.lowercase()}&select=id,nick,username,stars,premium_until")
            u = if (a.length() > 0) a.getJSONObject(0) else null
            if (a.length() == 0) toast(ctx, "Не найден")
        }
    }
    suspend fun loadRecent() {
        runCatching {
            val a = Api.rows("profiles?select=nick,stars,premium_until&order=created_at.desc&limit=15")
            recent = List(a.length()) { a.getJSONObject(it) }
        }
    }
    LaunchedEffect(Unit) { loadRecent() }
    OutlinedTextField(
        q, { q = it.lowercase().trim() }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Ник пользователя") },
        trailingIcon = { IconButton(onClick = { sc.launch { open(q) } }) { Icon(Icons.Outlined.Search, "Найти") } }
    )
    val cur = u
    val nick = cur?.getString("nick") ?: ""
    if (cur != null) {
        Card(
            shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("@$nick", style = MaterialTheme.typography.titleLarge)
                if (!cur.isNull("username")) Text("Имя: " + cur.getString("username"))
                Text("fStars: ${cur.getInt("stars")}")
                Text(if (cur.isNull("premium_until")) "Premium: нет" else "Premium до " + cur.getString("premium_until").take(10))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { dlg = "stars" }, modifier = Modifier.weight(1f)) { Text("fStars") }
                    FilledTonalButton(onClick = { dlg = "prem" }, modifier = Modifier.weight(1f)) { Text("Premium") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { dlg = "name" }, modifier = Modifier.weight(1f)) { Text("Имя") }
                    FilledTonalButton(onClick = { dlg = "num" }, modifier = Modifier.weight(1f)) { Text("Номер +0") }
                }
            }
        }
    }
    if (recent.isNotEmpty()) Section("Новые пользователи") {
        recent.forEach { r ->
            ListItem(
                headlineContent = { Text("@" + r.getString("nick")) },
                supportingContent = { Text("fStars: ${r.getInt("stars")}") },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { q = r.getString("nick"); sc.launch { open(q) } }
            )
        }
    }
    val done = { dlg = null; sc.launch { open(nick); loadRecent() }; Unit }
    when (dlg) {
        "stars" -> FormDialog(
            title = "fStars для @$nick", labels = listOf("Количество (минус — списать)", "Причина"),
            onDismiss = { dlg = null }, onDone = done
        ) { v ->
            val n = v[0].trim().toIntOrNull() ?: return@FormDialog bad("Введите число")
            Api.rest("POST", "rpc/admin_grant_stars", JSONObject().put("p_nick", nick).put("p_amount", n).put("p_reason", nz(v[1])))
        }
        "prem" -> FormDialog(
            title = "Premium для @$nick", labels = listOf("Дней (минус — снять)"),
            onDismiss = { dlg = null }, onDone = done
        ) { v ->
            val n = v[0].trim().toIntOrNull() ?: return@FormDialog bad("Введите число дней")
            Api.rest("POST", "rpc/admin_set_premium", JSONObject().put("p_nick", nick).put("p_days", n))
        }
        "name" -> FormDialog(
            title = "Коллекционное имя для @$nick", labels = listOf("Имя (4–16 символов)"),
            onDismiss = { dlg = null }, onDone = done
        ) { v ->
            Api.rest("POST", "rpc/admin_grant_username", JSONObject().put("p_name", v[0].trim().lowercase()).put("p_nick", nick))
        }
        "num" -> FormDialog(
            title = "Номер для @$nick", labels = listOf("Номер, например +0777"),
            onDismiss = { dlg = null }, onDone = done
        ) { v ->
            Api.rest("POST", "rpc/admin_grant_number", JSONObject().put("p_number", v[0].trim()).put("p_nick", nick))
        }
    }
}

@Composable
fun AdminTickets() {
    val sc = rememberCoroutineScope()
    var status by remember { mutableStateOf("open") }
    var list by remember { mutableStateOf<List<JSONObject>?>(null) }
    suspend fun load() {
        runCatching {
            val a = Api.rows("support_tickets?status=eq.$status&select=id,subject,body,created_at,profiles(nick)&order=id.desc&limit=50")
            list = List(a.length()) { a.getJSONObject(it) }
        }.onFailure { list = emptyList() }
    }
    LaunchedEffect(status) { list = null; load() }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = status == "open", onClick = { status = "open" }, label = { Text("Открытые") })
        FilterChip(selected = status == "closed", onClick = { status = "closed" }, label = { Text("Закрытые") })
    }
    val l = list
    if (l == null) CircularProgressIndicator() else if (l.isEmpty()) Text("Обращений нет")
    l?.forEach { t ->
        Card(
            shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "@" + (t.optJSONObject("profiles")?.optString("nick") ?: "?") + " · " + t.getString("created_at").take(10),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary
                )
                Text(t.getString("subject"), style = MaterialTheme.typography.titleMedium)
                Text(t.getString("body"))
                TextButton(onClick = {
                    val to = if (status == "open") "closed" else "open"
                    sc.launch {
                        Api.rest("PATCH", "support_tickets?id=eq.${t.getLong("id")}", JSONObject().put("status", to), "return=minimal")
                        load()
                    }
                }) { Text(if (status == "open") "Закрыть" else "Открыть снова") }
            }
        }
    }
}

@Composable
fun AdminFaq() {
    val sc = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<JSONObject>?>(null) }
    var edit by remember { mutableStateOf<JSONObject?>(null) }
    var adding by remember { mutableStateOf(false) }
    suspend fun load() {
        runCatching {
            val a = Api.rows("faq?select=*&order=sort")
            list = List(a.length()) { a.getJSONObject(it) }
        }.onFailure { list = emptyList() }
    }
    LaunchedEffect(Unit) { load() }
    Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) { Text("Добавить вопрос") }
    val l = list
    if (l == null) CircularProgressIndicator()
    l?.forEach { q ->
        Card(
            shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(q.getString("question"), style = MaterialTheme.typography.titleSmall)
                Text(q.getString("answer"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row {
                    TextButton(onClick = { edit = q }) { Text("Изменить") }
                    TextButton(onClick = {
                        sc.launch { Api.rest("DELETE", "faq?id=eq.${q.getLong("id")}", null, "return=minimal"); load() }
                    }) { Text("Удалить") }
                }
            }
        }
    }
    if (adding) FormDialog(
        title = "Новый вопрос", labels = listOf("Вопрос", "Ответ"),
        onDismiss = { adding = false }, onDone = { adding = false; sc.launch { load() } }
    ) { v ->
        if (v[1].isBlank()) return@FormDialog bad("Введите ответ")
        Api.rest(
            "POST", "faq",
            JSONObject().put("question", v[0].trim()).put("answer", v[1].trim()).put("sort", (list?.size ?: 0) + 1), "return=minimal"
        )
    }
    edit?.let { q ->
        FormDialog(
            title = "Изменить вопрос", labels = listOf("Вопрос", "Ответ"),
            initial = listOf(q.getString("question"), q.getString("answer")),
            onDismiss = { edit = null }, onDone = { edit = null; sc.launch { load() } }
        ) { v ->
            if (v[1].isBlank()) return@FormDialog bad("Введите ответ")
            Api.rest("PATCH", "faq?id=eq.${q.getLong("id")}", JSONObject().put("question", v[0].trim()).put("answer", v[1].trim()), "return=minimal")
        }
    }
}

@Composable
fun AdminGifts() {
    val sc = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<JSONObject>?>(null) }
    var edit by remember { mutableStateOf<JSONObject?>(null) }
    var adding by remember { mutableStateOf(false) }
    suspend fun load() {
        runCatching {
            val a = Api.rows("gifts?select=*&order=sort")
            list = List(a.length()) { a.getJSONObject(it) }
        }.onFailure { list = emptyList() }
    }
    LaunchedEffect(Unit) { load() }
    Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) { Text("Добавить подарок") }
    Text(
        "У новых подарков пока стандартная иконка: собственная есть только у Void Star.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    val l = list
    if (l == null) CircularProgressIndicator()
    l?.let { items ->
        Section("Каталог") {
            items.forEach { g ->
                ListItem(
                    headlineContent = { Text(g.getString("title")) },
                    supportingContent = { Text("${g.getInt("price")} ★ · " + g.getString("id")) },
                    leadingContent = { GiftIcon(g.getString("id"), 40.dp) },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(checked = g.getBoolean("active"), onCheckedChange = { on ->
                                sc.launch {
                                    Api.rest("PATCH", "gifts?id=eq.${g.getString("id")}", JSONObject().put("active", on), "return=minimal")
                                    load()
                                }
                            })
                            IconButton(onClick = { edit = g }) { Icon(Icons.Outlined.Edit, "Изменить") }
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }
        }
    }
    if (adding) FormDialog(
        title = "Новый подарок", labels = listOf("ID (a-z, 0-9, _)", "Название", "Цена в fStars"),
        onDismiss = { adding = false }, onDone = { adding = false; sc.launch { load() } }
    ) { v ->
        val p = v[2].trim().toIntOrNull() ?: return@FormDialog bad("Цена — число")
        if (!Regex("^[a-z0-9_]{2,30}$").matches(v[0].trim())) return@FormDialog bad("ID: a-z, 0-9, _")
        if (v[1].isBlank()) return@FormDialog bad("Введите название")
        Api.rest(
            "POST", "gifts",
            JSONObject().put("id", v[0].trim()).put("title", v[1].trim()).put("price", p).put("sort", (list?.size ?: 0) + 1), "return=minimal"
        )
    }
    edit?.let { g ->
        FormDialog(
            title = "Изменить подарок", labels = listOf("Название", "Цена в fStars"),
            initial = listOf(g.getString("title"), g.getInt("price").toString()),
            onDismiss = { edit = null }, onDone = { edit = null; sc.launch { load() } }
        ) { v ->
            val p = v[1].trim().toIntOrNull() ?: return@FormDialog bad("Цена — число")
            Api.rest("PATCH", "gifts?id=eq.${g.getString("id")}", JSONObject().put("title", v[0].trim()).put("price", p), "return=minimal")
        }
    }
}

@Composable
fun AdminCollectibles() {
    val sc = rememberCoroutineScope()
    var names by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var nums by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var dlg by remember { mutableStateOf<Pair<String, String?>?>(null) }
    suspend fun load() {
        runCatching {
            val a = Api.rows("collectible_usernames?select=name,profiles(nick)&order=name")
            names = List(a.length()) { a.getJSONObject(it) }
        }
        runCatching {
            val a = Api.rows("collectible_numbers?select=number,profiles(nick)&order=number")
            nums = List(a.length()) { a.getJSONObject(it) }
        }
    }
    LaunchedEffect(Unit) { load() }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { dlg = "addname" to null }, modifier = Modifier.weight(1f)) { Text("+ Имя") }
        Button(onClick = { dlg = "addnum" to null }, modifier = Modifier.weight(1f)) { Text("+ Номер") }
    }
    Section("Имена") {
        if (names.isEmpty()) Text("Пусто", Modifier.padding(16.dp))
        names.forEach { n ->
            val owner = n.optJSONObject("profiles")?.optString("nick")
            ListItem(
                headlineContent = { Text(n.getString("name")) },
                supportingContent = { Text(if (owner != null) "Владелец: @$owner" else "В продаже") },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { dlg = "name" to n.getString("name") }
            )
        }
    }
    Section("Номера +0") {
        if (nums.isEmpty()) Text("Пусто", Modifier.padding(16.dp))
        nums.forEach { n ->
            val owner = n.optJSONObject("profiles")?.optString("nick")
            ListItem(
                headlineContent = { Text(n.getString("number")) },
                supportingContent = { Text(if (owner != null) "Владелец: @$owner" else "В продаже") },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { dlg = "num" to n.getString("number") }
            )
        }
    }
    val d = dlg
    val close = { dlg = null }
    val done = { dlg = null; sc.launch { load() }; Unit }
    if (d != null) {
        val isName = d.first.endsWith("name")
        val adding = d.first.startsWith("add")
        val labels = if (adding) listOf(if (isName) "Имя (4–16)" else "Номер, например +0777", "Ник владельца (пусто — в продаже)")
        else listOf("Ник нового владельца (пусто — снять)")
        FormDialog(
            title = if (adding) (if (isName) "Новое коллекционное имя" else "Новый номер") else d.second ?: "",
            labels = labels, onDismiss = close, onDone = done
        ) { v ->
            val key = if (adding) v[0].trim().let { if (isName) it.lowercase() else it } else d.second ?: ""
            val owner = if (adding) v[1] else v[0]
            val body = JSONObject().put(if (isName) "p_name" else "p_number", key).put("p_nick", nz(owner.lowercase()))
            Api.rest("POST", if (isName) "rpc/admin_grant_username" else "rpc/admin_grant_number", body)
        }
    }
}
