@file:OptIn(ExperimentalMaterial3Api::class)

package app.fmessage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime

/**
 * fStories (SQL v12): истории на 24 часа — текст и фото, реакции, ответы (личным сообщением),
 * просмотры, архив и аудитория (все / мои чаты / только я). Видео-историй пока нет.
 */
data class Story(
    val id: Long, val userId: String, val nick: String, val avatar: String?, val kind: String,
    val body: String?, val image: String?, val color: String, val audience: String, val createdAt: String
)

private const val STORY_COLS = "id,user_id,kind,body,image_url,color,audience,created_at,author:profiles!user_id(nick,avatar_url)"

private fun storyOf(o: JSONObject): Story {
    val au = o.optJSONObject("author")
    return Story(
        o.getLong("id"), o.getString("user_id"), au?.optString("nick") ?: "?",
        if (au == null || au.isNull("avatar_url")) null else au.getString("avatar_url"),
        o.getString("kind"), if (o.isNull("body")) null else o.getString("body"),
        if (o.isNull("image_url")) null else o.getString("image_url"),
        o.getString("color"), o.getString("audience"), o.getString("created_at")
    )
}

private suspend fun loadActiveStories(): List<Story>? = runCatching {
    val a = Api.rows("stories?expires_at=gt.${Instant.now()}&select=$STORY_COLS&order=id.asc&limit=200")
    List(a.length()) { storyOf(a.getJSONObject(it)) }
}.getOrNull()

private suspend fun loadArchive(): List<Story>? = runCatching {
    val a = Api.rows("stories?user_id=eq.${Api.uid}&expires_at=lt.${Instant.now()}&select=$STORY_COLS&order=id.desc&limit=100")
    List(a.length()) { storyOf(a.getJSONObject(it)) }
}.getOrNull()

private suspend fun loadSeen(): Set<Long> = runCatching {
    val a = Api.rows("story_views?viewer_id=eq.${Api.uid}&select=story_id&limit=1000")
    (0 until a.length()).map { a.getJSONObject(it).getLong("story_id") }.toSet()
}.getOrDefault(emptySet())

/** Сколько раз посмотрели каждую из моих историй */
private suspend fun loadViewCounts(): Map<Long, Int> = runCatching {
    val a = Api.rows("story_views?select=story_id,viewer_id&limit=1000")
    (0 until a.length()).map { a.getJSONObject(it) }
        .filter { it.getString("viewer_id") != Api.uid }
        .groupingBy { it.getLong("story_id") }.eachCount()
}.getOrDefault(emptyMap())

private val storyColors = linkedMapOf(
    "violet" to listOf(Color(0xFF6750A4), Color(0xFF9A82DB)),
    "blue" to listOf(Color(0xFF1565C0), Color(0xFF42A5F5)),
    "green" to listOf(Color(0xFF2E7D32), Color(0xFF66BB6A)),
    "orange" to listOf(Color(0xFFE65100), Color(0xFFFFB74D)),
    "rose" to listOf(Color(0xFFAD1457), Color(0xFFF48FB1))
)

private fun storyBrush(c: String): Brush = Brush.verticalGradient(storyColors[c] ?: storyColors.getValue("violet"))

private fun audienceName(a: String) = when (a) {
    "chats" -> "мои чаты"
    "only_me" -> "только я"
    else -> "все"
}

private fun ago(iso: String): String = runCatching {
    val m = Duration.between(OffsetDateTime.parse(iso).toInstant(), Instant.now()).toMinutes()
    if (m < 1) "только что" else if (m < 60) "$m мин" else if (m < 1440) "${m / 60} ч" else iso.take(10)
}.getOrDefault("")

/** Фото из галереи → JPEG до 1600 точек по большой стороне */
private fun readJpeg(ctx: Context, uri: Uri): ByteArray? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2400) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    if (bmp == null) null else {
        val scale = minOf(1f, 1600f / maxOf(bmp.width, bmp.height))
        val out = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
        val bos = ByteArrayOutputStream()
        out.compress(Bitmap.CompressFormat.JPEG, 85, bos)
        bos.toByteArray()
    }
} catch (e: Exception) { null }

@Composable
private fun SmallAvatar(url: String?, nick: String, size: Int) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) {
        if (url != null) AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Text(nick.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StoryRing(nick: String, avatar: String?, unseen: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.width(72.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(68.dp).border(3.dp, if (unseen) c.primary else c.outlineVariant, CircleShape).padding(5.dp),
            Alignment.Center
        ) { SmallAvatar(avatar, nick, 56) }
        Text(nick, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NewStoryButton(onClick: () -> Unit) {
    Column(Modifier.width(72.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(68.dp).padding(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            Alignment.Center
        ) { Icon(Icons.Outlined.Add, "Новая история", tint = MaterialTheme.colorScheme.onPrimaryContainer) }
        Text("История", style = MaterialTheme.typography.labelSmall)
    }
}

/** Окно на весь экран поверх приложения и дока */
@Composable
private fun FullScreen(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalDockSpace provides 0.dp) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainer) { content() }
        }
    }
}

/** Полоса историй над списком чатов; просмотр, создание и архив открываются прямо из «Чатов» */
@Composable
fun StoriesStrip() {
    var stories by remember { mutableStateOf<List<Story>>(emptyList()) }
    var seen by remember { mutableStateOf(setOf<Long>()) }
    var tick by remember { mutableIntStateOf(0) }
    var viewer by remember { mutableStateOf<List<Story>?>(null) }
    var startAt by remember { mutableIntStateOf(0) }
    var create by remember { mutableStateOf(false) }
    var archive by remember { mutableStateOf(false) }
    LaunchedEffect(tick) {
        while (true) {
            loadActiveStories()?.let { stories = it }
            seen = loadSeen()
            delay(30000)
        }
    }
    val mine = stories.filter { it.userId == Api.uid }
    val others = stories.filter { it.userId != Api.uid }.groupBy { it.userId }.values.toList()
        .sortedBy { g -> g.all { it.id in seen } }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        NewStoryButton { create = true }
        if (mine.isNotEmpty()) StoryRing("Вы", mine.first().avatar, false) { viewer = mine; startAt = 0 }
        others.forEach { g ->
            StoryRing(g.first().nick, g.first().avatar, g.any { it.id !in seen }) {
                viewer = g
                startAt = g.indexOfFirst { it.id !in seen }.coerceAtLeast(0)
            }
        }
        Column(Modifier.width(72.dp).clickable { archive = true }, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(68.dp).padding(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), Alignment.Center) {
                Icon(Icons.Outlined.History, "Архив историй")
            }
            Text("Архив", style = MaterialTheme.typography.labelSmall)
        }
    }
    if (archive) FullScreen({ archive = false }) {
        StoryArchive(onBack = { archive = false }, onOpen = { list, i -> viewer = list; startAt = i })
    }
    val vw = viewer
    if (vw != null) FullScreen({ viewer = null; tick++ }) {
        StoryViewer(vw, startAt, onClose = { viewer = null; tick++ })
    }
    if (create) CreateStoryDialog(onDismiss = { create = false }, onDone = { create = false; tick++ })
}

/** Прежняя вкладка «Обзор» (из дока убрана, истории теперь в «Чатах») */
@Composable
fun StoriesOverview() {
    var stories by remember { mutableStateOf<List<Story>?>(null) }
    var seen by remember { mutableStateOf(setOf<Long>()) }
    var counts by remember { mutableStateOf(mapOf<Long, Int>()) }
    var tick by remember { mutableIntStateOf(0) }
    var viewer by remember { mutableStateOf<List<Story>?>(null) }
    var startAt by remember { mutableIntStateOf(0) }
    var create by remember { mutableStateOf(false) }
    var archive by remember { mutableStateOf(false) }
    LaunchedEffect(tick) {
        val l = loadActiveStories()
        if (l != null) stories = l else if (stories == null) stories = emptyList()
        seen = loadSeen()
        counts = loadViewCounts()
    }
    BackHandler(enabled = viewer != null || archive) {
        if (viewer != null) { viewer = null; tick++ } else archive = false
    }
    val vw = viewer
    if (vw != null) {
        StoryViewer(vw, startAt, onClose = { viewer = null; tick++ })
    } else if (archive) {
        StoryArchive(onBack = { archive = false }, onOpen = { list, i -> viewer = list; startAt = i })
    } else {
        val l = stories
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HeroCard(Icons.Outlined.Explore, "Обзор", "Истории на 24 часа")
            if (l == null) CircularProgressIndicator() else {
                val mine = l.filter { it.userId == Api.uid }
                val others = l.filter { it.userId != Api.uid }.groupBy { it.userId }.values.toList()
                    .sortedBy { g -> g.all { it.id in seen } }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NewStoryButton { create = true }
                    if (mine.isNotEmpty()) StoryRing("Вы", mine.first().avatar, false) { viewer = mine; startAt = 0 }
                    others.forEach { g ->
                        StoryRing(g.first().nick, g.first().avatar, g.any { it.id !in seen }) {
                            viewer = g
                            startAt = g.indexOfFirst { it.id !in seen }.coerceAtLeast(0)
                        }
                    }
                }
                if (l.isEmpty()) Text("Пока нет историй. Опубликуйте первую!", color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (mine.isNotEmpty()) Section("Мои истории") {
                    mine.forEachIndexed { i, s ->
                        ListItem(
                            headlineContent = { Text(if (s.kind == "text") s.body.orEmpty() else "Фото", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text(ago(s.createdAt) + " · просмотров: " + (counts[s.id] ?: 0) + " · " + audienceName(s.audience)) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier.clickable { viewer = mine; startAt = i }
                        )
                    }
                }
                Section("Архив") {
                    NavRow(Icons.Outlined.History, "Прошедшие истории", "Ваши истории старше 24 часов") { archive = true }
                }
            }
            Spacer(Modifier.height(LocalDockSpace.current))
        }
    }
    if (create) CreateStoryDialog(onDismiss = { create = false }, onDone = { create = false; tick++ })
}

@Composable
private fun StoryArchive(onBack: () -> Unit, onOpen: (List<Story>, Int) -> Unit) {
    var list by remember { mutableStateOf<List<Story>?>(null) }
    LaunchedEffect(Unit) { list = loadArchive() ?: emptyList() }
    Scaffold(containerColor = Color.Transparent, topBar = {
        TopAppBar(
            title = { Text("Архив историй") },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } }
        )
    }) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val l = list
            if (l == null) CircularProgressIndicator()
            else if (l.isEmpty()) Text("Архив пуст", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else Section("Истории") {
                l.forEachIndexed { i, s ->
                    ListItem(
                        headlineContent = { Text(if (s.kind == "text") s.body.orEmpty() else "Фото", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(s.createdAt.take(10) + " · " + audienceName(s.audience)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { onOpen(l, i) }
                    )
                }
            }
        }
    }
}

@Composable
private fun StoryViewer(list: List<Story>, start: Int, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val sc = rememberCoroutineScope()
    var idx by remember { mutableIntStateOf(start.coerceIn(0, list.lastIndex)) }
    var text by remember(idx) { mutableStateOf("") }
    var reacted by remember(idx) { mutableStateOf<String?>(null) }
    var viewsDlg by remember { mutableStateOf(false) }
    val s = list[idx]
    val mine = s.userId == Api.uid
    val noRipple = remember { MutableInteractionSource() }
    LaunchedEffect(idx) {
        if (!mine) Api.rest("POST", "rpc/story_view", JSONObject().put("p_story", s.id))
    }
    // автопереход через 5 секунд; пока пишется ответ или открыты просмотры — пауза
    LaunchedEffect(idx, text.isEmpty(), viewsDlg) {
        if (text.isEmpty() && !viewsDlg) {
            delay(5000)
            if (idx < list.lastIndex) idx++ else onClose()
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (s.kind == "photo") AsyncImage(model = s.image, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        else Box(Modifier.fillMaxSize().background(storyBrush(s.color)), Alignment.Center) {
            Text(
                s.body.orEmpty(), color = Color.White, style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp)
            )
        }
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight().clickable(interactionSource = noRipple, indication = null) { if (idx > 0) idx-- })
            Box(Modifier.weight(1f).fillMaxHeight().clickable(interactionSource = noRipple, indication = null) {
                if (idx < list.lastIndex) idx++ else onClose()
            })
        }
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                list.indices.forEach { i ->
                    Box(
                        Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp))
                            .background(Color.White.copy(alpha = if (i <= idx) 1f else 0.35f))
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SmallAvatar(s.avatar, s.nick, 36)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("@" + s.nick, color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text(ago(s.createdAt), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
                }
                if (mine) IconButton(onClick = {
                    sc.launch {
                        Api.rest("DELETE", "stories?id=eq.${s.id}", null, "return=minimal")
                        onClose()
                    }
                }) { Icon(Icons.Outlined.Delete, "Удалить", tint = Color.White) }
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Закрыть", tint = Color.White) }
            }
        }
        // нижняя панель поднята на высоту дока, иначе плавающий док перекрывает реакции и поле ответа
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = LocalDockSpace.current)
                .navigationBarsPadding().imePadding().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (mine) {
                FilledTonalButton(onClick = { viewsDlg = true }) { Text("Просмотры и реакции") }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    listOf("👍", "🔥", "😂", "😮", "😍").forEach { e ->
                        Text(
                            e, fontSize = 28.sp,
                            modifier = Modifier.clip(CircleShape)
                                .background(if (reacted == e) Color.White.copy(alpha = 0.3f) else Color.Transparent)
                                .clickable {
                                    reacted = e
                                    sc.launch {
                                        val er = Api.problem(Api.rest("POST", "rpc/story_react", JSONObject().put("p_story", s.id).put("p_emoji", e)))
                                        if (er != null) toast(ctx, er)
                                    }
                                }.padding(8.dp)
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.Black.copy(alpha = 0.5f)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = text, onValueChange = { text = it.take(300) },
                        textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(Color.White),
                        modifier = Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 12.dp),
                        decorationBox = { inner ->
                            Box {
                                if (text.isEmpty()) Text("Ответить…", color = Color.White.copy(alpha = 0.6f))
                                inner()
                            }
                        }
                    )
                    IconButton(enabled = text.isNotBlank(), onClick = {
                        val t = text.trim()
                        text = ""
                        sc.launch {
                            val ok = Api.send(s.userId, "Ответ на историю: $t")
                            toast(ctx, if (ok) "Ответ отправлен" else "Не удалось отправить")
                        }
                    }) { Icon(Icons.AutoMirrored.Filled.Send, "Отправить", tint = Color.White) }
                }
            }
        }
    }
    if (viewsDlg) StoryViewsDialog(s.id) { viewsDlg = false }
}

@Composable
private fun StoryViewsDialog(id: Long, onDismiss: () -> Unit) {
    var rows by remember { mutableStateOf<List<Pair<String, String?>>?>(null) }
    LaunchedEffect(id) {
        rows = runCatching {
            val v = Api.rows("story_views?story_id=eq.$id&select=viewer_id,viewer:profiles!viewer_id(nick)&order=viewed_at.desc&limit=200")
            val r = Api.rows("story_reactions?story_id=eq.$id&select=user_id,emoji")
            val em = (0 until r.length()).associate { r.getJSONObject(it).getString("user_id") to r.getJSONObject(it).getString("emoji") }
            List(v.length()) {
                val o = v.getJSONObject(it)
                (o.optJSONObject("viewer")?.optString("nick") ?: "?") to em[o.getString("viewer_id")]
            }
        }.getOrDefault(emptyList())
    }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Просмотры") },
        text = {
            val r = rows
            if (r == null) CircularProgressIndicator()
            else if (r.isEmpty()) Text("Пока никто не смотрел")
            else Column(Modifier.verticalScroll(rememberScrollState())) {
                r.forEach { (n, e) ->
                    ListItem(
                        headlineContent = { Text("@$n") },
                        trailingContent = { if (e != null) Text(e) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } }
    )
}

@Composable
private fun CreateStoryDialog(onDismiss: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val sc = rememberCoroutineScope()
    var kind by remember { mutableStateOf("text") }
    var text by remember { mutableStateOf("") }
    var color by remember { mutableStateOf("violet") }
    var audience by remember { mutableStateOf("everyone") }
    var bytes by remember { mutableStateOf<ByteArray?>(null) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) sc.launch {
            val b = withContext(Dispatchers.IO) { readJpeg(ctx, uri) }
            if (b == null) err = "Не удалось прочитать фото" else { bytes = b; err = "" }
        }
    }
    val ready = (kind == "text" && text.isNotBlank()) || (kind == "photo" && bytes != null)
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Новая история") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = kind == "text", onClick = { kind = "text" }, label = { Text("Текст") })
                    FilterChip(selected = kind == "photo", onClick = { kind = "photo" }, label = { Text("Фото") })
                }
                if (kind == "text") {
                    OutlinedTextField(text, { text = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("Текст истории") }, minLines = 3)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        storyColors.keys.forEach { k ->
                            Box(
                                Modifier.size(32.dp).clip(CircleShape).background(storyBrush(k))
                                    .border(if (color == k) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                    .clickable { color = k }
                            )
                        }
                    }
                } else {
                    OutlinedButton(onClick = { pick.launch("image/*") }) { Text(if (bytes == null) "Выбрать фото" else "Выбрать другое фото") }
                    bytes?.let { Text("Фото выбрано (${it.size / 1024} КБ)") }
                }
                Text("Кто видит", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("everyone", "chats", "only_me").forEach { a ->
                        FilterChip(selected = audience == a, onClick = { audience = a }, label = { Text(audienceName(a).replaceFirstChar { it.uppercase() }) })
                    }
                }
                if (err.isNotEmpty()) Text(err, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && ready, onClick = {
                busy = true; err = ""
                sc.launch {
                    val data = bytes
                    val url = if (kind == "photo" && data != null) Api.upload("story-${System.currentTimeMillis()}.jpg", data, "image/jpeg") else null
                    if (kind == "photo" && url == null) {
                        err = "Не удалось загрузить фото"; busy = false
                        return@launch
                    }
                    val body = JSONObject().put("p_kind", kind)
                        .put("p_body", if (kind == "text") text.trim() else JSONObject.NULL)
                        .put("p_image", url ?: JSONObject.NULL)
                        .put("p_color", color).put("p_audience", audience)
                    val e = Api.problem(Api.rest("POST", "rpc/story_create", body))
                    busy = false
                    if (e == null) { toast(ctx, "История опубликована"); onDone() } else err = e
                }
            }) { Text("Опубликовать") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}
