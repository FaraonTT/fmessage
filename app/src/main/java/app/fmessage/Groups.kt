@file:OptIn(ExperimentalMaterial3Api::class)

package app.fmessage

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Группа (пишут все) или канал (пишет только владелец). Таблицы group_chats / group_members / group_messages (SQL v10). */
data class GChat(val id: Long, val kind: String, val title: String, val slug: String, val owner: String) {
    val channel: Boolean get() = kind == "channel"
}

data class GMsg(val id: Long, val sender: String, val nick: String, val body: String, val at: String)

private fun gchat(o: JSONObject) = GChat(o.getLong("id"), o.getString("kind"), o.getString("title"), o.getString("slug"), o.getString("owner_id"))

/** Группы и каналы, в которых состоит текущий пользователь */
suspend fun loadMyChats(): List<GChat> = runCatching {
    val a = Api.rows("group_members?user_id=eq.${Api.uid}&select=joined_at,group_chats(id,kind,title,slug,owner_id)&order=joined_at")
    (0 until a.length()).mapNotNull { a.getJSONObject(it).optJSONObject("group_chats")?.let { o -> gchat(o) } }
}.getOrDefault(emptyList())

private suspend fun loadGroupMessages(id: Long): List<GMsg>? = runCatching {
    val a = Api.rows("group_messages?chat_id=eq.$id&order=id.desc&limit=100&select=id,sender_id,body,created_at,sender:profiles!sender_id(nick)")
    List(a.length()) {
        val o = a.getJSONObject(it)
        GMsg(o.getLong("id"), o.getString("sender_id"), o.optJSONObject("sender")?.optString("nick") ?: "?", o.getString("body"), o.getString("created_at"))
    }.reversed()
}.getOrNull()

/**
 * Полоса вверху вкладки «Чаты»: плеер, создание группы/канала, вступление по адресу и мои группы и каналы.
 * Чип «Плеер» (если передан onPlayer) стоит сразу перед «+ Группа» и «+ Канал»; пока играет музыка, в нём название трека.
 */
@Composable
fun GroupsStrip(onOpen: (Long) -> Unit, onPlayer: (() -> Unit)? = null) {
    var list by remember { mutableStateOf<List<GChat>>(emptyList()) }
    var dlg by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick) { list = loadMyChats() }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        if (onPlayer != null) AssistChip(
            onClick = onPlayer,
            label = { Text(if (Music.active) Music.title.take(16) else "Плеер", maxLines = 1) },
            leadingIcon = { Icon(Icons.Outlined.MusicNote, null, Modifier.size(18.dp)) },
            colors = if (Music.active) AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            else AssistChipDefaults.assistChipColors()
        )
        AssistChip(onClick = { dlg = "group" }, label = { Text("Группа") }, leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)) })
        AssistChip(onClick = { dlg = "channel" }, label = { Text("Канал") }, leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)) })
        AssistChip(onClick = { dlg = "join" }, label = { Text("Вступить") })
        list.forEach { c ->
            FilterChip(
                selected = false, onClick = { onOpen(c.id) }, label = { Text(c.title, maxLines = 1) },
                leadingIcon = { Icon(if (c.channel) Icons.Outlined.Campaign else Icons.Outlined.Groups, null, Modifier.size(18.dp)) }
            )
        }
    }
    val d = dlg.orEmpty()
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

/** Переписка в группе или канале (опрос раз в 3 секунды) */
@Composable
fun GroupChat(id: Long, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val sc = rememberCoroutineScope()
    var chat by remember { mutableStateOf<GChat?>(null) }
    var failed by remember { mutableStateOf(false) }
    var msgs by remember { mutableStateOf<List<GMsg>>(emptyList()) }
    var text by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }
    val state = rememberLazyListState()
    LaunchedEffect(id) {
        val o = runCatching { Api.rows("group_chats?id=eq.$id&select=id,kind,title,slug,owner_id").getJSONObject(0) }.getOrNull()
        if (o == null) failed = true else chat = gchat(o)
    }
    LaunchedEffect(id) {
        while (true) {
            loadGroupMessages(id)?.let { if (it != msgs) msgs = it }
            delay(3000)
        }
    }
    LaunchedEffect(msgs.size) { if (msgs.isNotEmpty()) state.scrollToItem(msgs.lastIndex) }
    val c = chat
    val isOwner = c != null && c.owner == Api.uid
    val canPost = c != null && (!c.channel || isOwner)
    Scaffold(topBar = {
        TopAppBar(
            title = {
                Column {
                    Text(c?.title ?: "", maxLines = 1)
                    if (c != null) Text(
                        (if (c.channel) "Канал" else "Группа") + " · @" + c.slug,
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
            actions = {
                if (c != null) Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Меню") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(if (isOwner) "Удалить" else "Покинуть") },
                            onClick = { menu = false; confirm = if (isOwner) "delete" else "leave" }
                        )
                    }
                }
            }
        )
    }) { pad ->
        Column(Modifier.padding(pad).consumeWindowInsets(pad).imePadding().fillMaxSize()) {
            if (failed) Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { Text("Чат не найден или вы не участник") }
            else LazyColumn(
                Modifier.weight(1f).fillMaxWidth(), state = state,
                contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (msgs.isEmpty()) item { Text("Сообщений пока нет", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(msgs, key = { it.id }) { m ->
                    val mine = m.sender == Api.uid
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.widthIn(max = 300.dp)
                        ) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                if (!mine) Text("@" + m.nick, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                Text(m.body)
                                Text(
                                    timeOf(m.at), Modifier.align(Alignment.End), style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            if (c != null && !canPost) Text(
                "В канале пишет только автор", Modifier.fillMaxWidth().padding(16.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (canPost) Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    text, { text = it.take(2000) }, Modifier.weight(1f), shape = RoundedCornerShape(24.dp),
                    placeholder = { Text("Сообщение") }, maxLines = 4
                )
                FilledIconButton(enabled = text.isNotBlank(), onClick = {
                    val t = text.trim()
                    text = ""
                    sc.launch {
                        val e = Api.problem(
                            Api.rest("POST", "group_messages", JSONObject().put("chat_id", id).put("sender_id", Api.uid).put("body", t), "return=minimal")
                        )
                        if (e != null) { toast(ctx, e); text = t }
                        loadGroupMessages(id)?.let { msgs = it }
                    }
                }) { Icon(Icons.AutoMirrored.Filled.Send, "Отправить") }
            }
        }
    }
    val cf = confirm
    if (cf != null && c != null) Confirm(
        if (cf == "delete") "Удалить «${c.title}»?" else "Покинуть «${c.title}»?",
        if (cf == "delete") "Все сообщения будут удалены безвозвратно." else "Вы сможете вступить снова по адресу @${c.slug}.",
        if (cf == "delete") "Удалить" else "Покинуть",
        { confirm = null }
    ) {
        sc.launch {
            val r = if (cf == "delete") Api.rest("DELETE", "group_chats?id=eq.$id", null, "return=minimal")
            else Api.rest("DELETE", "group_members?chat_id=eq.$id&user_id=eq.${Api.uid}", null, "return=minimal")
            val e = Api.problem(r)
            if (e != null) toast(ctx, e) else onBack()
        }
    }
}
