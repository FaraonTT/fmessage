@file:OptIn(ExperimentalMaterial3Api::class)

package app.fmessage

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ChatsScreen(onOpen: (String) -> Unit) {
    var list by remember { mutableStateOf<List<Pair<String, Msg>>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var dlg by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            runCatching { list = Api.chats(); loaded = true }
            delay(3000)
        }
    }
    Scaffold(
        topBar = { TopAppBar(title = { Text("Чаты", fontWeight = FontWeight.Bold) }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { dlg = true },
                icon = { Icon(Icons.Outlined.Edit, null) },
                text = { Text("Новый чат") }
            )
        }
    ) { pad ->
        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad), Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                    Icon(Icons.Outlined.Chat, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                    Spacer(Modifier.height(12.dp))
                    Text(if (loaded) "Пока нет чатов" else "Загрузка…", style = MaterialTheme.typography.titleMedium)
                    if (loaded) Text(
                        "Нажмите «Новый чат» и введите ник собеседника",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(bottom = 88.dp)) {
                items(list, key = { it.first }) { (peer, m) -> ChatRow(peer, m, onOpen) }
            }
        }
    }
    if (dlg) NewChatDialog(onDismiss = { dlg = false }, onOpen = { dlg = false; onOpen(it) })
}

@Composable
fun ChatRow(peer: String, m: Msg, onOpen: (String) -> Unit) {
    val name = Api.nicks[peer] ?: "…"
    Row(
        Modifier.fillMaxWidth().clickable { onOpen(peer) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ChatAvatar(peer, name, 54.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(listTime(m.at), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(2.dp))
            Row {
                if (m.from == Api.uid) Text("Вы: ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                Text(
                    m.body, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun NewChatDialog(onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    var n by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    val sc = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новый чат") },
        text = {
            Column {
                OutlinedTextField(n, { n = it.lowercase().trim() }, label = { Text("Ник собеседника") }, singleLine = true)
                if (err.isNotEmpty()) Text(err, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                sc.launch {
                    val id = runCatching { Api.findUser(n) }.getOrNull()
                    when {
                        id == null -> err = "Не найден"
                        id == Api.uid -> err = "Это вы"
                        else -> onOpen(id)
                    }
                }
            }) { Text("Открыть") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable
fun Bubble(m: Msg, first: Boolean, last: Boolean) {
    val me = m.from == Api.uid
    val big = 20.dp
    val small = 6.dp
    val tail = 4.dp
    val shape = if (me) RoundedCornerShape(
        topStart = big, topEnd = if (first) big else small, bottomStart = big, bottomEnd = if (last) tail else small
    ) else RoundedCornerShape(
        topStart = if (first) big else small, topEnd = big, bottomStart = if (last) tail else small, bottomEnd = big
    )
    Box(
        Modifier.fillMaxWidth().padding(top = if (first) 6.dp else 0.dp),
        contentAlignment = if (me) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Surface(
            shape = shape, modifier = Modifier.widthIn(max = 300.dp),
            color = if (me) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(Modifier.padding(start = 12.dp, end = 10.dp, top = 7.dp, bottom = 4.dp)) {
                Text(m.body, style = MaterialTheme.typography.bodyLarge)
                Text(
                    timeOf(m.at), Modifier.align(Alignment.End), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            }
        }
    }
}

@Composable
fun ChatScreen(peer: String, onBack: () -> Unit, onProfile: () -> Unit) {
    var msgs by remember { mutableStateOf<List<Msg>>(emptyList()) }
    var text by remember { mutableStateOf("") }
    val st = rememberLazyListState()
    val sc = rememberCoroutineScope()
    val name = Api.nicks[peer] ?: ""
    val rows = remember(msgs) { buildRows(msgs) }
    suspend fun load() { runCatching { msgs = Api.thread(peer) } }
    LaunchedEffect(peer) { Api.loadPeer(peer) }
    LaunchedEffect(Unit) {
        while (true) {
            load()
            delay(2000)
        }
    }
    LaunchedEffect(rows.size) { if (rows.isNotEmpty()) st.animateScrollToItem(rows.lastIndex) }
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = {
                    Row(Modifier.clickable { onProfile() }, verticalAlignment = Alignment.CenterVertically) {
                        ChatAvatar(peer, name.ifEmpty { "?" }, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text("профиль", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } }
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (rows.isEmpty()) Text(
                    "Напишите первое сообщение", Modifier.align(Alignment.Center),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyColumn(
                    Modifier.fillMaxSize(), state = st,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    items(rows.size, key = { i ->
                        when (val r = rows[i]) {
                            is DayItem -> "d$i"
                            is MsgItem -> "m${r.m.id}"
                        }
                    }) { i ->
                        when (val r = rows[i]) {
                            is DayItem -> Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), Alignment.Center) {
                                Text(
                                    r.label,
                                    Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(50))
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            is MsgItem -> Bubble(r.m, r.first, r.last)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
                TextField(
                    text, { text = it }, Modifier.weight(1f),
                    placeholder = { Text("Сообщение") }, maxLines = 5, shape = RoundedCornerShape(26.dp),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                )
                AnimatedVisibility(
                    visible = text.isNotBlank(),
                    enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()
                ) {
                    Row {
                        Spacer(Modifier.width(8.dp))
                        FilledIconButton(
                            modifier = Modifier.size(54.dp),
                            onClick = {
                                val t = text.trim()
                                if (t.isNotEmpty()) {
                                    text = ""
                                    sc.launch { Api.send(peer, t); load() }
                                }
                            }
                        ) { Icon(Icons.AutoMirrored.Filled.Send, "Отправить") }
                    }
                }
            }
        }
    }
}
