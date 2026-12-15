@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.fmessage

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Общий чат: группа со slug general (SQL v18). Последнее сообщение нужно для превью в списке. */
private class GeneralInfo(val id: Long, val last: Pair<String, String>?)

private suspend fun loadGeneral(): GeneralInfo? = runCatching {
    val id = Api.rows("group_chats?slug=eq.general&select=id").getJSONObject(0).getLong("id")
    val a = Api.rows("group_messages?chat_id=eq.$id&order=id.desc&limit=1&select=body,sender:profiles!sender_id(nick)")
    val last = if (a.length() > 0) a.getJSONObject(0).let { (it.optJSONObject("sender")?.optString("nick") ?: "?") to it.getString("body") } else null
    GeneralInfo(id, last)
}.getOrNull()

/**
 * Вкладка «Чаты»: как ChatsScreen, но первой строкой всегда закреплён «Общий чат» (его открывает GroupChat).
 * Старый ChatsScreen в ChatScreens.kt больше не используется.
 */
@Composable
fun ChatsHome(onOpen: (String) -> Unit, onGroup: (Long) -> Unit) {
    var list by remember { mutableStateOf<List<ChatPreview>>(emptyList()) }
    var general by remember { mutableStateOf<GeneralInfo?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var dlg by remember { mutableStateOf(false) }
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
    Scaffold(
        topBar = { TopAppBar(title = { Text("Чаты", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { dlg = true },
                icon = { Icon(Icons.Outlined.Edit, null) },
                text = { Text("Новый чат") },
                modifier = Modifier.padding(bottom = dock)
            )
        }
    ) { pad ->
        if (!loaded) {
            val e = error
            if (e == null) Loading(Modifier.fillMaxSize().padding(pad))
            else LoadError("Не удалось загрузить чаты", e, Modifier.fillMaxSize().padding(pad))
        } else {
            val g = general
            val offset = if (g != null) 1 else 0
            val total = list.size + offset
            LazyColumn(
                Modifier.fillMaxSize().padding(pad),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = dock + 88.dp),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
            ) {
                if (g != null) item(key = "general") { GeneralRow(g, total) { onGroup(g.id) } }
                if (list.isEmpty()) item(key = "empty") {
                    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.Chat, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                        Spacer(Modifier.height(12.dp))
                        Text("Личных чатов пока нет", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Нажмите «Новый чат» и введите ник собеседника", textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                itemsIndexed(list, key = { _, c -> c.peer }) { i, c -> ChatRow(c, i + offset, total, onOpen) }
            }
        }
    }
    if (dlg) NewChatDialog(onDismiss = { dlg = false }, onOpen = { dlg = false; onOpen(it) })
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
