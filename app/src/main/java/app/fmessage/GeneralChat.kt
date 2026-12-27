@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.fmessage

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Общий чат: группа со slug general (SQL v18). Последнее сообщение нужно для превью в списке. */
private class GeneralInfo(val id: Long, val last: Pair<String, String>?)

/** Результаты глобального поиска (SQL v19) */
private class Found(val people: List<JSONObject>, val chats: List<JSONObject>, val messages: List<JSONObject>)

private suspend fun loadGeneral(): GeneralInfo? = runCatching {
    val id = Api.rows("group_chats?slug=eq.general&select=id").getJSONObject(0).getLong("id")
    val a = Api.rows("group_messages?chat_id=eq.$id&order=id.desc&limit=1&select=body,sender:profiles!sender_id(nick)")
    val last = if (a.length() > 0) a.getJSONObject(0).let { (it.optJSONObject("sender")?.optString("nick") ?: "?") to it.getString("body") } else null
    GeneralInfo(id, last)
}.getOrNull()

private suspend fun rpcList(fn: String, q: String): List<JSONObject> {
    val r = Api.rest("POST", "rpc/$fn", JSONObject().put("p_q", q))
    val e = Api.problem(r)
    if (e != null) error(e)
    val a = JSONArray(r.second)
    return List(a.length()) { a.getJSONObject(it) }
}

/**
 * Вкладка «Чаты»: поиск, истории, общий чат, мои группы и каналы и личные чаты одним списком.
 * Всё создаётся одной кнопкой «+».
 */
@Composable
fun ChatsHome(onOpen: (String) -> Unit, onGroup: (Long) -> Unit, onUser: (String) -> Unit) {
    val ctx = LocalContext.current
    val sc = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<ChatPreview>>(emptyList()) }
    var groups by remember { mutableStateOf<List<GChat>>(emptyList()) }
    var general by remember { mutableStateOf<GeneralInfo?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var dlg by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<Found?>(null) }
    var searchError by remember { mutableStateOf<String?>(null) }
    val dock = LocalDockSpace.current
    LaunchedEffect(Unit) { Presence.start() }
    LaunchedEffect(Unit) {
        while (true) {
            runCatching { list = Api.chats(); loaded = true; error = null }.onFailure { error = it.message ?: "Ошибка" }
            loadGeneral()?.let { general = it }
            runCatching { Presence.refresh(list.take(50).map { it.peer }) }
            delay(3000)
        }
    }
    LaunchedEffect(tick) {
        while (true) {
            groups = loadMyChats().filter { it.slug != "general" }
            delay(15000)
        }
    }
    LaunchedEffect(query) {
        found = null
        searchError = null
        val q = query.trim()
        if (q.length < 2) return@LaunchedEffect
        delay(350)
        try {
            found = Found(rpcList("search_people", q), rpcList("search_chats", q), rpcList("search_messages", q))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            searchError = e.message ?: "Ошибка поиска"
        }
    }
    BackHandler(enabled = query.isNotEmpty()) { query = "" }
    Scaffold(
        topBar = { TopAppBar(title = { Text("fMessage", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }) },
        floatingActionButton = {
            Box(Modifier.padding(bottom = dock)) {
                FloatingActionButton(onClick = { menu = true }) { Icon(Icons.Outlined.Add, "Создать") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Новый чат") }, leadingIcon = { Icon(Icons.Outlined.Chat, null) }, onClick = { menu = false; dlg = "chat" })
                    DropdownMenuItem(text = { Text("Новая группа") }, leadingIcon = { Icon(Icons.Outlined.Groups, null) }, onClick = { menu = false; dlg = "group" })
                    DropdownMenuItem(text = { Text("Новый канал") }, leadingIcon = { Icon(Icons.Outlined.Campaign, null) }, onClick = { menu = false; dlg = "channel" })
                    DropdownMenuItem(text = { Text("Вступить по адресу") }, leadingIcon = { Icon(Icons.Outlined.Link, null) }, onClick = { menu = false; dlg = "join" })
                }
            }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            OutlinedTextField(
                query, { query = it.take(50) }, Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                placeholder = { Text("Поиск людей, групп, каналов, сообщений", maxLines = 1) },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, "Очистить") }
                },
                singleLine = true, shape = RoundedCornerShape(28.dp)
            )
            val q = query.trim()
            if (q.isNotEmpty()) {
                val local = list.filter { (Api.nicks[it.peer] ?: "").contains(q.removePrefix("@"), true) }
                val mine = groups.filter { it.title.contains(q, true) || it.slug.contains(q.removePrefix("@"), true) }
                val f = found
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = dock + 88.dp)
                ) {
                    if (local.isNotEmpty() || mine.isNotEmpty()) item {
                        Section("Мои чаты") {
                            local.forEach { c -> FoundRow(Icons.Outlined.Person, Api.nicks[c.peer] ?: "…", c.last.body) { onOpen(c.peer) } }
                            mine.forEach { g ->
                                FoundRow(if (g.channel) Icons.Outlined.Campaign else Icons.Outlined.Groups, g.title, "@" + g.slug) { onGroup(g.id) }
                            }
                        }
                    }
                    if (f != null && f.people.isNotEmpty()) item {
                        Section("Люди") {
                            f.people.forEach { p ->
                                val name = if (p.isNull("username")) "" else "@" + p.getString("username")
                                FoundRow(Icons.Outlined.Person, p.getString("nick"), name) { onUser(p.getString("id")) }
                            }
                        }
                    }
                    if (f != null && f.chats.isNotEmpty()) item {
                        Section("Группы и каналы") {
                            f.chats.forEach { c ->
                                val channel = c.getString("kind") == "channel"
                                val id = c.getLong("id")
                                val member = groups.any { it.id == id }
                                FoundRow(
                                    if (channel) Icons.Outlined.Campaign else Icons.Outlined.Groups, c.getString("title"),
                                    "@" + c.getString("slug") + " · участников: " + c.getLong("members") + if (member) "" else " · нажмите, чтобы вступить"
                                ) {
                                    if (member) onGroup(id) else sc.launch {
                                        val e = Api.problem(Api.rest("POST", "rpc/join_by_slug", JSONObject().put("p_slug", c.getString("slug"))))
                                        if (e != null) toast(ctx, e) else { tick++; onGroup(id) }
                                    }
                                }
                            }
                        }
                    }
                    if (f != null && f.messages.isNotEmpty()) item {
                        Section("Сообщения") {
                            f.messages.forEach { m ->
                                FoundRow(Icons.Outlined.Chat, m.getString("nick"), m.getString("body")) { onOpen(m.getString("peer")) }
                            }
                        }
                    }
                    item {
                        val note = searchError ?: if (q.length < 2) "Введите хотя бы 2 символа"
                        else if (f == null) "Ищем…"
                        else if (local.isEmpty() && mine.isEmpty() && f.people.isEmpty() && f.chats.isEmpty() && f.messages.isEmpty()) "Ничего не найдено"
                        else null
                        if (note != null) Text(
                            note, Modifier.fillMaxWidth().padding(24.dp), textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                StoriesStrip()
                if (!loaded) {
                    val e = error
                    if (e == null) Loading(Modifier.weight(1f).fillMaxWidth())
                    else LoadError("Не удалось загрузить чаты", e, Modifier.weight(1f).fillMaxWidth())
                } else {
                    val g = general
                    val offset = if (g != null) 1 else 0
                    val total = offset + groups.size + list.size
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = dock + 88.dp),
                        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                    ) {
                        if (g != null) item(key = "general") { GeneralRow(g, total) { onGroup(g.id) } }
                        itemsIndexed(groups, key = { _, c -> "g" + c.id }) { i, c -> GroupRow(c, offset + i, total) { onGroup(c.id) } }
                        itemsIndexed(list, key = { _, c -> c.peer }) { i, c -> ChatRow(c, offset + groups.size + i, total, onOpen) }
                        if (list.isEmpty()) item(key = "empty") {
                            Text(
                                "Личных чатов пока нет. Нажмите «+», чтобы начать.", Modifier.fillMaxWidth().padding(32.dp),
                                textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
    val d = dlg
    if (d == "chat") NewChatDialog(onDismiss = { dlg = null }, onOpen = { dlg = null; onOpen(it) })
    if (d == "group" || d == "channel") FormDialog(
        title = if (d == "group") "Новая группа" else "Новый канал",
        labels = listOf("Название", "Адрес (a-z, 0-9, _)"),
        onDismiss = { dlg = null }, onDone = { dlg = null; tick++ }
    ) { v ->
        Api.rest("POST", "rpc/create_chat", JSONObject().put("p_kind", d).put("p_title", v[0].trim()).put("p_slug", v[1].trim().lowercase()))
    }
    if (d == "join") FormDialog(
        title = "Вступить по адресу", labels = listOf("Адрес группы или канала"),
        onDismiss = { dlg = null }, onDone = { dlg = null; tick++ }
    ) { v ->
        Api.rest("POST", "rpc/join_by_slug", JSONObject().put("p_slug", v[0].trim().removePrefix("@").lowercase()))
    }
}

@Composable
private fun FoundRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingContent = { IconBadge(icon) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick)
    )
}

@Composable
private fun GroupRow(c: GChat, index: Int, total: Int, onClick: () -> Unit) {
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = total),
        leadingContent = {
            Box(Modifier.size(52.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape), Alignment.Center) {
                Icon(
                    if (c.channel) Icons.Outlined.Campaign else Icons.Outlined.Groups, null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        },
        supportingContent = { Text((if (c.channel) "Канал" else "Группа") + " · @" + c.slug, maxLines = 1) },
        content = { Text(c.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    )
}

@Composable
private fun GeneralRow(g: GeneralInfo, total: Int, onClick: () -> Unit) {
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = 0, count = total),
        leadingContent = {
            Box(Modifier.size(52.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), Alignment.Center) {
                Icon(Icons.Outlined.Groups, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        },
        supportingContent = {
            val l = g.last
            Text(if (l == null) "Пока нет сообщений" else "@${l.first}: ${l.second}", maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        trailingContent = { Icon(Icons.Outlined.PushPin, "Закреплён", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        content = { Text("Общий чат", fontWeight = FontWeight.SemiBold, maxLines = 1) }
    )
}
