@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.fmessage

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

class Accent(val light: Long, val dark: Long, val cLight: Long, val cDark: Long)

val accents = linkedMapOf(
    "violet" to Accent(0xFF6750A4, 0xFFD0BCFF, 0xFFEADDFF, 0xFF4F378B),
    "blue" to Accent(0xFF1565C0, 0xFFA8C8FF, 0xFFD3E4FF, 0xFF004A77),
    "green" to Accent(0xFF2E7D32, 0xFF9FD89B, 0xFFBBF0B5, 0xFF1E5226),
    "orange" to Accent(0xFFB26A00, 0xFFFFB870, 0xFFFFDDBA, 0xFF6A3C00),
    "rose" to Accent(0xFFB0295F, 0xFFFFB0CC, 0xFFFFD9E3, 0xFF8E1047)
)

enum class Tab(val label: String, val on: ImageVector, val off: ImageVector) {
    Chats("Чаты", Icons.Filled.Chat, Icons.Outlined.Chat),
    Profile("Профиль", Icons.Filled.Person, Icons.Outlined.Person),
    Settings("Настройки", Icons.Filled.Settings, Icons.Outlined.Settings),
    Admin("Админ", Icons.Filled.AdminPanelSettings, Icons.Outlined.AdminPanelSettings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Api.init(this)
        enableEdgeToEdge()
        setContent { FTheme { App() } }
    }
}

@Composable
fun FTheme(content: @Composable () -> Unit) {
    val c = LocalContext.current
    val dark = when (Api.theme) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val cs = when {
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
    MaterialExpressiveTheme(colorScheme = cs, motionScheme = MotionScheme.expressive(), content = content)
}

@Composable
fun App() {
    var logged by remember { mutableStateOf(Api.token.isNotEmpty()) }
    var tab by remember { mutableStateOf(Tab.Chats) }
    var peer by remember { mutableStateOf<String?>(null) }
    var page by remember { mutableStateOf<String?>(null) }
    var viewUser by remember { mutableStateOf<String?>(null) }
    var isAdmin by remember { mutableStateOf(false) }
    LaunchedEffect(logged) {
        if (logged) {
            Api.registerDevice()
            // Админ-вкладка только для void_fworld; права также проверяет сервер (is_admin())
            isAdmin = Api.nick == "void_fworld" && runCatching {
                Api.rows("profiles?id=eq.${Api.uid}&select=is_admin").getJSONObject(0).getBoolean("is_admin")
            }.getOrDefault(false)
        } else isAdmin = false
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (!logged) {
            AuthScreen { logged = true }
        } else {
            val p = peer
            val pg = page
            val vu = viewUser
            BackHandler(enabled = vu != null || p != null || pg != null) {
                if (vu != null) viewUser = null else if (pg != null) page = null else peer = null
            }
            val key = when {
                vu != null -> "user:$vu"
                p != null -> "chat:$p"
                pg != null -> "page:$pg"
                else -> "home"
            }
            AnimatedContent(
                targetState = key,
                transitionSpec = {
                    (fadeIn(tween(260)) + slideInHorizontally(tween(260)) { it / 14 }) togetherWith fadeOut(tween(140))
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
                    k == "page:gifts" -> GiftsPage { page = null }
                    k.startsWith("page:") -> PageHost(k.removePrefix("page:")) { page = null }
                    else -> Home(
                        tab = tab, isAdmin = isAdmin, onTab = { tab = it }, onOpen = { peer = it }, onPage = { page = it },
                        onLogout = { Api.logout(); logged = false; tab = Tab.Chats; peer = null; page = null; viewUser = null; isAdmin = false }
                    )
                }
            }
        }
    }
}

@Composable
fun Home(tab: Tab, isAdmin: Boolean, onTab: (Tab) -> Unit, onOpen: (String) -> Unit, onPage: (String) -> Unit, onLogout: () -> Unit) {
    val dock = 96.dp
    Scaffold { pad ->
        Box(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalDockSpace provides dock) {
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(120)) },
                    modifier = Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad),
                    label = "tabs"
                ) { t ->
                    when (t) {
                        Tab.Chats -> ChatsScreen(onOpen)
                        Tab.Profile -> ProfileScreen(onPage) { onTab(Tab.Settings) }
                        Tab.Settings -> Box(Modifier.fillMaxSize().padding(bottom = dock)) { SettingsScreen(onPage, onLogout) }
                        Tab.Admin -> if (isAdmin) Box(Modifier.fillMaxSize().padding(bottom = dock)) { AdminScreen() } else ChatsScreen(onOpen)
                    }
                }
            }
            HorizontalFloatingToolbar(
                expanded = true,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = pad.calculateBottomPadding() + FloatingToolbarDefaults.ScreenOffset)
            ) {
                Tab.values().filter { it != Tab.Admin || isAdmin }.forEach { t ->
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
