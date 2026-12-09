@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.fmessage

import android.Manifest
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player as M3Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Трек для плеера. id — уникальный ключ (у музыки профиля — её URL, у локальной — content-URI). */
data class Track(
    val id: String, val title: String, val artist: String, val uri: String,
    val art: String? = null, val source: String = "", val owner: String? = null
)

/**
 * Клиентская сторона плеера. Сам проигрыватель живёт в PlaybackService (переживает закрытие приложения),
 * здесь — MediaController и состояние для Compose.
 */
object Music {
    private var ctl: MediaController? = null
    private var connecting = false
    private val pending = ArrayDeque<(MediaController) -> Unit>()

    var wantPlay by mutableStateOf(false)
    var currentId by mutableStateOf<String?>(null)
    var title by mutableStateOf("")
    var artist by mutableStateOf("")
    var art by mutableStateOf<String?>(null)
    var durationMs by mutableLongStateOf(0L)
    var shuffle by mutableStateOf(false)
    var repeat by mutableIntStateOf(0)
    var index by mutableIntStateOf(-1)
    var queue by mutableStateOf<List<Track>>(emptyList())

    /** Если true, приложение открывает плеер (например, нажатие на музыку в профиле — любого, своём или чужом) и само сбрасывает его */
    var openRequest by mutableStateOf(false)

    /** в очереди есть трек (мини-плеер показывается) */
    val active: Boolean get() = currentId != null

    private val listener = object : M3Player.Listener {
        override fun onEvents(player: M3Player, events: M3Player.Events) { sync(player) }
    }

    private fun toTrack(m: MediaItem) = Track(
        m.mediaId, m.mediaMetadata.title?.toString().orEmpty(), m.mediaMetadata.artist?.toString().orEmpty(),
        m.localConfiguration?.uri?.toString().orEmpty(), m.mediaMetadata.artworkUri?.toString()
    )

    private fun Track.toItem(): MediaItem = MediaItem.Builder()
        .setMediaId(id).setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist.ifEmpty { owner?.let { "@$it" } ?: "" })
                .setArtworkUri(art?.let { Uri.parse(it) })
                .build()
        ).build()

    private fun sync(p: M3Player) {
        val item = p.currentMediaItem
        currentId = item?.mediaId?.takeIf { it.isNotEmpty() }
        title = item?.mediaMetadata?.title?.toString().orEmpty()
        artist = item?.mediaMetadata?.artist?.toString().orEmpty()
        art = item?.mediaMetadata?.artworkUri?.toString()
        val d = p.duration
        durationMs = if (d == C.TIME_UNSET || d < 0) 0L else d
        wantPlay = p.playWhenReady && p.playbackState != M3Player.STATE_ENDED && p.playbackState != M3Player.STATE_IDLE
        shuffle = p.shuffleModeEnabled
        repeat = p.repeatMode
        index = p.currentMediaItemIndex
        queue = List(p.mediaItemCount) { toTrack(p.getMediaItemAt(it)) }
    }

    /** Подключается к сервису (можно вызывать много раз) */
    fun connect(ctx: Context) {
        if (ctl != null || connecting) return
        connecting = true
        val app = ctx.applicationContext
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val f = MediaController.Builder(app, token).buildAsync()
        f.addListener({
            connecting = false
            val c = runCatching { f.get() }.getOrNull()
            if (c == null) return@addListener
            c.addListener(listener)
            ctl = c
            sync(c)
            while (pending.isNotEmpty()) pending.removeFirst()(c)
        }, ContextCompat.getMainExecutor(app))
    }

    private fun run(ctx: Context, block: (MediaController) -> Unit) {
        val c = ctl
        if (c != null) block(c) else {
            pending.addLast(block)
            connect(ctx)
        }
    }

    /** Запускает очередь. Длинные списки обрезаются до 300 треков начиная с выбранного. */
    fun play(ctx: Context, tracks: List<Track>, start: Int, shuffleOn: Boolean = false) {
        if (tracks.isEmpty()) return
        val big = tracks.size > 300
        val list = if (big) tracks.drop(start).take(300) else tracks
        val s = if (big) 0 else start.coerceIn(0, tracks.lastIndex)
        run(ctx) { c ->
            c.setMediaItems(list.map { it.toItem() }, s, 0L)
            c.shuffleModeEnabled = shuffleOn
            c.prepare()
            c.play()
        }
    }

    fun toggle() {
        val c = ctl ?: return
        if (c.playbackState == M3Player.STATE_ENDED) { c.seekTo(0L); c.play() }
        else if (c.playWhenReady) c.pause()
        else { if (c.playbackState == M3Player.STATE_IDLE) c.prepare(); c.play() }
    }

    fun next() { ctl?.seekToNextMediaItem() }
    fun prev() { ctl?.seekToPreviousMediaItem() }
    fun seek(ms: Long) { ctl?.seekTo(ms) }
    fun jump(i: Int) { ctl?.let { it.seekToDefaultPosition(i); it.play() } }
    fun toggleShuffle() { ctl?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
    fun cycleRepeat() {
        ctl?.let {
            it.repeatMode = when (it.repeatMode) {
                M3Player.REPEAT_MODE_OFF -> M3Player.REPEAT_MODE_ALL
                M3Player.REPEAT_MODE_ALL -> M3Player.REPEAT_MODE_ONE
                else -> M3Player.REPEAT_MODE_OFF
            }
        }
    }
    fun stop() { ctl?.let { it.stop(); it.clearMediaItems() } }
    fun position(): Long = ctl?.currentPosition?.coerceAtLeast(0L) ?: 0L

    fun audioPermission(): String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    /** Музыка на телефоне (MediaStore); нужно разрешение на чтение аудио */
    suspend fun loadLocal(ctx: Context): List<Track> = withContext(Dispatchers.IO) {
        runCatching {
            val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val cols = arrayOf(
                MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM_ID
            )
            val sel = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 20000"
            val out = ArrayList<Track>()
            ctx.contentResolver.query(base, cols, sel, null, "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC")?.use { c ->
                val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val iTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val iArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val iAlbum = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val artBase = Uri.parse("content://media/external/audio/albumart")
                while (c.moveToNext()) {
                    val uri = ContentUris.withAppendedId(base, c.getLong(iId)).toString()
                    val artist = c.getString(iArtist).orEmpty().let { if (it == "<unknown>") "" else it }
                    val art = ContentUris.withAppendedId(artBase, c.getLong(iAlbum)).toString()
                    out.add(Track(uri, c.getString(iTitle).orEmpty().ifEmpty { "Без названия" }, artist, uri, art, "local"))
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    /** Музыка из профилей пользователей (поле music_url) — по одному треку на профиль */
    suspend fun loadProfiles(): List<Track> = runCatching {
        val a = Api.rows("profiles?music_url=not.is.null&select=id,nick,avatar_url,music_url,music_title,music_artist&order=nick&limit=200")
        List(a.length()) {
            val o = a.getJSONObject(it)
            val url = o.getString("music_url")
            Track(
                url,
                if (o.isNull("music_title")) "Без названия" else o.getString("music_title"),
                if (o.isNull("music_artist")) "" else o.getString("music_artist"),
                url, if (o.isNull("avatar_url")) null else o.getString("avatar_url"), "profile", o.getString("nick")
            )
        }
    }.getOrDefault(emptyList())
}

private fun mmss(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
private fun Artwork(url: String?, size: Dp, corner: Dp = 12.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.primaryContainer),
        Alignment.Center
    ) {
        Icon(Icons.Outlined.MusicNote, null, Modifier.size(size / 2), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        if (url != null) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** Положение в треке: обновляется пока играет музыка */
@Composable
private fun rememberPosition(everyMs: Long): State<Long> {
    val pos = remember { mutableLongStateOf(0L) }
    LaunchedEffect(Music.currentId, Music.wantPlay) {
        pos.longValue = Music.position()
        while (Music.wantPlay) { delay(everyMs); pos.longValue = Music.position() }
    }
    return pos
}

/**
 * Мини-плеер: плавающая карточка над доком, пока есть трек в очереди. Внизу — волнистая (плавающая) линейная
 * полоска прогресса Material 3 Expressive. Нажатие на карточку открывает полный плеер.
 */
@Composable
fun MiniPlayer(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val pos by rememberPosition(500)
    val frac = if (Music.durationMs > 0) (pos.toFloat() / Music.durationMs).coerceIn(0f, 1f) else 0f
    Surface(
        onClick = onOpen, shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 8.dp, modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(bottom = 8.dp)) {
            Row(Modifier.padding(start = 10.dp, end = 4.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(Music.art, 44.dp, 14.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(Music.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        Music.artist.ifEmpty { "Исполнитель не указан" }, style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { Music.prev() }) { Icon(Icons.Filled.SkipPrevious, "Предыдущий") }
                FilledIconButton(onClick = { Music.toggle() }) {
                    Icon(if (Music.wantPlay) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (Music.wantPlay) "Пауза" else "Играть")
                }
                IconButton(onClick = { Music.next() }) { Icon(Icons.Filled.SkipNext, "Следующий") }
            }
            LinearWavyProgressIndicator(
                progress = { frac },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }
    }
}

/**
 * Полный плеер Material 3: вкладки «Играет», «Телефон» (музыка из памяти телефона) и «Профили» (музыка пользователей).
 * На библиотечных вкладках внизу остаётся мини-плеер, чтобы управлять музыкой без перехода.
 */
@Composable
fun PlayerScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var section by remember { mutableIntStateOf(if (Music.active) 0 else 1) }
    LaunchedEffect(Unit) { Music.connect(ctx) }
    // без разрешения на уведомления панель управления музыкой в шторке не появится (сама музыка играть будет)
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notif.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    Scaffold(containerColor = Color.Transparent, topBar = {
        CenterAlignedTopAppBar(
            title = { Text("Плеер") },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } }
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            PrimaryTabRow(selectedTabIndex = section, containerColor = Color.Transparent) {
                Tab(
                    selected = section == 0, onClick = { section = 0 }, text = { Text("Играет") },
                    icon = { Icon(Icons.Outlined.GraphicEq, null) }
                )
                Tab(
                    selected = section == 1, onClick = { section = 1 }, text = { Text("Телефон") },
                    icon = { Icon(Icons.Outlined.PhoneAndroid, null) }
                )
                Tab(
                    selected = section == 2, onClick = { section = 2 }, text = { Text("Профили") },
                    icon = { Icon(Icons.Outlined.People, null) }
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (section) {
                    0 -> NowPlaying()
                    1 -> PhoneTab()
                    else -> ProfilesTab()
                }
            }
            if (section != 0 && Music.active) MiniPlayer(onOpen = { section = 0 }, modifier = Modifier.padding(12.dp))
        }
    }
}

@Composable
private fun NowPlaying() {
    val pos by rememberPosition(400)
    var drag by remember { mutableStateOf<Float?>(null) }
    val playing = Music.wantPlay
    // обложка «дышит»: при паузе уменьшается, при воспроизведении растёт
    val artScale by animateFloatAsState(if (playing) 1f else 0.88f, label = "art")
    // кнопка «Играть» меняет форму: круг на паузе, закруглённый квадрат при воспроизведении
    val playCorner by animateDpAsState(if (playing) 28.dp else 42.dp, label = "playShape")
    if (!Music.active) {
        Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
            Text(
                "Ничего не играет. Выберите трек на вкладке «Телефон» или «Профили».",
                textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }
    val dur = Music.durationMs.coerceAtLeast(1L)
    val shown = (drag ?: pos.toFloat()).coerceIn(0f, dur.toFloat())
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f), Color.Transparent))
        )
    ) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(16.dp))
                    Surface(
                        shape = RoundedCornerShape(40.dp), shadowElevation = 12.dp,
                        modifier = Modifier.graphicsLayer { scaleX = artScale; scaleY = artScale }
                    ) { Artwork(Music.art, 280.dp, 40.dp) }
                    Spacer(Modifier.height(24.dp))
                    Text(
                        Music.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
                    )
                    Text(
                        Music.artist.ifEmpty { "Исполнитель не указан" }, style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(16.dp))
                    // волнистая линейная полоска + прозрачный ползунок поверх неё для перемотки
                    Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
                        LinearWavyProgressIndicator(
                            progress = { shown / dur.toFloat() },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp)
                        )
                        Slider(
                            value = shown, onValueChange = { drag = it },
                            onValueChangeFinished = { drag?.let { Music.seek(it.toLong()) }; drag = null },
                            valueRange = 0f..dur.toFloat(), enabled = Music.durationMs > 0,
                            colors = SliderDefaults.colors(
                                activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent,
                                disabledActiveTrackColor = Color.Transparent, disabledInactiveTrackColor = Color.Transparent
                            )
                        )
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
                        Text(mmss(shown.toLong()), style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.weight(1f))
                        Text(mmss(Music.durationMs), style = MaterialTheme.typography.labelMedium)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalIconToggleButton(checked = Music.shuffle, onCheckedChange = { Music.toggleShuffle() }) {
                            Icon(Icons.Filled.Shuffle, "Вперемешку")
                        }
                        FilledTonalIconButton(onClick = { Music.prev() }, modifier = Modifier.size(60.dp), shape = RoundedCornerShape(22.dp)) {
                            Icon(Icons.Filled.SkipPrevious, "Предыдущий", Modifier.size(32.dp))
                        }
                        FilledIconButton(onClick = { Music.toggle() }, modifier = Modifier.size(84.dp), shape = RoundedCornerShape(playCorner)) {
                            Icon(
                                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                if (playing) "Пауза" else "Играть", Modifier.size(44.dp)
                            )
                        }
                        FilledTonalIconButton(onClick = { Music.next() }, modifier = Modifier.size(60.dp), shape = RoundedCornerShape(22.dp)) {
                            Icon(Icons.Filled.SkipNext, "Следующий", Modifier.size(32.dp))
                        }
                        FilledTonalIconToggleButton(checked = Music.repeat != M3Player.REPEAT_MODE_OFF, onCheckedChange = { Music.cycleRepeat() }) {
                            Icon(if (Music.repeat == M3Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat, "Повтор")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { Music.stop() }) { Text("Остановить и очистить очередь") }
                    Spacer(Modifier.height(8.dp))
                    Text("Очередь · ${Music.queue.size}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
                }
            }
            itemsIndexed(Music.queue) { i, t ->
                val cur = i == Music.index
                ListItem(
                    headlineContent = { Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (cur) FontWeight.Bold else null) },
                    supportingContent = { Text(t.artist.ifEmpty { "—" }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingContent = { Artwork(t.art, 44.dp) },
                    colors = ListItemDefaults.colors(containerColor = if (cur) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent),
                    modifier = Modifier.clickable { Music.jump(i) }
                )
            }
        }
    }
}

@Composable
private fun PhoneTab() {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(ctx.checkSelfPermission(Music.audioPermission()) == PackageManager.PERMISSION_GRANTED) }
    val req = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var tracks by remember { mutableStateOf<List<Track>?>(null) }
    LaunchedEffect(granted) { if (granted) tracks = Music.loadLocal(ctx) }
    if (!granted) {
        Column(
            Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Outlined.PhoneAndroid, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(12.dp))
            Text("Нужен доступ к музыке на телефоне", textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { req.launch(Music.audioPermission()) }) { Text("Разрешить") }
        }
    } else TrackList(tracks, "На телефоне не найдено музыки")
}

@Composable
private fun ProfilesTab() {
    var tracks by remember { mutableStateOf<List<Track>?>(null) }
    LaunchedEffect(Unit) { tracks = Music.loadProfiles() }
    TrackList(tracks, "В профилях пока нет музыки. Добавить свою можно в «Профиль → Изменить»")
}

@Composable
private fun TrackList(all: List<Track>?, emptyText: String) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    if (all == null) {
        Loading(Modifier.fillMaxSize())
        return
    }
    val list = remember(all, q) {
        if (q.isBlank()) all else all.filter {
            it.title.contains(q, true) || it.artist.contains(q, true) || (it.owner?.contains(q, true) == true)
        }
    }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), singleLine = true,
            shape = RoundedCornerShape(28.dp),
            placeholder = { Text("Поиск") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }
        )
        if (list.isNotEmpty()) Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { Music.play(ctx, list, 0, false) }) {
                Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Играть всё")
            }
            FilledTonalButton(onClick = { Music.play(ctx, list, list.indices.random(), true) }) {
                Icon(Icons.Filled.Shuffle, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Вперемешку")
            }
        }
        if (list.isEmpty()) Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) {
            Text(emptyText, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
            itemsIndexed(list, key = { _, t -> t.id }) { i, t ->
                val cur = Music.currentId == t.id
                ListItem(
                    headlineContent = { Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (cur) FontWeight.Bold else null) },
                    supportingContent = {
                        Text(
                            listOfNotNull(t.artist.ifEmpty { null }, t.owner?.let { "@$it" }).joinToString(" · ").ifEmpty { "—" },
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingContent = { Artwork(t.art, 48.dp, if (t.source == "profile") 24.dp else 12.dp) },
                    trailingContent = {
                        if (cur) Icon(
                            if (Music.wantPlay) Icons.Filled.Pause else Icons.Filled.PlayArrow, null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = if (cur) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent),
                    modifier = Modifier.clickable { if (cur) Music.toggle() else Music.play(ctx, list, i, false) }
                )
            }
        }
    }
}
