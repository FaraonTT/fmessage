@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.fmessage

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

val DAYS = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

fun hoursText(h: JSONObject?): String? {
    val a = h?.optJSONArray("days") ?: return null
    if (a.length() == 0) return null
    val d = List(a.length()) { a.getInt(it) }.sorted().map { DAYS[(it - 1).coerceIn(0, 6)] }
    return (if (d.size == 7) "Ежедневно" else d.joinToString(", ")) + " · " + h.optString("from") + "–" + h.optString("to")
}

fun dateText(iso: String?): String? = iso?.let {
    runCatching { LocalDate.parse(it).format(DateTimeFormatter.ofPattern("dd.MM.yyyy")) }.getOrDefault(it)
}

suspend fun uploadMedia(ctx: Context, uri: Uri, kind: String) {
    val mime = ctx.contentResolver.getType(uri) ?: "application/octet-stream"
    val bytes = withContext(Dispatchers.IO) {
        runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
    }
    if (bytes == null) { toast(ctx, "Не удалось прочитать файл"); return }
    if (bytes.size > 10 * 1024 * 1024) { toast(ctx, "Файл больше 10 МБ"); return }
    val ext = mime.substringAfter('/').replace("jpeg", "jpg").replace("mpeg", "mp3").replace("mp4", "m4a")
    val url = Api.upload("$kind-${System.currentTimeMillis()}.$ext", bytes, mime)
    if (url == null) { toast(ctx, "Не удалось загрузить файл"); return }
    val col = when (kind) { "avatar" -> "avatar_url"; "banner" -> "banner_url"; else -> "music_url" }
    Api.problem(Api.rest("PATCH", "profiles?id=eq.${Api.uid}", JSONObject().put(col, url), "return=minimal"))?.let { toast(ctx, it) }
}

@Composable
fun ProfileScreen(onPage: (String) -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val sc = rememberCoroutineScope()
    var pr by remember { mutableStateOf<Profile?>(null) }
    var ch by remember { mutableStateOf<JSONObject?>(null) }
    var gifts by remember { mutableStateOf<List<UserGift>>(emptyList()) }
    var cn by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    var chooser by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }
    var kind by remember { mutableStateOf("avatar") }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick) {
        val p = Api.profile()
        if (p != null) pr = p else if (pr == null) failed = true
        ch = p?.long("channel_id")?.let { id ->
            runCatching { Api.rows("channels?id=eq.$id&select=*").getJSONObject(0) }.getOrNull()
        }
        cn = isCollectibleName(p?.str("username"))
        gifts = loadGifts(Api.uid)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) sc.launch {
            uploading = true
            uploadMedia(ctx, uri, kind)
            uploading = false
            tick++
        }
    }
    BackHandler(enabled = edit) { edit = false }
    val p = pr
    if (p == null) {
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            if (failed) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Не удалось загрузить профиль")
                TextButton(onClick = { failed = false; tick++ }) { Text("Повторить") }
            } else Loading()
        }
        return
    }
    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = edit,
            transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) },
            label = "profile"
        ) { e ->
            if (e) EditProfile(
                p, ch, onClose = { edit = false }, onSaved = { tick++ },
                pickMusic = { kind = "music"; picker.launch("audio/*") }, onPage = onPage
            ) else ProfileView(p, ch, gifts, true, cn, onPage) {
                ActionBtn(Icons.Outlined.PhotoCamera, "Выбрать фото") { chooser = true }
                ActionBtn(Icons.Outlined.Edit, "Изменить") { edit = true }
                ActionBtn(Icons.Outlined.Settings, "Настройки профиля", onSettings)
            }
        }
        if (uploading) LinearWavyProgressIndicator(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(16.dp))
    }
    if (chooser) AlertDialog(
        onDismissRequest = { chooser = false }, title = { Text("Выбрать фото") },
        text = {
            Column {
                listOf("avatar" to "Аватарка", "banner" to "Баннер").forEach { (k, l) ->
                    ListItem(
                        headlineContent = { Text(l) }, leadingContent = { IconBadge(Icons.Outlined.PhotoCamera) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { kind = k; chooser = false; picker.launch("image/*") }
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { chooser = false }) { Text("Отмена") } }
    )
}

@Composable
fun RowScope.ActionBtn(icon: ImageVector, label: String, onClick: () -> Unit) {
    FilledTonalButton(
        onClick, Modifier.weight(1f).height(72.dp), shape = RoundedCornerShape(24.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, null, Modifier.size(22.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 2)
        }
    }
}

/** Строка в стиле Telegram: значение сверху, подпись под ним; коллекционные — градиент и значок. tappable — строка нажимается (например, дата рождения именинника) */
@Composable
fun InfoRow(
    icon: ImageVector, label: String, value: String?, locked: Boolean = false,
    collectible: Boolean = false, tappable: Boolean = false, onClick: (() -> Unit)? = null
) {
    ListItem(
        headlineContent = {
            if (value == null) Text("Не указано", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else if (collectible) Text(value, style = LocalTextStyle.current.copy(brush = CollectibleBrush), fontWeight = FontWeight.SemiBold)
            else Text(value)
        },
        supportingContent = { Text(label) },
        leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) },
        trailingContent = when {
            locked -> ({
                AssistChip(
                    onClick = { onClick?.invoke() }, label = { Text("fPremium") },
                    leadingIcon = { Icon(Icons.Filled.Lock, null, Modifier.size(16.dp)) }
                )
            })
            collectible && value != null -> ({ CollectibleChip() })
            else -> null
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = if (onClick != null && (locked || tappable)) Modifier.clickable { onClick() } else Modifier
    )
}

/** Единая строка «Имя пользователя»: @основное · также @второе @третье */
@Composable
fun UsernamesRow(h: Handles) {
    ListItem(
        headlineContent = {
            if (h.names.isEmpty()) Text("Не указано", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else HandleLine(h, LocalTextStyle.current)
        },
        supportingContent = { Text("Имя пользователя") },
        leadingContent = { Icon(Icons.Outlined.AlternateEmail, null, tint = MaterialTheme.colorScheme.primary) },
        trailingContent = if (h.names.any { it.second }) ({ CollectibleChip() }) else null,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun MusicRow(url: String, title: String, artist: String) {
    var playing by remember { mutableStateOf(false) }
    var prepared by remember(url) { mutableStateOf(false) }
    val mp = remember(url) {
        MediaPlayer().apply {
            setAudioAttributes(AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            runCatching { setDataSource(url) }
        }
    }
    DisposableEffect(url) { onDispose { runCatching { mp.release() } } }
    ListItem(
        headlineContent = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(artist.ifEmpty { "Без исполнителя" }, maxLines = 1) },
        leadingContent = { IconBadge(Icons.Outlined.MusicNote) },
        trailingContent = {
            FilledIconButton(onClick = {
                runCatching {
                    if (playing) { mp.pause(); playing = false }
                    else if (prepared) { mp.start(); playing = true }
                    else {
                        mp.setOnPreparedListener { prepared = true; it.start(); playing = true }
                        mp.setOnCompletionListener { playing = false }
                        mp.setOnErrorListener { _, _, _ -> playing = false; true }
                        mp.prepareAsync()
                    }
                }
            }) { Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Пауза" else "Играть") }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

/** Общий экран профиля (свой/чужой) в стиле Telegram: центрированная аватарка, @имя, коллекционные значки, сетка подарков */
@Composable
fun ProfileView(
    p: Profile, ch: JSONObject?, gifts: List<UserGift>, mine: Boolean, collectibleName: Boolean,
    onPage: (String) -> Unit, actions: @Composable RowScope.() -> Unit
) {
    val ctx = LocalContext.current
    val low = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    val nick = p.str("nick") ?: "?"
    val username = p.str("username")
    val userId = p.str("id")
    var owned by remember(userId) { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(p) { if (userId != null) owned = ownedNames(userId) }
    val extra = owned.filter { !it.equals(username, ignoreCase = true) }
    val handles = Handles(username, extra, collectibleName)
    var detail by remember { mutableStateOf<UserGift?>(null) }
    var allGifts by remember { mutableStateOf(false) }
    // День рождения сегодня: при заходе в профиль открывается карточка на 8 секунд (играет песня), затем сворачивается в дату;
    // снова открыть можно тапом по дате рождения
    val bdToday = isBirthdayToday(p.str("birthday"))
    var cardOpen by remember(userId, bdToday) { mutableStateOf(bdToday) }
    LaunchedEffect(cardOpen) {
        if (cardOpen) {
            BirthdaySong.start(ctx)
            delay(8000)
            cardOpen = false
        } else BirthdaySong.stop()
    }
    DisposableEffect(Unit) { onDispose { BirthdaySong.stop() } }
    val ring: Brush = if (p.premium) Brush.sweepGradient(listOf(Color(0xFFFFC857), Color(0xFFFF8A5B), Color(0xFFFFC857)))
    else SolidColor(MaterialTheme.colorScheme.background)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp + LocalDockSpace.current)) {
        Box(Modifier.fillMaxWidth().height(200.dp)) {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))) {
                val b = p.str("banner_url")
                if (b != null) AsyncImage(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Box(
                    Modifier.fillMaxSize().background(
                        Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary))
                    )
                )
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.30f)))))
            }
            Box(
                Modifier.align(Alignment.BottomCenter).offset(y = 54.dp).size(112.dp)
                    .border(4.dp, ring, CircleShape).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                Alignment.Center
            ) {
                val a = p.str("avatar_url")
                if (a != null) AsyncImage(a, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Text(nick.take(1).uppercase(), style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Spacer(Modifier.height(62.dp))
        Appear {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(nick, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    if (p.premium) {
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Outlined.WorkspacePremium, "fPremium", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                if (handles.names.isNotEmpty()) HandleLine(
                    handles, MaterialTheme.typography.titleMedium, Modifier.fillMaxWidth(), align = TextAlign.Center
                ) else if (mine) Text(
                    "Имя пользователя не задано", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            actions()
        }
        if (bdToday) BirthdayCard(nick, cardOpen)
        val url = p.str("music_url")
        if (mine || url != null) Appear {
            Card(shape = RoundedCornerShape(28.dp), colors = low, modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp).fillMaxWidth()) {
                if (url != null) MusicRow(url, p.str("music_title") ?: "Без названия", p.str("music_artist") ?: "")
                else ListItem(
                    headlineContent = { Text("Музыка не добавлена") },
                    supportingContent = { Text("Добавьте трек через «Изменить»") },
                    leadingContent = { IconBadge(Icons.Outlined.MusicNote) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }
        }
        val phone = p.str("phone")
        val bd = dateText(p.str("birthday"))
        val about = p.str("about")
        val addr = p.str("address")
        val hrs = hoursText(p.hours)
        val phoneCollectible = phone?.startsWith("+0") == true
        if (mine || phone != null || handles.names.isNotEmpty() || bd != null || about != null || addr != null || hrs != null) Appear {
            Card(shape = RoundedCornerShape(28.dp), colors = low, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp).fillMaxWidth()) {
                if (mine || phone != null) InfoRow(
                    Icons.Outlined.Phone, "Номер телефона",
                    phone?.let { if (phoneCollectible) prettyPhone(it) else it }, collectible = phoneCollectible
                )
                if (mine || handles.names.isNotEmpty()) UsernamesRow(handles)
                if (mine || about != null) InfoRow(Icons.Outlined.Info, "О себе", about)
                if (mine || bd != null) InfoRow(
                    Icons.Outlined.Cake, if (bdToday) "День рождения · нажмите, чтобы открыть открытку" else "День рождения",
                    if (bdToday && bd != null) "$bd 🎂" else bd,
                    tappable = bdToday, onClick = if (bdToday) ({ cardOpen = true }) else null
                )
                if (mine) {
                    InfoRow(Icons.Outlined.LocationOn, "Адрес", addr, locked = !p.premium, onClick = { onPage("premium") })
                    InfoRow(Icons.Outlined.Schedule, "Часы работы", hrs, locked = !p.premium, onClick = { onPage("premium") })
                } else {
                    if (addr != null) InfoRow(Icons.Outlined.LocationOn, "Адрес", addr)
                    if (hrs != null) InfoRow(Icons.Outlined.Schedule, "Часы работы", hrs)
                }
            }
        }
        if (mine || gifts.isNotEmpty()) Appear {
            Card(shape = RoundedCornerShape(28.dp), colors = low, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp).fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Подарки", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (gifts.isNotEmpty()) Text("${gifts.size}", color = MaterialTheme.colorScheme.primary)
                        if (mine) TextButton(onClick = { onPage("gifts") }) { Text("Магазин") }
                    }
                    if (gifts.isEmpty()) Text("Пока нет подарков", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else {
                        Spacer(Modifier.height(8.dp))
                        GiftsGrid(if (allGifts) gifts else gifts.take(6)) { detail = it }
                        if (gifts.size > 6) TextButton(onClick = { allGifts = !allGifts }) {
                            Text(if (allGifts) "Свернуть" else "Показать все (${gifts.size})")
                        }
                    }
                }
            }
        }
        if (mine || ch != null) Appear {
            Card(shape = RoundedCornerShape(28.dp), colors = low, modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp).fillMaxWidth()) {
                ListItem(
                    headlineContent = { Text(ch?.optString("title") ?: "Канал не привязан") },
                    supportingContent = { Text(if (ch != null) "@" + ch.optString("slug") else "Создайте канал в «Изменить»") },
                    leadingContent = { IconBadge(Icons.Outlined.Campaign) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }
        }
    }
    detail?.let { GiftDetailDialog(it) { detail = null } }
}

@Composable
fun EditProfile(
    p: Profile, ch: JSONObject?, onClose: () -> Unit, onSaved: () -> Unit,
    pickMusic: () -> Unit, onPage: (String) -> Unit
) {
    val ctx = LocalContext.current
    val sc = rememberCoroutineScope()
    var username by remember { mutableStateOf(p.str("username") ?: "") }
    var about by remember { mutableStateOf(p.str("about") ?: "") }
    var phone by remember { mutableStateOf(p.str("phone") ?: "") }
    var birthday by remember { mutableStateOf(p.str("birthday") ?: "") }
    var address by remember { mutableStateOf(p.str("address") ?: "") }
    var days by remember {
        mutableStateOf(p.hours?.optJSONArray("days")?.let { a -> List(a.length()) { a.getInt(it) }.toSet() } ?: emptySet<Int>())
    }
    var from by remember { mutableStateOf(p.hours?.optString("from")?.ifEmpty { null } ?: "09:00") }
    var to by remember { mutableStateOf(p.hours?.optString("to")?.ifEmpty { null } ?: "18:00") }
    var mt by remember { mutableStateOf(p.str("music_title") ?: "") }
    var ma by remember { mutableStateOf(p.str("music_artist") ?: "") }
    var slug by remember { mutableStateOf("") }
    var ctitle by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var dateDlg by remember { mutableStateOf(false) }
    var owned by remember { mutableStateOf(emptyList<String>() to emptyList<String>()) }
    LaunchedEffect(Unit) { owned = loadOwned() }
    val tm = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")
    val low = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    val wide = Modifier.fillMaxWidth()

    fun validate(): String? {
        if (username.isNotEmpty() && !Regex("^[A-Za-z0-9_]{4,16}$").matches(username)) return "Имя пользователя: 4–16 символов (буквы, цифры, _)"
        // обычный номер — 5–15 цифр, коллекционный +0... может быть короче (например +0000)
        val regularPhone = Regex("^\\+[1-9][0-9]{4,14}$")
        val collectiblePhone = Regex("^\\+0[0-9]{1,14}$")
        if (phone.isNotEmpty() && !(regularPhone.matches(phone) || collectiblePhone.matches(phone))) return "Номер: +79991234567 или коллекционный +0…"
        if (p.premium && days.isNotEmpty() && !(tm.matches(from) && tm.matches(to))) return "Время в формате ЧЧ:ММ"
        return null
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Изменить профиль") },
            navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } }
        )
    }) { pad ->
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (owned.first.isNotEmpty() || owned.second.isNotEmpty()) Card(shape = RoundedCornerShape(20.dp), colors = low, modifier = wide) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DiamondMark(16.dp, CollectibleColor)
                        Spacer(Modifier.width(6.dp))
                        Text("Мои коллекционные", style = MaterialTheme.typography.titleMedium)
                    }
                    if (owned.first.isNotEmpty()) {
                        Text("Имена", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            owned.first.forEach { n ->
                                FilterChip(selected = username.equals(n, true), onClick = { username = n }, label = { Text("@$n") })
                            }
                        }
                    }
                    if (owned.second.isNotEmpty()) {
                        Text("Номера", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            owned.second.forEach { n ->
                                FilterChip(selected = phone == n, onClick = { phone = n }, label = { Text(prettyPhone(n)) })
                            }
                        }
                    }
                    Text(
                        "Коллекционные имена уже видны в профиле в строке «также @…». Нажмите на имя, чтобы сделать его основным, затем «Сохранить»",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            OutlinedTextField(
                username, { username = it.take(16) }, wide, singleLine = true,
                label = { Text("Имя пользователя (4–16 символов)") },
                supportingText = {
                    Text(if (owned.first.any { it.equals(username, true) }) "Коллекционное имя ваше" else "Коллекционные имена — только у void_fworld")
                }
            )
            OutlinedTextField(
                about, { about = it.take(300) }, wide, minLines = 3,
                label = { Text("О себе") }, supportingText = { Text("${about.length}/300 · пустое поле удаляет описание") }
            )
            OutlinedTextField(
                phone, { phone = it.filter { c -> c.isDigit() || c == '+' }.take(16) }, wide, singleLine = true,
                label = { Text("Номер телефона") },
                supportingText = {
                    Text(
                        if (owned.second.contains(phone)) "Коллекционный номер ваш"
                        else if (phone.startsWith("+0")) "Номера +0 коллекционные: только у void_fworld"
                        else "Формат: +79991234567"
                    )
                }
            )
            Card(shape = RoundedCornerShape(20.dp), colors = low, modifier = wide) {
                ListItem(
                    overlineContent = { Text("День рождения") },
                    headlineContent = { Text(dateText(birthday) ?: "Не выбрано") },
                    leadingContent = { Icon(Icons.Outlined.Cake, null, tint = MaterialTheme.colorScheme.primary) },
                    trailingContent = if (birthday.isNotEmpty()) ({ IconButton(onClick = { birthday = "" }) { Icon(Icons.Outlined.Close, "Сбросить") } }) else null,
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable { dateDlg = true }
                )
            }

            if (p.premium) {
                OutlinedTextField(
                    address, { address = it.take(200) }, wide,
                    label = { Text("Адрес") }, leadingIcon = { Icon(Icons.Outlined.LocationOn, null) }
                )
                Card(shape = RoundedCornerShape(20.dp), colors = low, modifier = wide) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Часы работы", style = MaterialTheme.typography.titleMedium)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DAYS.forEachIndexed { i, d ->
                                val n = i + 1
                                FilterChip(
                                    selected = n in days, onClick = { days = if (n in days) days - n else days + n },
                                    label = { Text(d) }
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(from, { from = it.take(5) }, Modifier.weight(1f), singleLine = true, label = { Text("С") })
                            OutlinedTextField(to, { to = it.take(5) }, Modifier.weight(1f), singleLine = true, label = { Text("До") })
                        }
                        Text("Без выбранных дней график удаляется", style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else {
                Card(shape = RoundedCornerShape(20.dp), colors = low, modifier = wide) {
                    ListItem(
                        headlineContent = { Text("Адрес и часы работы") },
                        supportingContent = { Text("Доступно только с fPremium") },
                        leadingContent = { Icon(Icons.Filled.Lock, null, tint = MaterialTheme.colorScheme.primary) },
                        trailingContent = { FilledTonalButton(onClick = { onPage("premium") }) { Text("fPremium") } },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }

            Card(shape = RoundedCornerShape(20.dp), colors = low, modifier = wide) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Музыка", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(mt, { mt = it.take(60) }, wide, singleLine = true, label = { Text("Название композиции") })
                    OutlinedTextField(ma, { ma = it.take(60) }, wide, singleLine = true, label = { Text("Исполнитель") })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = pickMusic) {
                            Icon(Icons.Outlined.MusicNote, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                            Text(if (p.str("music_url") != null) "Заменить трек" else "Добавить трек")
                        }
                        if (p.str("music_url") != null) TextButton(onClick = {
                            sc.launch {
                                val b = JSONObject().put("music_url", JSONObject.NULL).put("music_title", JSONObject.NULL).put("music_artist", JSONObject.NULL)
                                Api.problem(Api.rest("PATCH", "profiles?id=eq.${Api.uid}", b, "return=minimal"))?.let { toast(ctx, it) }
                                mt = ""; ma = ""; onSaved()
                            }
                        }) { Text("Удалить") }
                    }
                }
            }

            Card(shape = RoundedCornerShape(20.dp), colors = low, modifier = wide) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Канал", style = MaterialTheme.typography.titleMedium)
                    if (ch != null) {
                        Text(ch.optString("title") + " · @" + ch.optString("slug"))
                        OutlinedButton(onClick = {
                            sc.launch {
                                Api.problem(Api.rest("DELETE", "channels?owner_id=eq.${Api.uid}", null, "return=minimal"))?.let { toast(ctx, it) }
                                onSaved()
                            }
                        }) { Text("Удалить канал") }
                    } else {
                        OutlinedTextField(
                            slug, { slug = it.lowercase().filter { c -> (c.isLetterOrDigit() && c.code < 128) || c == '_' }.take(32) },
                            wide, singleLine = true, label = { Text("Адрес канала (a-z, 0-9, _)") }
                        )
                        OutlinedTextField(ctitle, { ctitle = it.take(60) }, wide, singleLine = true, label = { Text("Название канала") })
                        Button(
                            enabled = slug.length >= 3 && ctitle.isNotBlank(),
                            onClick = {
                                sc.launch {
                                    val r = Api.rest("POST", "channels", JSONObject().put("owner_id", Api.uid).put("slug", slug).put("title", ctitle.trim()), "return=representation")
                                    val e = Api.problem(r)
                                    if (e != null) { toast(ctx, e); return@launch }
                                    val id = JSONArray(r.second).getJSONObject(0).getLong("id")
                                    val e2 = Api.problem(Api.rest("PATCH", "profiles?id=eq.${Api.uid}", JSONObject().put("channel_id", id), "return=minimal"))
                                    if (e2 != null) toast(ctx, e2) else onSaved()
                                }
                            }
                        ) { Text("Создать и привязать") }
                    }
                }
            }

            err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                enabled = !busy, modifier = Modifier.fillMaxWidth().height(56.dp),
                onClick = {
                    val v = validate()
                    if (v != null) { err = v; toast(ctx, v); return@Button }
                    err = null; busy = true
                    sc.launch {
                        fun nul(s: String): Any = if (s.isBlank()) JSONObject.NULL else s.trim()
                        val b1 = JSONObject().put("username", nul(username)).put("about", nul(about))
                            .put("music_title", nul(mt)).put("music_artist", nul(ma))
                        val e1 = Api.problem(Api.rest("PATCH", "profiles?id=eq.${Api.uid}", b1, "return=minimal"))
                        val b2 = JSONObject().put("phone", nul(phone)).put("birthday", nul(birthday))
                        if (p.premium) {
                            b2.put("address", nul(address))
                            b2.put("work_hours", if (days.isEmpty()) JSONObject.NULL else JSONObject().put("days", JSONArray(days.sorted())).put("from", from).put("to", to))
                        }
                        val e2 = if (e1 == null) Api.problem(Api.rest("PATCH", "profile_details?user_id=eq.${Api.uid}", b2, "return=minimal")) else null
                        busy = false
                        val e = e1 ?: e2
                        if (e == null) { onSaved(); onClose() } else { err = e; toast(ctx, e) }
                    }
                }
            ) { if (busy) LoadingIndicator(Modifier.size(34.dp)) else Text("Сохранить") }
            Spacer(Modifier.height(LocalDockSpace.current))
        }
    }

    if (dateDlg) {
        val ds = rememberDatePickerState(
            initialSelectedDateMillis = runCatching { LocalDate.parse(birthday).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()
        )
        DatePickerDialog(
            onDismissRequest = { dateDlg = false },
            confirmButton = {
                TextButton(onClick = {
                    ds.selectedDateMillis?.let { birthday = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }
                    dateDlg = false
                }) { Text("ОК") }
            },
            dismissButton = { TextButton(onClick = { dateDlg = false }) { Text("Отмена") } }
        ) { DatePicker(state = ds) }
    }
}
