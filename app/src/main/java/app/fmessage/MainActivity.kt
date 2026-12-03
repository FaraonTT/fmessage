@file:OptIn(ExperimentalMaterial3Api::class)

package app.fmessage

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class Msg(val id: Long, val from: String, val to: String, val body: String)

object Api {
    const val URL = "https://rcyyqhdpugcksoxefurm.supabase.co"
    const val KEY = "sb_publishable_6OvkfU7HTxMpDJLg2hXiJA_s-atiT0f"
    private val http = OkHttpClient()
    private lateinit var p: SharedPreferences
    var token = ""
    var refresh = ""
    var uid = ""
    var nick = ""
    val nicks = mutableMapOf<String, String>()

    fun init(c: Context) {
        p = c.getSharedPreferences("s", 0)
        token = p.getString("t", "")!!
        refresh = p.getString("r", "")!!
        uid = p.getString("u", "")!!
        nick = p.getString("n", "")!!
    }

    private fun save() {
        p.edit().putString("t", token).putString("r", refresh).putString("u", uid).putString("n", nick).apply()
    }

    fun logout() {
        token = ""; refresh = ""; uid = ""; nick = ""; save()
    }

    private fun req(m: String, path: String, body: JSONObject?, auth: Boolean, extra: Map<String, String>): Pair<Int, String> {
        val b = Request.Builder().url(URL + path).header("apikey", KEY)
        if (auth && token.isNotEmpty()) b.header("Authorization", "Bearer $token")
        extra.forEach { (k, v) -> b.header(k, v) }
        b.method(m, if (m == "GET") null else (body?.toString() ?: "").toRequestBody("application/json".toMediaType()))
        return http.newCall(b.build()).execute().use { it.code to (it.body?.string() ?: "") }
    }

    private fun call(m: String, path: String, body: JSONObject? = null, extra: Map<String, String> = emptyMap()): Pair<Int, String> {
        var r = req(m, path, body, true, extra)
        if (r.first == 401 && refresh.isNotEmpty() && doRefresh()) r = req(m, path, body, true, extra)
        return r
    }

    private fun doRefresh(): Boolean {
        val r = req("POST", "/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", refresh), false, emptyMap())
        if (r.first !in 200..299) return false
        val j = JSONObject(r.second)
        token = j.getString("access_token"); refresh = j.getString("refresh_token"); save()
        return true
    }

    private fun err(s: String): String = try {
        val j = JSONObject(s)
        j.optString("msg").ifEmpty { j.optString("error_description").ifEmpty { j.optString("message") } }
    } catch (e: Exception) { s }

    private fun session(r: Pair<Int, String>, n: String): String? {
        if (r.first !in 200..299) {
            val e = err(r.second)
            return when {
                e.contains("Database error") || e.contains("already") -> "Ник занят"
                e.contains("Invalid login") -> "Неверный ник или пароль"
                e.isEmpty() -> "Ошибка ${r.first}"
                else -> e
            }
        }
        val j = JSONObject(r.second)
        if (!j.has("access_token")) return "В Supabase включено подтверждение почты: выключи Confirm email"
        token = j.getString("access_token"); refresh = j.getString("refresh_token")
        uid = j.getJSONObject("user").getString("id"); nick = n; save()
        return null
    }

    suspend fun signUp(n: String, pw: String): String? = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("email", "$n@fmessage.app").put("password", pw).put("data", JSONObject().put("nick", n))
            session(req("POST", "/auth/v1/signup", body, false, emptyMap()), n)
        } catch (e: Exception) { "Нет сети" }
    }

    suspend fun login(n: String, pw: String): String? = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("email", "$n@fmessage.app").put("password", pw)
            session(req("POST", "/auth/v1/token?grant_type=password", body, false, emptyMap()), n)
        } catch (e: Exception) { "Нет сети" }
    }

    private fun parse(s: String): List<Msg> {
        val a = JSONArray(s)
        return List(a.length()) {
            val o = a.getJSONObject(it)
            Msg(o.getLong("id"), o.getString("sender"), o.getString("receiver"), o.getString("body"))
        }
    }

    suspend fun findUser(n: String): String? = withContext(Dispatchers.IO) {
        val a = JSONArray(call("GET", "/rest/v1/profiles?nick=eq.$n&select=id,nick").second)
        if (a.length() == 0) null else a.getJSONObject(0).getString("id").also { nicks[it] = n }
    }

    suspend fun chats(): List<Pair<String, Msg>> = withContext(Dispatchers.IO) {
        val sel = "select=id,sender,receiver,body"
        val r = call("GET", "/rest/v1/messages?or=(sender.eq.$uid,receiver.eq.$uid)&order=id.desc&limit=500&$sel")
        val last = LinkedHashMap<String, Msg>()
        parse(r.second).forEach {
            val peer = if (it.from == uid) it.to else it.from
            if (peer !in last) last[peer] = it
        }
        val miss = last.keys.filter { it !in nicks }
        if (miss.isNotEmpty()) {
            val a = JSONArray(call("GET", "/rest/v1/profiles?id=in.(${miss.joinToString(",")})&select=id,nick").second)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i); nicks[o.getString("id")] = o.getString("nick")
            }
        }
        last.map { it.key to it.value }
    }

    suspend fun thread(peer: String): List<Msg> = withContext(Dispatchers.IO) {
        val q = "or=(and(sender.eq.$uid,receiver.eq.$peer),and(sender.eq.$peer,receiver.eq.$uid))"
        parse(call("GET", "/rest/v1/messages?$q&order=id.desc&limit=300&select=id,sender,receiver,body").second).reversed()
    }

    suspend fun send(peer: String, text: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("sender", uid).put("receiver", peer).put("body", text)
            call("POST", "/rest/v1/messages", body, mapOf("Prefer" to "return=minimal")).first in 200..299
        } catch (e: Exception) { false }
    }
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
    val dark = isSystemInDarkTheme()
    val cs = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(c) else dynamicLightColorScheme(c)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = cs, content = content)
}

@Composable
fun App() {
    var logged by remember { mutableStateOf(Api.token.isNotEmpty()) }
    var peer by remember { mutableStateOf<String?>(null) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val p = peer
        when {
            !logged -> AuthScreen { logged = true }
            p == null -> ChatsScreen(onOpen = { peer = it }, onLogout = { Api.logout(); logged = false })
            else -> {
                BackHandler { peer = null }
                ChatScreen(p) { peer = null }
            }
        }
    }
}

@Composable
fun AuthScreen(onDone: () -> Unit) {
    var n by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var reg by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val sc = rememberCoroutineScope()
    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(24.dp),
        Arrangement.Center, Alignment.CenterHorizontally
    ) {
        Text("fMessage", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(32.dp))
        OutlinedTextField(
            n, { v -> n = v.lowercase().filter { (it.isLetterOrDigit() && it.code < 128) || it == '_' }.take(20) },
            label = { Text("Ник (a-z, 0-9, _)") }, singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            pw, { pw = it }, label = { Text("Пароль") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
        )
        if (err.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(err, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                if (n.length < 3) { err = "Ник от 3 символов"; return@Button }
                busy = true; err = ""
                sc.launch {
                    val e = if (reg) Api.signUp(n, pw) else Api.login(n, pw)
                    busy = false
                    if (e == null) onDone() else err = e
                }
            },
            enabled = !busy, modifier = Modifier.fillMaxWidth()
        ) { Text(if (reg) "Создать аккаунт" else "Войти") }
        TextButton(onClick = { reg = !reg; err = "" }) { Text(if (reg) "Уже есть аккаунт" else "Регистрация") }
    }
}

@Composable
fun Avatar(n: String) {
    Box(
        Modifier.size(40.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        Alignment.Center
    ) { Text(n.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimaryContainer) }
}

@Composable
fun ChatsScreen(onOpen: (String) -> Unit, onLogout: () -> Unit) {
    var list by remember { mutableStateOf<List<Pair<String, Msg>>>(emptyList()) }
    var dlg by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            runCatching { list = Api.chats() }
            delay(3000)
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(title = { Text("fMessage") }, actions = { TextButton(onClick = onLogout) { Text("Выйти") } })
        },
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
fun ChatScreen(peer: String, onBack: () -> Unit) {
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
                title = { Text(Api.nicks[peer] ?: "") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Назад") } }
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
