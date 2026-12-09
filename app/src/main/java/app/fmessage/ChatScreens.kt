@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)

package app.fmessage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.OffsetDateTime

/** Уменьшает JPEG до 1600 точек по длинной стороне (ImageDecoder сам учитывает поворот) */
private fun shrinkJpeg(ctx: Context, uri: Uri): ByteArray? {
    if (Build.VERSION.SDK_INT < 28) return null
    return runCatching {
        val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val m = maxOf(w, h)
            if (m > 1600) decoder.setTargetSize(maxOf(1, w * 1600 / m), maxOf(1, h * 1600 / m))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
        out.toByteArray()
    }.getOrNull()
}

suspend fun uploadChatImage(ctx: Context, uri: Uri): String? {
    val mime = ctx.contentResolver.getType(uri) ?: return null
    val bytes = withContext(Dispatchers.IO) {
        (if (Prefs.compress && mime == "image/jpeg") shrinkJpeg(ctx, uri) else null)
            ?: runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
    } ?: return null
    if (bytes.size > 10 * 1024 * 1024) return null
    val ext = mime.substringAfter('/').replace("jpeg", "jpg")
    return Api.upload("chat-${System.currentTimeMillis()}.$ext", bytes, mime)
}

@Composable
fun ChatsScreen(onOpen: (String) -> Unit) {
    var list by remember { mutableStateOf<List<ChatPreview>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var dlg by remember { mutableStateOf(false) }
    val dock = LocalDockSpace.current
    // отметка «в сети» работает, пока приложение на экране (один раз на процесс)
    LaunchedEffect(Unit) { Presence.start() }
    LaunchedEffect(Unit) {
        while (true) {
            runCatching { list = Api.chats(); loaded = true; error = null }.onFailure { error = it.message ?: "Ошибка" }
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
        } else if (list.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad), Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                    Icon(Icons.Outlined.Chat, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                    Spacer(Modifier.height(12.dp))
                    Text("Пока нет чатов", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Нажмите «Новый чат» и введите ник собеседника", textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(pad),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = dock + 88.dp),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
            ) {
                itemsIndexed(list, key = { _, c -> c.peer }) { i, c -> ChatRow(c, i, list.size, onOpen) }
            }
        }
    }
    if (dlg) NewChatDialog(onDismiss = { dlg = false }, onOpen = { dlg = false; onOpen(it) })
}

@Composable
fun LoadError(title: String, detail: String, modifier: Modifier) {
    Box(modifier, Alignment.Center) {
        Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(detail, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            Text("Пробую снова…", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun ChatRow(c: ChatPreview, index: Int, count: Int, onOpen: (String) -> Unit) {
    val name = Api.nicks[c.peer] ?: "…"
    val m = c.last
    val mine = m.from == Api.uid
    val handles = Api.handles[c.peer]
    val ps = Presence.map[c.peer]
    val preview = when {
        m.gift == STARS_CARD -> "★ ${m.giftPrice} fStars"
        m.gift != null -> "🎁 Подарок"
        isStickerImage(m) -> "🖼 Стикер"
        m.image != null && m.body.isEmpty() -> "📷 Фото"
        else -> m.body
    }
    SegmentedListItem(
        onClick = { onOpen(c.peer) },
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        leadingContent = {
            Box {
                ChatAvatar(c.peer, name, 52.dp)
                // зелёная точка: собеседник сейчас в сети
                if (ps?.online == true) Box(
                    Modifier.align(Alignment.BottomEnd).size(15.dp)
                        .background(MaterialTheme.colorScheme.surface, CircleShape).padding(2.5.dp)
                        .background(Color(0xFF34C759), CircleShape)
                )
            }
        },
        supportingContent = {
            if (ps?.typing == true) Text("печатает…", maxLines = 1, color = MaterialTheme.colorScheme.primary)
            else Text((if (mine) "Вы: " else "") + preview, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (mine) {
                        Icon(
                            if (m.readAt != null) Icons.Filled.DoneAll else Icons.Filled.Done, null, Modifier.size(15.dp),
                            tint = if (m.readAt != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(3.dp))
                    }
                    Text(
                        listTime(m.at),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (c.unread > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (c.unread > 0) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (c.unread > 99) "99+" else "${c.unread}",
                        Modifier.background(MaterialTheme.colorScheme.primary, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        },
        content = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name + if (c.peer in Prefs.muted) " 🔕" else "", fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                )
                if (handles != null && handles.names.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    HandleLine(handles, MaterialTheme.typography.labelSmall, compact = true)
                }
            }
        }
    )
}

/** Поиск: сначала находим человека и показываем его имена, потом открываем чат */
@Composable
fun NewChatDialog(onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    var n by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val sc = rememberCoroutineScope()
    fun find() {
        busy = true
        sc.launch {
            val id = runCatching { Api.findUser(n) }.getOrNull()
            when {
                id == null -> err = "Не найден"
                id == Api.uid -> err = "Это вы"
                else -> { Api.loadPeer(id); found = id }
            }
            busy = false
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новый чат") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    n, { v -> n = v.lowercase().trim().removePrefix("@"); found = null; err = "" },
                    label = { Text("Ник или коллекционное имя") }, singleLine = true
                )
                if (err.isNotEmpty()) Text(err, color = MaterialTheme.colorScheme.error)
                val f = found
                if (f != null) Surface(
                    onClick = { onOpen(f) }, shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        ChatAvatar(f, Api.nicks[f] ?: "?", 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(Api.nicks[f] ?: "", fontWeight = FontWeight.SemiBold)
                            Api.handles[f]?.let { HandleLine(it, MaterialTheme.typography.labelMedium) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && n.length >= 3, onClick = { val f = found; if (f != null) onOpen(f) else find() }) {
                Text(if (found != null) "Открыть" else "Найти")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

/** Подарок в переписке: карточка по центру с картинкой и стоимостью; нажатие проигрывает звук подарка. Перевод fStars рисуется отдельной карточкой */
@Composable
fun GiftNotice(m: Msg, peerName: String) {
    val id = m.gift ?: return
    if (id == STARS_CARD) {
        StarsNotice(m, peerName)
        return
    }
    val ctx = LocalContext.current
    val mine = m.from == Api.uid
    val (c1, c2) = giftColors(id)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), Alignment.Center) {
        Card(
            shape = RoundedCornerShape(32.dp), modifier = Modifier.width(264.dp).clickable { GiftSound.play(ctx, id) },
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (mine) "Вы отправили подарок" else "Вам подарок", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(if (mine) "для $peerName" else "от $peerName", style = MaterialTheme.typography.bodySmall, color = muted)
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier.size(140.dp).clip(RoundedCornerShape(40.dp)).background(Brush.radialGradient(listOf(c1, c2))),
                    Alignment.Center
                ) { GiftFace(id, 104.dp) }
                Spacer(Modifier.height(10.dp))
                Text(Api.giftTitles[id] ?: "Подарок", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Text(
                    "${m.giftPrice} ★ fStars",
                    Modifier.background(MaterialTheme.colorScheme.primaryContainer, CircleShape).padding(horizontal = 14.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                if (m.body.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(m.body, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(timeOf(m.at), style = MaterialTheme.typography.labelSmall, color = muted)
                    if (mine) {
                        Spacer(Modifier.width(4.dp))
                        StatusMark(m, muted)
                    }
                }
            }
        }
    }
}

/** Статус своего сообщения: часы (отправляется), одна галочка (доставлено), две в цвете акцента (прочитано) */
@Composable
fun StatusMark(m: Msg, muted: Color) {
    val icon = when {
        m.id < 0 -> Icons.Outlined.Schedule
        m.readAt != null -> Icons.Filled.DoneAll
        else -> Icons.Filled.Done
    }
    Icon(icon, if (m.readAt != null) "Прочитано" else "Доставлено", Modifier.size(15.dp), tint = if (m.readAt != null) MaterialTheme.colorScheme.primary else muted)
}

/**
 * Пузырь сообщения. Подряд идущие от одного автора собраны в группу (малый отступ, мелкие углы внутри),
 * между группами большой отступ. Время и статус — в правом нижнем углу, на строке текста, если она есть.
 * Стикеры (картинка из набора или 1–3 эмодзи) рисуются без пузыря.
 */
@Composable
fun Bubble(
    m: Msg, first: Boolean, last: Boolean, peerName: String, byId: Map<Long, Msg>,
    onReply: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit, onImage: (String) -> Unit
) {
    val me = m.from == Api.uid
    val big = 20.dp
    val small = 5.dp
    val tail = 4.dp
    val shape = if (me) RoundedCornerShape(
        topStart = big, topEnd = if (first) big else small, bottomStart = big, bottomEnd = if (last) tail else small
    ) else RoundedCornerShape(
        topStart = if (first) big else small, topEnd = big, bottomStart = if (last) tail else small, bottomEnd = big
    )
    var menu by remember { mutableStateOf(false) }
    val clip = LocalClipboardManager.current
    val img = m.image
    val quoted = m.replyTo?.let { byId[it] }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
    var reveal by remember(img) { mutableStateOf(false) }
    val isSticker = isStickerImage(m)
    val plain = isSticker || (img == null && isEmojiOnly(m.body))
    // невидимый хвост резервирует место под время, поэтому оно не наезжает на текст
    val tailSpace = Char(160).toString().repeat(8 + (if (me) 4 else 0) + (if (m.edited) 11 else 0))
    Box(
        Modifier.fillMaxWidth().padding(top = if (first) 10.dp else 2.dp),
        contentAlignment = if (me) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box {
            if (plain) {
                Column(
                    Modifier.combinedClickable(onClick = {}, onLongClick = { if (m.id > 0) menu = true }).padding(horizontal = 4.dp),
                    horizontalAlignment = if (me) Alignment.End else Alignment.Start
                ) {
                    if (isSticker && img != null) AsyncImage(img, null, Modifier.size(160.dp), contentScale = ContentScale.Fit)
                    else Text(m.body, fontSize = 64.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(timeOf(m.at), style = MaterialTheme.typography.labelSmall, color = muted)
                        if (me) {
                            Spacer(Modifier.width(3.dp))
                            StatusMark(m, muted)
                        }
                    }
                }
            } else Surface(
                shape = shape,
                modifier = Modifier.widthIn(max = 320.dp).combinedClickable(onClick = {}, onLongClick = { if (m.id > 0) menu = true }),
                color = if (me) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Column(Modifier.padding(start = 12.dp, end = 10.dp, top = 7.dp, bottom = 5.dp)) {
                    if (quoted != null) Row(Modifier.padding(bottom = 4.dp).height(IntrinsicSize.Min)) {
                        Box(Modifier.width(3.dp).fillMaxHeight().background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)))
                        Spacer(Modifier.width(6.dp))
                        Column {
                            Text(
                                if (quoted.from == Api.uid) "Вы" else peerName, style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                if (quoted.gift == STARS_CARD) "Перевод fStars" else if (quoted.gift != null) "Подарок" else if (isStickerImage(quoted)) "Стикер"
                                else if (quoted.image != null && quoted.body.isEmpty()) "Фото" else quoted.body,
                                style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (img != null) {
                        if (Prefs.autoMedia || reveal) AsyncImage(
                            img, null,
                            Modifier.padding(bottom = 4.dp).widthIn(max = 280.dp).heightIn(max = 320.dp)
                                .clip(RoundedCornerShape(14.dp)).clickable { onImage(img) },
                            contentScale = ContentScale.Fit
                        ) else OutlinedButton(onClick = { reveal = true }) { Text("📷 Загрузить фото") }
                    }
                    Box {
                        if (m.body.isNotEmpty()) Text(
                            buildAnnotatedString {
                                append(m.body)
                                withStyle(SpanStyle(color = Color.Transparent)) { append(tailSpace) }
                            },
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Row(Modifier.align(Alignment.BottomEnd), verticalAlignment = Alignment.CenterVertically) {
                            if (m.edited) Text("изменено ", style = MaterialTheme.typography.labelSmall, color = muted)
                            Text(timeOf(m.at), style = MaterialTheme.typography.labelSmall, color = muted)
                            if (me) {
                                Spacer(Modifier.width(3.dp))
                                StatusMark(m, muted)
                            }
                        }
                    }
                }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Ответить") }, onClick = { menu = false; onReply() })
                if (m.body.isNotEmpty()) DropdownMenuItem(
                    text = { Text("Копировать") },
                    onClick = { menu = false; clip.setText(AnnotatedString(m.body)) }
                )
                if (me && m.body.isNotEmpty() && img == null) DropdownMenuItem(text = { Text("Изменить") }, onClick = { menu = false; onEdit() })
                if (me) DropdownMenuItem(
                    text = { Text("Удалить", color = MaterialTheme.colorScheme.error) },
                    onClick = { menu = false; onDelete() }
                )
            }
        }
    }
}

@Composable
fun ChatScreen(peer: String, onBack: () -> Unit, onProfile: () -> Unit) {
    val ctx = LocalContext.current
    var msgs by remember { mutableStateOf<List<Msg>>(emptyList()) }
    var pending by remember { mutableStateOf<List<Msg>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var uploading by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf<Msg?>(null) }
    var editing by remember { mutableStateOf<Msg?>(null) }
    var viewer by remember { mutableStateOf<String?>(null) }
    var more by remember { mutableStateOf(false) }
    var blocked by remember { mutableStateOf(false) }
    var stickers by remember { mutableStateOf(false) }
    var marked by remember { mutableStateOf(0L) }
    val st = rememberLazyListState()
    val sc = rememberCoroutineScope()
    val name = Api.nicks[peer] ?: ""
    val handles = Api.handles[peer]
    val ps = Presence.map[peer]
    val all = remember(msgs, pending) { msgs + pending }
    val rows = remember(all) { buildRows(all) }
    val byId = remember(all) { all.associateBy { it.id } }
    suspend fun load() { runCatching { msgs = Api.thread(peer); loaded = true; error = null }.onFailure { error = it.message ?: "Ошибка" } }
    DisposableEffect(peer) {
        AppState.openPeer = peer
        onDispose { if (AppState.openPeer == peer) AppState.openPeer = null }
    }
    LaunchedEffect(peer) { Api.loadPeer(peer); blocked = peer in Api.blocked() }
    LaunchedEffect(Unit) {
        while (true) {
            load()
            runCatching { Presence.refresh(listOf(peer)) }
            // прочитанным отмечаем только то, что пользователь действительно видит
            val newest = msgs.lastOrNull { it.to == Api.uid && it.readAt == null }?.id
            if (AppState.visible && newest != null && newest != marked) {
                Api.markRead(peer)
                marked = newest
                Notifier.cancel(ctx, peer)
            }
            delay(2000)
        }
    }
    // «печатает…»: пока в поле есть текст, раз в 3 секунды сообщаем собеседнику; при отправке или выходе — снимаем
    val typing = text.isNotBlank() && editing == null
    LaunchedEffect(peer, typing) {
        if (typing) try {
            while (true) {
                Presence.ping(peer)
                delay(3000)
            }
        } finally {
            withContext(NonCancellable) { Presence.ping(null) }
        }
    }
    LaunchedEffect(peer) { Notifier.cancel(ctx, peer) }
    LaunchedEffect(rows.size) { if (rows.isNotEmpty()) st.animateScrollToItem(rows.lastIndex) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) sc.launch {
            uploading = true
            val url = uploadChatImage(ctx, uri)
            if (url == null) toast(ctx, "Не удалось загрузить фото (JPG/PNG/WebP до 10 МБ)")
            else {
                val r = reply
                reply = null
                if (!Api.send(peer, "", r?.id, url)) toast(ctx, "Не отправлено")
                load()
            }
            uploading = false
        }
    }
    fun send() {
        val t = text.trim()
        if (t.isEmpty()) return
        val ed = editing
        if (ed != null) {
            text = ""; editing = null
            sc.launch { Api.problem(Api.editMessage(ed.id, t))?.let { toast(ctx, it) }; load() }
            return
        }
        val r = reply
        text = ""; reply = null
        val temp = Msg(-System.nanoTime(), Api.uid, peer, t, OffsetDateTime.now().toString(), replyTo = r?.id)
        pending = pending + temp
        sc.launch {
            if (!Api.send(peer, t, r?.id)) toast(ctx, "Не отправлено")
            load()
            pending = pending.filter { it.id != temp.id }
        }
    }
    /** Эмодзи-стикер: обычное текстовое сообщение, которое чат рисует крупно */
    fun sendEmoji(e: String) {
        val r = reply
        reply = null
        val temp = Msg(-System.nanoTime(), Api.uid, peer, e, OffsetDateTime.now().toString(), replyTo = r?.id)
        pending = pending + temp
        sc.launch {
            if (!Api.send(peer, e, r?.id)) toast(ctx, "Не отправлено")
            load()
            pending = pending.filter { it.id != temp.id }
        }
    }
    /** Стикер-картинка из набора: сообщение с пустым текстом и image_url */
    fun sendSticker(url: String) {
        val r = reply
        reply = null
        sc.launch {
            if (!Api.send(peer, "", r?.id, url)) toast(ctx, "Не отправлено")
            load()
        }
    }
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = {
                    Row(Modifier.clickable { onProfile() }, verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            ChatAvatar(peer, name.ifEmpty { "?" }, 40.dp)
                            if (ps?.online == true && !blocked) Box(
                                Modifier.align(Alignment.BottomEnd).size(13.dp)
                                    .background(MaterialTheme.colorScheme.surface, CircleShape).padding(2.dp)
                                    .background(Color(0xFF34C759), CircleShape)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            if (blocked) Text(
                                "в чёрном списке", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            ) else if (ps != null) Row(verticalAlignment = Alignment.CenterVertically) {
                                if (ps.typing) Text(
                                    "печатает…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary
                                ) else {
                                    Text(
                                        Presence.label(ps), style = MaterialTheme.typography.labelSmall,
                                        color = if (ps.online) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (handles != null && handles.names.isNotEmpty()) {
                                        Spacer(Modifier.width(6.dp))
                                        HandleLine(handles, MaterialTheme.typography.labelSmall, compact = true)
                                    }
                                }
                            } else if (handles != null && handles.names.isNotEmpty()) HandleLine(handles, MaterialTheme.typography.labelSmall)
                            else Text("профиль", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
                actions = {
                    Box {
                        IconButton(onClick = { more = true }) { Icon(Icons.Filled.MoreVert, "Меню чата") }
                        DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                            DropdownMenuItem(
                                text = { Text(if (peer in Prefs.muted) "Включить уведомления" else "Без уведомлений") },
                                onClick = { more = false; Prefs.toggleMute(peer) }
                            )
                            DropdownMenuItem(
                                text = { Text(if (blocked) "Разблокировать" else "Заблокировать") },
                                onClick = {
                                    more = false
                                    sc.launch {
                                        val e = Api.setBlocked(peer, !blocked)
                                        if (e != null) toast(ctx, e) else blocked = !blocked
                                    }
                                }
                            )
                        }
                    }
                }
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val problem = error
                if (!loaded) {
                    if (problem == null) Loading(Modifier.fillMaxSize())
                    else LoadError("Не удалось загрузить переписку", problem, Modifier.fillMaxSize())
                } else if (rows.isEmpty()) Text(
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
                            is MsgItem -> if (r.m.gift != null) GiftNotice(r.m, name) else Bubble(
                                r.m, r.first, r.last, name, byId,
                                onReply = { editing = null; reply = r.m },
                                onEdit = { reply = null; editing = r.m; text = r.m.body },
                                onDelete = {
                                    sc.launch { Api.problem(Api.deleteMessage(r.m.id))?.let { toast(ctx, it) }; load() }
                                },
                                onImage = { viewer = it }
                            )
                        }
                    }
                }
            }
            if (uploading) LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp))
            val banner = editing ?: reply
            AnimatedVisibility(visible = banner != null, enter = fadeIn(), exit = fadeOut()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (editing != null) Icons.Outlined.Edit else Icons.AutoMirrored.Filled.Reply, null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (editing != null) "Редактирование" else "Ответ " + (if (reply?.from == Api.uid) "себе" else name),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            (banner?.let {
                                if (isStickerImage(it)) "Стикер" else if (it.image != null && it.body.isEmpty()) "Фото" else it.body
                            }) ?: "",
                            style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = {
                        if (editing != null) text = ""
                        editing = null; reply = null
                    }) { Icon(Icons.Outlined.Close, "Отмена") }
                }
            }
            // плавающая панель ввода
            Surface(
                shape = RoundedCornerShape(36.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 6.dp, modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Row(Modifier.padding(6.dp), verticalAlignment = Alignment.Bottom) {
                    IconButton(onClick = { picker.launch("image/*") }, enabled = !uploading, modifier = Modifier.size(54.dp)) {
                        Icon(Icons.Outlined.Image, "Прикрепить фото")
                    }
                    IconButton(onClick = { stickers = true }, modifier = Modifier.size(54.dp)) {
                        Icon(Icons.Outlined.EmojiEmotions, "Стикеры")
                    }
                    TextField(
                        text, { text = it }, Modifier.weight(1f),
                        placeholder = { Text("Сообщение") },
                        singleLine = Prefs.enterSends, maxLines = if (Prefs.enterSends) 1 else 5,
                        keyboardOptions = KeyboardOptions(imeAction = if (Prefs.enterSends) ImeAction.Send else ImeAction.Default),
                        keyboardActions = KeyboardActions(onSend = { send() }),
                        colors = TextFieldDefaults.colors(
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent
                        )
                    )
                    AnimatedVisibility(visible = text.isNotBlank(), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                        FilledIconButton(modifier = Modifier.size(54.dp), onClick = { send() }) {
                            Icon(Icons.AutoMirrored.Filled.Send, "Отправить")
                        }
                    }
                }
            }
        }
    }
    viewer?.let { url ->
        Dialog(onDismissRequest = { viewer = null }) {
            AsyncImage(
                url, null, Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable { viewer = null },
                contentScale = ContentScale.Fit
            )
        }
    }
    if (stickers) StickerSheet(
        onDismiss = { stickers = false },
        onEmoji = { stickers = false; sendEmoji(it) },
        onSticker = { stickers = false; sendSticker(it) }
    )
}
