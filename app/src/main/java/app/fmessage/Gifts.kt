@file:OptIn(ExperimentalMaterial3Api::class)

package app.fmessage

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Иконка подарка Void Star: четырёхлучевая фиолетовая звезда с сияющим центром */
@Composable
fun VoidStar(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val cx = size.width / 2
        val cy = size.height / 2
        val r = size.minDimension * 0.46f
        val k = r * 0.16f
        val path = Path().apply {
            moveTo(cx, cy - r)
            quadraticBezierTo(cx + k, cy - k, cx + r, cy)
            quadraticBezierTo(cx + k, cy + k, cx, cy + r)
            quadraticBezierTo(cx - k, cy + k, cx - r, cy)
            quadraticBezierTo(cx - k, cy - k, cx, cy - r)
            close()
        }
        val fill = Brush.radialGradient(
            0f to Color.White, 0.10f to Color(0xFFC9A8FF), 0.30f to Color(0xFF7B4BD6),
            0.62f to Color(0xFF2E1070), 1f to Color(0xFF0A0220),
            center = Offset(cx, cy), radius = r
        )
        drawPath(path, fill)
        drawPath(path, Color(0xFF12033A), style = Stroke(width = r * 0.07f, join = StrokeJoin.Round))
        val w = r * 0.03f
        drawLine(
            Brush.horizontalGradient(listOf(Color.Transparent, Color.White, Color.Transparent), startX = cx - r, endX = cx + r),
            Offset(cx - r * 0.95f, cy), Offset(cx + r * 0.95f, cy), w, StrokeCap.Round
        )
        drawLine(
            Brush.verticalGradient(listOf(Color.Transparent, Color.White, Color.Transparent), startY = cy - r, endY = cy + r),
            Offset(cx, cy - r * 0.95f), Offset(cx, cy + r * 0.95f), w, StrokeCap.Round
        )
        drawCircle(
            Brush.radialGradient(listOf(Color.White, Color(0x00FFFFFF)), center = Offset(cx, cy), radius = r * 0.3f),
            radius = r * 0.3f, center = Offset(cx, cy)
        )
    }
}

@Composable
fun GiftIcon(id: String, size: Dp) {
    if (id == "void_star") VoidStar(Modifier.size(size))
    else Icon(Icons.Outlined.CardGiftcard, null, Modifier.size(size * 0.7f), tint = MaterialTheme.colorScheme.primary)
}

@Composable
fun GiftTile(id: String, title: String, sub: String, onClick: (() -> Unit)? = null) {
    Column(
        Modifier.width(88.dp).then(if (onClick != null) Modifier.bounceClick(onClick) else Modifier),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(72.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(20.dp)),
            Alignment.Center
        ) { GiftIcon(id, 52.dp) }
        Spacer(Modifier.height(4.dp))
        Text(title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    }
}

/** Полученные подарки пользователя: (id подарка, название, количество) */
suspend fun loadGifts(userId: String): List<Triple<String, String, Int>> = runCatching {
    val t = Api.rows("gifts?select=id,title")
    val titles = (0 until t.length()).associate { t.getJSONObject(it).getString("id") to t.getJSONObject(it).getString("title") }
    val a = Api.rows("user_gifts?receiver_id=eq.$userId&select=gift_id&order=id.desc&limit=500")
    val counts = LinkedHashMap<String, Int>()
    for (i in 0 until a.length()) {
        val g = a.getJSONObject(i).getString("gift_id")
        counts[g] = (counts[g] ?: 0) + 1
    }
    counts.map { Triple(it.key, titles[it.key] ?: it.key, it.value) }
}.getOrDefault(emptyList())

@Composable
fun SendGiftDialog(
    giftId: String, title: String, price: Int, toId: String?, toNick: String?,
    onDismiss: () -> Unit, onSent: () -> Unit
) {
    val ctx = LocalContext.current
    val sc = rememberCoroutineScope()
    var nick by remember { mutableStateOf(toNick ?: "") }
    var msg by remember { mutableStateOf("") }
    var bal by remember { mutableStateOf<Int?>(null) }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        runCatching { bal = Api.rows("profiles?id=eq.${Api.uid}&select=stars").getJSONObject(0).getInt("stars") }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { GiftIcon(giftId, 48.dp) },
        title = { Text("Подарить «$title»") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (toId == null) OutlinedTextField(nick, { nick = it.lowercase().trim() }, label = { Text("Ник получателя") }, singleLine = true)
                else Text("Получатель: @$toNick")
                OutlinedTextField(msg, { msg = it.take(200) }, label = { Text("Сообщение (необязательно)") }, minLines = 2)
                Text("Цена: $price ★ · ваш баланс: ${bal ?: "…"} ★")
                if (err.isNotEmpty()) Text(err, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && (toId != null || nick.length >= 3), onClick = {
                busy = true; err = ""
                sc.launch {
                    val id = toId ?: runCatching { Api.findUser(nick) }.getOrNull()
                    if (id == null) { err = "Пользователь не найден"; busy = false; return@launch }
                    val body = JSONObject().put("p_gift", giftId).put("p_to", id)
                        .put("p_message", if (msg.isBlank()) JSONObject.NULL else msg.trim())
                    val e = Api.problem(Api.rest("POST", "rpc/send_gift", body))
                    busy = false
                    if (e == null) { toast(ctx, "Подарок отправлен"); onSent() } else err = e
                }
            }) { Text("Отправить за $price ★") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

/** Выбор подарка для конкретного получателя (из чужого профиля) */
@Composable
fun GiftPicker(toId: String, toNick: String, onDismiss: () -> Unit, onSent: () -> Unit) {
    var shop by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var pick by remember { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(Unit) {
        runCatching {
            val a = Api.rows("gifts?active=eq.true&select=*&order=sort")
            shop = List(a.length()) { a.getJSONObject(it) }
        }
    }
    val g = pick
    if (g == null) AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Подарок для @$toNick") },
        text = {
            if (shop.isEmpty()) Text("Подарков пока нет")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                shop.forEach { s -> GiftTile(s.getString("id"), s.getString("title"), "${s.getInt("price")} ★") { pick = s } }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    ) else SendGiftDialog(
        g.getString("id"), g.getString("title"), g.getInt("price"), toId, toNick,
        onDismiss = { pick = null }, onSent = { onSent(); onDismiss() }
    )
}

/** Страница «Подарки» из настроек: магазин и мои подарки */
@Composable
fun GiftsPage(onBack: () -> Unit) {
    var shop by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var mine by remember { mutableStateOf<List<Triple<String, String, Int>>>(emptyList()) }
    var bal by remember { mutableStateOf(0) }
    var pick by remember { mutableStateOf<JSONObject?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick) {
        runCatching { bal = Api.rows("profiles?id=eq.${Api.uid}&select=stars").getJSONObject(0).getInt("stars") }
        runCatching {
            val a = Api.rows("gifts?active=eq.true&select=*&order=sort")
            shop = List(a.length()) { a.getJSONObject(it) }
        }
        mine = loadGifts(Api.uid)
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Подарки") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } }
        )
    }) { pad ->
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HeroCard(Icons.Outlined.CardGiftcard, "$bal ★", "баланс fStars")
            Section("Магазин") {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    shop.forEach { g -> GiftTile(g.getString("id"), g.getString("title"), "${g.getInt("price")} ★") { pick = g } }
                }
                Text(
                    "Нажмите на подарок, чтобы отправить его. Подарить можно и из профиля другого пользователя.",
                    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Section("Мои подарки") {
                if (mine.isEmpty()) Text("Пока нет подарков", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Row(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    mine.forEach { GiftTile(it.first, it.second, "×${it.third}") }
                }
            }
        }
    }
    pick?.let { g ->
        SendGiftDialog(
            g.getString("id"), g.getString("title"), g.getInt("price"), null, null,
            onDismiss = { pick = null }, onSent = { pick = null; tick++ }
        )
    }
}

/** Профиль другого пользователя: Написать и Подарить */
@Composable
fun OtherProfile(id: String, onBack: () -> Unit, onChat: () -> Unit) {
    var p by remember { mutableStateOf<Profile?>(null) }
    var ch by remember { mutableStateOf<JSONObject?>(null) }
    var gifts by remember { mutableStateOf<List<Triple<String, String, Int>>>(emptyList()) }
    var failed by remember { mutableStateOf(false) }
    var giftDlg by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(id, tick) {
        val r = runCatching { Profile(Api.rows("profile_view?id=eq.$id&select=*").getJSONObject(0)) }.getOrNull()
        if (r == null) failed = true else {
            p = r
            ch = r.long("channel_id")?.let { c -> runCatching { Api.rows("channels?id=eq.$c&select=*").getJSONObject(0) }.getOrNull() }
            gifts = loadGifts(id)
        }
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(p?.str("nick")?.let { "@$it" } ?: "") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } }
        )
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            val pr = p
            if (pr == null) Box(Modifier.fillMaxSize(), Alignment.Center) {
                if (failed) Text("Профиль не найден") else CircularProgressIndicator()
            } else ProfileView(pr, ch, gifts, false, {}) {
                ActionBtn(Icons.Outlined.Email, "Написать", onChat)
                ActionBtn(Icons.Outlined.CardGiftcard, "Подарить") { giftDlg = true }
            }
        }
    }
    val pr = p
    if (giftDlg && pr != null) GiftPicker(id, pr.str("nick") ?: "", { giftDlg = false }, { tick++ })
}
