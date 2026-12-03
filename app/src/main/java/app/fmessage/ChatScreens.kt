@file:OptIn(ExperimentalMaterial3Api::class)

package app.fmessage

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun Avatar(n: String) {
    Box(
        Modifier.size(40.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        Alignment.Center
    ) { Text(n.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimaryContainer) }
}

@Composable
fun ChatsScreen(onOpen: (String) -> Unit) {
    var list by remember { mutableStateOf<List<Pair<String, Msg>>>(emptyList()) }
    var dlg by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            runCatching { list = Api.chats() }
            delay(3000)
        }
    }
    Scaffold(
        topBar = { TopAppBar(title = { Text("fMessage") }) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { dlg = true }) { Text("Новый чат") } }
    ) { pad ->
        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad), Alignment.Center) { Text("Пока нет чатов") }
        } else {
            LazyColumn(Modifier.padding(pad)) {
                items(list, key = { it.first }) { (peer, m) ->
                    val name = Api.nicks[peer] ?: "…"
                    ListItem(
                        headlineContent = { Text(name) },
                        supportingContent = { Text(m.body, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingContent = { Avatar(name) },
                        modifier = Modifier.clickable { onOpen(peer) }
                    )
                }
            }
        }
    }
    if (dlg) NewChatDialog(onDismiss = { dlg = false }, onOpen = { dlg = false; onOpen(it) })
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
fun ChatScreen(peer: String, onBack: () -> Unit, onProfile: () -> Unit) {
    var msgs by remember { mutableStateOf<List<Msg>>(emptyList()) }
    var text by remember { mutableStateOf("") }
    val st = rememberLazyListState()
    val sc = rememberCoroutineScope()
    suspend fun load() { runCatching { msgs = Api.thread(peer) } }
    LaunchedEffect(Unit) {
        while (true) {
            load()
            delay(2000)
        }
    }
    LaunchedEffect(msgs.size) { if (msgs.isNotEmpty()) st.scrollToItem(msgs.lastIndex) }
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = { Text(Api.nicks[peer] ?: "", Modifier.clickable { onProfile() }) },
                navigationIcon = { TextButton(onClick = onBack) { Text("Назад") } },
                actions = { TextButton(onClick = onProfile) { Text("Профиль") } }
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(), state = st,
                contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(msgs, key = { it.id }) { m ->
                    val me = m.from == Api.uid
                    Box(Modifier.fillMaxWidth(), contentAlignment = if (me) Alignment.CenterEnd else Alignment.CenterStart) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (me) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                        ) { Text(m.body, Modifier.widthIn(max = 280.dp).padding(horizontal = 14.dp, vertical = 8.dp)) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    text, { text = it }, Modifier.weight(1f),
                    placeholder = { Text("Сообщение") }, maxLines = 4, shape = RoundedCornerShape(24.dp)
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = {
                    val t = text.trim()
                    if (t.isNotEmpty()) {
                        text = ""
                        sc.launch { Api.send(peer, t); load() }
                    }
                }) { Text("➤") }
            }
        }
    }
}
