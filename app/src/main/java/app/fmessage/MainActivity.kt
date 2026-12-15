@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.fmessage

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class Accent(val light: Long, val dark: Long, val cLight: Long, val cDark: Long)

val accents = linkedMapOf(
    "violet" to Accent(0xFF6750A4, 0xFFD0BCFF, 0xFFEADDFF, 0xFF4F378B),
    "blue" to Accent(0xFF1565C0, 0xFFA8C8FF, 0xFFD3E4FF, 0xFF004A77),
    "green" to Accent(0xFF2E7D32, 0xFF9FD89B, 0xFFBBF0B5, 0xFF1E5226),
    "orange" to Accent(0xFFB26A00, 0xFFFFB870, 0xFFFFDDBA, 0xFF6A3C00),
    "rose" to Accent(0xFFB0295F, 0xFFFFB0CC, 0xFFFFD9E3, 0xFF8E1047)
)

/** Пять вкладок дока: Чаты, Обзор, Игры, Профиль, Настройки. Подарки, Админ-панель, Плеер и Анимации — страницы. */
enum class Tab(val label: String, val on: ImageVector, val off: ImageVector) {
    Chats("Чаты", Icons.Filled.Chat, Icons.Outlined.Chat),
    Overview("Обзор", Icons.Filled.Explore, Icons.Outlined.Explore),
    Games("Игры", Icons.Filled.SportsEsports, Icons.Outlined.SportsEsports),
    Profile("Профиль", Icons.Filled.Person, Icons.Outlined.Person),
    Settings("Настройки", Icons.Filled.Settings, Icons.Outlined.Settings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Api.init(this)
        Prefs.init(this)
        Music.connect(this)
        openFrom(intent)
        enableEdgeToEdge()
        setContent { FTheme { App() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    override fun onStart() {
        super.onStart()
        AppState.visible = true
    }

    override fun onStop() {
        AppState.visible = false
        super.onStop()
    }

    /** Нажатие на уведомление; значение проверяется, так как activity доступна другим приложениям */
    private fun openFrom(i: Intent?) {
        val id = i?.getStringExtra("peer") ?: return
        i.removeExtra("peer")
        if (runCatching { java.util.UUID.fromString(id) }.isSuccess) NavRequest.peer = id
    }
}

@Composable
fun FTheme(content: @Composable () -> Unit) {
    val c = LocalContext.current
    val dark = appDark()
    val design = Prefs.design
    val own = Designs.scheme(design, dark)
    val base = when {
        own != null -> own
        Api.dynamic && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(c) else dynamicLightColorScheme(c)
        else -> {
            val a = accents[Api.accent] ?: accents.getValue("violet")
            if (dark) darkColorScheme(
                primary = Color(a.dark), onPrimary = Color(0xFF1C1B1F),
                primaryContainer = Color(a.cDark), onPrimaryContainer = Color(0xFFF2F2F2),
                secondaryContainer = Color(a.cDark), onSecondaryContainer = Color(0xFFF2F2F2)
            ) else lightColorScheme(
                primary = Color(a.light),
                primaryContainer = Color(a.cLight), onPrimaryContainer = Color(0xFF1C1B1F),
                secondaryContainer = Color(a.cLight), onSecondaryContainer = Color(0xFF1C1B1F)
            )
        }
    }
    val cs = if (own == null && dark && Prefs.amoled) base.copy(background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black)
    else base
    val family = remember(Prefs.font) { Fonts.family(c, Prefs.font) }
    val typo = remember(family) { Typography().withFamily(family) }
    val retro = design == "retro"
    // у Retro почти нулевые скругления (точный ноль ломает анимацию форм Material 3)
    val shapes = remember(design) { if (design == "retro") WinChrome.retroShapes() else Designs.shapes(design) }
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale * Prefs.textScale)) {
        if (retro) {
            // Retro: обычная тема без Material 3 Expressive, без волны при нажатии
            CompositionLocalProvider(LocalRippleConfiguration provides null) {
                MaterialTheme(colorScheme = cs, shapes = shapes, typography = typo, content = content)
            }
        } else {
            MaterialExpressiveTheme(colorScheme = cs, motionScheme = MotionScheme.expressive(), shapes = shapes, typography = typo, content = content)
        }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val sc = rememberCoroutineScope()
    var logged by remember { mutableStateOf(Api.token.isNotEmpty()) }
    var tab by remember { mutableStateOf(Tab.Chats) }
    var peer by remember { mutableStateOf<String?>(null) }
    var group by remember { mutableStateOf<Long?>(null) }
    var page by remember { mutableStateOf<String?>(null) }
    var viewUser by remember { mutableStateOf<String?>(null) }
    var isAdmin by remember { mutableStateOf(false) }
    val epoch = Api.accountEpoch
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { NotifyService.sync(ctx) }
    LaunchedEffect(logged, epoch) {
        if (logged) {
            isAdmin = false
            Api.registerDevice()
            if (Api.token.isEmpty()) return@LaunchedEffect
            NotifyService.sync(ctx)
            if (Prefs.notify && Build.VERSION.SDK_INT >= 33 &&
                ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            // Админ-панель только для void_fworld; права также проверяет сервер (is_admin())
            isAdmin = Api.nick == "void_fworld" && runCatching {
                Api.rows("profiles?id=eq.${Api.uid}&select=is_admin").getJSONObject(0).getBoolean("is_admin")
            }.getOrDefault(false)
            // от fPremium зависит лимит аккаунтов (3 или 4)
            Api.profile()?.let { Api.setPremium(it.premium) }
            while (true) {
                delay(15000)
                if (Api.revoked()) Api.logout()
            }
        } else isAdmin = false
    }
    // при смене аккаунта открытые экраны закрываются
    LaunchedEffect(epoch) { tab = Tab.Chats; peer = null; group = null; page = null; viewUser = null }
    // выход: по кнопке, при отзыве сеанса или удалении аккаунта (если остались другие аккаунты, активным становится следующий)
    LaunchedEffect(Api.sessionEnds) {
        if (logged && Api.token.isEmpty()) {
            logged = false; tab = Tab.Chats; peer = null; group = null; page = null; viewUser = null
            NotifyService.sync(ctx)
            Notifier.cancelAll(ctx)
        }
    }
    LaunchedEffect(NavRequest.peer, logged) {
        val r = NavRequest.peer
        if (r != null && logged) {
            peer = r; group = null; viewUser = null; page = null
            NavRequest.peer = null
        }
    }
    LaunchedEffect(Prefs.secure) {
        val w = (ctx as? Activity)?.window
        if (Prefs.secure) w?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else w?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    val design = Prefs.design
    val darkNow = appDark()
    val win = WinChrome.isWin(design)
    val retro = design == "retro"
    // цвет значков статус-бара: под синим заголовком XP и Retro светлые, под голубым стеклом Aero тёмные
    LaunchedEffect(design, darkNow) {
        val w = (ctx as? Activity)?.window
        if (w != null) {
            WindowCompat.getInsetsController(w, w.decorView).isAppearanceLightStatusBars = when (design) {
                "xp", "retro" -> false
                "aero" -> true
                else -> !darkNow
            }
        }
    }
    val body: @Composable () -> Unit = {
        Surface(Modifier.fillMaxSize(), color = if (design == "standard") MaterialTheme.colorScheme.background else Color.Transparent) {
            if (!logged) {
                AuthScreen { logged = true }
            } else {
                val p = peer
                val g = group
                val pg = page
                val vu = viewUser
                BackHandler(enabled = vu != null || p != null || g != null || pg != null) {
                    if (vu != null) viewUser = null else if (pg != null) page = null else if (g != null) group = null else peer = null
                }
                val route = when {
                    vu != null -> "user:$vu"
                    p != null -> "chat:$p"
                    g != null -> "group:$g"
                    pg != null -> "page:$pg"
                    else -> "home"
                }
                // key: после смены аккаунта все экраны создаются заново и загружают данные нового аккаунта
                key(epoch) {
                    // Хост эффектов (Sandevistan / Glitch) рисует импульс при смене экрана; назад — направление -1
                    FxHost(key = route, dir = if (route == "home") -1 else 1) {
                        AnimatedContent(
                            targetState = route,
                            transitionSpec = {
                                if (retro) EnterTransition.None togetherWith ExitTransition.None
                                else Fx.transition(Prefs.anim, if (targetState == "home") -1 else 1, true)
                            },
                            label = "root"
                        ) { k ->
                            when {
                                k.startsWith("user:") -> {
                                    val id = k.removePrefix("user:")
                                    OtherProfile(id, onBack = { viewUser = null }, onChat = { peer = id; viewUser = null })
                                }
                                k.startsWith("chat:") -> {
                                    val id = k.removePrefix("chat:")
                                    ChatScreen(id, onBack = { peer = null }, onProfile = { viewUser = id })
                                }
                                k.startsWith("group:") -> GroupChat(k.removePrefix("group:").toLong(), onBack = { group = null })
                                k == "page:gifts" -> GiftsPage { page = null }
                                k == "page:player" -> PlayerScreen { page = null }
                                k == "page:anim" -> AnimScreen { page = null }
                                k == "page:premium" -> FinanceHost("fPremium", { page = null }) { PremiumScreen { page = it } }
                                k == "page:stars" -> FinanceHost("fStars", { page = null }) { StarsScreen { page = it } }
                                k == "page:addaccount" -> AuthScreen(onBack = { page = null }) { Api.accountEpoch++ }
                                k == "page:admin" -> Scaffold(topBar = {
                                    TopAppBar(
                                        title = { Text("Админ-панель") },
                                        navigationIcon = { IconButton(onClick = { page = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } }
                                    )
                                }) { pad -> Box(Modifier.padding(pad).fillMaxSize()) { if (isAdmin) AdminScreen() } }
                                k.startsWith("page:") -> PageHost(k.removePrefix("page:")) { page = null }
                                else -> Home(
                                    tab = tab, isAdmin = isAdmin, onTab = { tab = it }, onOpen = { peer = it }, onGroup = { group = it },
                                    onPage = { page = it }, onLogout = { sc.launch { Api.signOut() } }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    if (win) {
        // Win XP / Aero / Retro: рамка окна и заголовок; статус-бар уже занят заголовком, поэтому экраны внутри его не добавляют
        Column(Modifier.fillMaxSize().background(WinChrome.frame(design))) {
            WinTitleBar(design)
            Box(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = WinChrome.frameWidth(design))
                    .background(Designs.background(design, darkNow)).consumeWindowInsets(WindowInsets.statusBars)
            ) { body() }
        }
    } else {
        // у не-Standard дизайнов экраны прозрачные, а фон рисует этот Box
        Box(Modifier.fillMaxSize().then(if (design != "standard") Modifier.background(Designs.background(design, darkNow)) else Modifier)) { body() }
    }
}

@Composable
fun Home(
    tab: Tab, isAdmin: Boolean, onTab: (Tab) -> Unit, onOpen: (String) -> Unit, onGroup: (Long) -> Unit,
    onPage: (String) -> Unit, onLogout: () -> Unit
) {
    val design = Prefs.design
    val win = WinChrome.isWin(design)
    val retro = design == "retro"
    // мини-плеер над доком занимает место внизу экрана, содержимое вкладок оставляет для него отступ
    val miniH = if (Music.active) 68.dp else 0.dp
    // у Win-дизайнов панель вкладок приклеена к низу и не перекрывает содержимое (мини-плеер там в колонке), зазор не нужен
    val dock = if (win) 0.dp else 96.dp + miniH
    // направление смены вкладки для эффектов: вправо (+1), если новая вкладка правее предыдущей
    val lastTab = remember { mutableIntStateOf(tab.ordinal) }
    val tabDir = if (tab.ordinal >= lastTab.intValue) 1 else -1
    SideEffect { lastTab.intValue = tab.ordinal }
    val body: @Composable (Modifier) -> Unit = { mod ->
        CompositionLocalProvider(LocalDockSpace provides dock) {
            FxHost(key = tab, dir = tabDir, modifier = mod) {
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        if (retro) EnterTransition.None togetherWith ExitTransition.None
                        else Fx.transition(Prefs.anim, if (targetState.ordinal >= initialState.ordinal) 1 else -1, false)
                    },
                    modifier = Modifier.fillMaxSize(),
                    label = "tabs"
                ) { t ->
                    when (t) {
                        Tab.Chats -> Column(Modifier.fillMaxSize()) {
                            GroupsStrip(onGroup)
                            // первым в списке всегда закреплён «Общий чат»
                            Box(Modifier.weight(1f)) { ChatsHome(onOpen, onGroup) }
                        }
                        Tab.Overview -> Box(Modifier.fillMaxSize().padding(bottom = dock)) { OverviewTab() }
                        Tab.Games -> Box(Modifier.fillMaxSize().padding(bottom = dock)) { GamesTab() }
                        Tab.Profile -> ProfileScreen(onPage) { onTab(Tab.Settings) }
                        Tab.Settings -> Column(Modifier.fillMaxSize().padding(bottom = dock)) {
                            AccountBar(onAdd = { onPage("addaccount") })
                            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AssistChip(
                                    onClick = { onPage("player") }, label = { Text("Музыкальный плеер") },
                                    leadingIcon = { Icon(Icons.Outlined.MusicNote, null, Modifier.size(18.dp)) }
                                )
                                AssistChip(
                                    onClick = { onPage("anim") }, label = { Text("Анимации") },
                                    leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp)) }
                                )
                            }
                            Box(Modifier.weight(1f)) { SettingsScreen(isAdmin, onPage, onLogout) }
                        }
                    }
                }
            }
        }
    }
    Scaffold { pad ->
        if (win) {
            Column(Modifier.fillMaxSize()) {
                body(Modifier.weight(1f).fillMaxWidth().padding(top = pad.calculateTopPadding()).consumeWindowInsets(pad))
                if (Music.active) MiniPlayer(onOpen = { onPage("player") }, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                WinTaskbar(design, tab, onTab)
            }
        } else {
            Box(Modifier.fillMaxSize()) {
                body(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad))
                if (Music.active) MiniPlayer(
                    onOpen = { onPage("player") },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(
                        start = 12.dp, end = 12.dp,
                        bottom = pad.calculateBottomPadding() + FloatingToolbarDefaults.ScreenOffset + 76.dp
                    )
                )
                HorizontalFloatingToolbar(
                    expanded = true,
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = pad.calculateBottomPadding() + FloatingToolbarDefaults.ScreenOffset)
                ) {
                    Tab.values().forEach { t ->
                        val sel = tab == t
                        ToggleButton(
                            checked = sel, onCheckedChange = { onTab(t) },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Icon(if (sel) t.on else t.off, contentDescription = t.label)
                            if (sel) {
                                Spacer(Modifier.width(6.dp))
                                Text(t.label, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}
