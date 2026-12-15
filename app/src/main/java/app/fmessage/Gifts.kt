@file:OptIn(ExperimentalMaterial3Api::class)

package app.fmessage

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Общее состояние подарков: проданные, переданные и удалённые исчезают из всех сеток сразу */
object GiftState {
    val gone = mutableStateListOf<Long>()
    var version by mutableIntStateOf(0)
}

/** Подарок только ко дню рождения: в магазине его нет, получателю его можно отправить лишь в день рождения */
const val BIRTHDAY_GIFT = "happy_birthday"

/** Цена для подписи: 0 ★ — «Бесплатно» */
fun priceText(price: Int): String = if (price <= 0) "Бесплатно" else "$price ★"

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
            quadraticTo(cx + k, cy - k, cx + r, cy)
            quadraticTo(cx + k, cy + k, cx, cy + r)
            quadraticTo(cx - k, cy + k, cx - r, cy)
            quadraticTo(cx - k, cy - k, cx, cy - r)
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

/** Картинка подарка из gifts/logo (если есть), иначе нарисованная иконка или общий значок */
@Composable
fun GiftIcon(id: String, size: Dp) {
    val art = GiftSound.artUri(id)
    if (art != null) AsyncImage(art, null, Modifier.size(size).clip(RoundedCornerShape(size * 0.18f)), contentScale = ContentScale.Crop)
    else if (id == "void_star") VoidStar(Modifier.size(size))
    else Icon(Icons.Outlined.CardGiftcard, null, Modifier.size(size * 0.7f), tint = Color.White)
}

/** Подарок внутри уже обрезанного блока: картинка заполняет блок целиком, без картинки — иконка по центру */
@Composable
fun GiftFace(id: String, iconSize: Dp) {
    val art = GiftSound.artUri(id)
    if (art != null) AsyncImage(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    else GiftIcon(id, iconSize)
}

/** Цвет фона карточки подарка (как в Telegram: каждый подарок со своим фоном) */
fun giftColors(id: String): Pair<Color, Color> = when (id) {
    "void_star" -> Color(0xFF4A2CB0) to Color(0xFF0B0221)
    "fpv_drone" -> Color(0xFF546E7A) to Color(0xFF10181C)
    "tnt" -> Color(0xFFD32F2F) to Color(0xFF3B0A06)
    "glass" -> Color(0xFF4FC3F7) to Color(0xFF0B3C5D)
    "portal" -> Color(0xFF2979FF) to Color(0xFF08183D)
    "totem" -> Color(0xFFFFC107) to Color(0xFF4A3300)
    BIRTHDAY_GIFT -> Color(0xFFFF5FA2) to Color(0xFF4A0A2B)
    else -> {
        val h = ((id.hashCode() and 0x7fffffff) % 360).toFloat()
        Color.hsv(h, 0.55f, 0.85f) to Color.hsv(h, 0.75f, 0.42f)
    }
}

@Composable
fun GiftCard(id: String, title: String, corner: String?, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val (c1, c2) = giftColors(id)
    Column(
        modifier.then(if (onClick != null) Modifier.bounceClick(onClick) else Modifier),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(22.dp))
                .background(Brush.radialGradient(listOf(c1, c2))),
            Alignment.Center
        ) {
            GiftFace(id, 60.dp)
            if (corner != null) Text(
                corner,
                Modifier.align(Alignment.TopEnd).padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall, color = Color.White
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Карточка для магазина/выбора: в углу цена */
@Composable
fun GiftTile(id: String, title: String, sub: String, onClick: (() -> Unit)? = null) {
    GiftCard(id, title, sub, onClick, Modifier.width(108.dp))
}

/** price и ownerId нужны для продажи и передачи: цена подарка при покупке и владелец (получатель) */
data class UserGift(
    val id: Long, val giftId: String, val title: String, val from: String, val message: String?, val date: String,
    val price: Int = 0, val ownerId: String = ""
)

/** Полученные подарки пользователя (каждый отдельно, новые сверху) */
suspend fun loadGifts(userId: String): List<UserGift> = runCatching {
    val t = Api.rows("gifts?select=id,title")
    val titles = (0 until t.length()).associate { t.getJSONObject(it).getString("id") to t.getJSONObject(it).getString("title") }
    val a = Api.rows("user_gifts?receiver_id=eq.$userId&select=id,gift_id,message,created_at,price,sender:profiles!sender_id(nick)&order=id.desc&limit=200")
    List(a.length()) {
        val o = a.getJSONObject(it)
        val gid = o.getString("gift_id")
        UserGift(
            o.getLong("id"), gid, titles[gid] ?: gid,
            o.optJSONObject("sender")?.optString("nick") ?: "?",
            if (o.isNull("message")) null else o.getString("message"),
            o.getString("created_at").take(10),
            o.optInt("price"), userId
        )
    }
}.getOrDefault(emptyList())

@Composable
fun GiftsGrid(gifts: List<UserGift>, onOpen: (UserGift) -> Unit) {
    val shown = gifts.filter { it.id !in GiftState.gone }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        shown.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { g -> GiftCard(g.giftId, g.title, null, { onOpen(g) }, Modifier.weight(1f)) }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Окно подарка (при открытии играет звук, нажатие на картинку — ещё раз). Владелец может передать, продать за 85% цены или удалить */
@Composable
fun GiftDetailDialog(g: UserGift, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val sc = rememberCoroutineScope()
    val (c1, c2) = giftColors(g.giftId)
    val mine = g.ownerId == Api.uid
    val sell = (g.price.toLong() * 85 / 100).toInt()
    var mode by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(g.id) { GiftSound.play(ctx, g.giftId) }
    fun done(msg: String) {
        GiftState.gone.add(g.id)
        GiftState.version++
        toast(ctx, msg)
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(190.dp).clip(RoundedCornerShape(30.dp)).background(Brush.radialGradient(listOf(c1, c2)))
                        .clickable { GiftSound.play(ctx, g.giftId) },
                    Alignment.Center
                ) { GiftFace(g.giftId, 130.dp) }
                Spacer(Modifier.height(14.dp))
                Text(g.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("От @${g.from} · ${g.date}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (g.message != null) {
                    Spacer(Modifier.height(12.dp))
                    Card(
                        shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                    ) { Text(g.message, Modifier.padding(12.dp)) }
                }
                if (mine) {
                    Spacer(Modifier.height(14.dp))
                    if (g.price > 0) Text(
                        "Цена: ${g.price} ★ · при продаже $sell ★ (85%)",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { mode = "transfer" }, enabled = g.giftId != BIRTHDAY_GIFT, modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) { Text("Передать") }
                        FilledTonalButton(
                            onClick = { mode = "sell" }, enabled = sell > 0, modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) { Text("Продать") }
                    }
                    TextButton(onClick = { mode = "delete" }) {
                        Text("Удалить подарок", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    )
    when (mode) {
        "sell" -> Confirm(
            "Продать «${g.title}»?",
            "Вы получите $sell ★ — это 85% от цены (${g.price} ★). Подарок исчезнет из вашей коллекции.",
            "Продать", { mode = null }
        ) {
            sc.launch {
                val e = Api.problem(Api.rest("POST", "rpc/gift_sell", JSONObject().put("p_id", g.id)))
                if (e == null) done("Продано за $sell ★") else toast(ctx, e)
            }
        }
        "delete" -> Confirm(
            "Удалить «${g.title}»?",
            "Подарок исчезнет без возврата fStars. Если хотите получить звёзды, нажмите «Продать».",
            "Удалить", { mode = null }
        ) {
            sc.launch {
                val e = Api.problem(Api.rest("POST", "rpc/gift_delete", JSONObject().put("p_id", g.id)))
                if (e == null) done("Подарок удалён") else toast(ctx, e)
            }
        }
        "transfer" -> TransferGiftDialog(g, { mode = null }) { done("Подарок передан") }
    }
}

/** Передача подарка другому пользователю: 5 в сутки, у fPremium без ограничений (проверяет сервер) */
@Composable
private fun TransferGiftDialog(g: UserGift, onDismiss: () -> Unit, onDone: () -> Unit) {
    val sc = rememberCoroutineScope()
    var nick by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Передать «${g.title}»") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(nick, { nick = it.lowercase().trim() }, label = { Text("Ник получателя") }, singleLine = true)
                Text(
                    if (localPremium()) "С fPremium передач без ограничений"
                    else "Лимит: 5 передач в сутки, у fPremium без ограничений",
                    style = MaterialTheme.typography.bodySmall
                )
                if (err.isNotEmpty()) Text(err, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && nick.length >= 3, onClick = {
                busy = true; err = ""
                sc.launch {
                    val id = runCatching { Api.findUser(nick) }.getOrNull()
                    if (id == null) { err = "Пользователь не найден"; busy = false; return@launch }
                    val e = Api.problem(Api.rest("POST", "rpc/gift_transfer", JSONObject().put("p_id", g.id).put("p_to", id)))
                    busy = false
                    if (e == null) onDone() else err = e
                }
            }) { Text("Передать") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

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
    var prem by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val (c1, c2) = giftColors(giftId)
    // у fPremium скидка 10% (округление вверх, как на сервере)
    val cost = if (prem) (price * 9 + 9) / 10 else price
    LaunchedEffect(Unit) {
        Api.profile()?.let { bal = it.stars; prem = it.premium }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Box(Modifier.size(84.dp).clip(RoundedCornerShape(24.dp)).background(Brush.radialGradient(listOf(c1, c2))), Alignment.Center) {
                GiftFace(giftId, 60.dp)
            }
        },
        title = { Text("Подарить «$title»") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (toId == null) OutlinedTextField(nick, { nick = it.lowercase().trim() }, label = { Text("Ник получателя") }, singleLine = true)
                else Text("Получатель: @$toNick")
                OutlinedTextField(msg, { msg = it.take(200) }, label = { Text("Сообщение (необязательно)") }, minLines = 2)
                if (price <= 0) Text("Бесплатно · можно отправить один раз в год")
                else if (prem && cost < price) Text("Цена: $price ★, со скидкой fPremium $cost ★ · ваш баланс: ${bal ?: "…"} ★")
                else Text("Цена: $price ★ · ваш баланс: ${bal ?: "…"} ★")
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
                    if (e == null) { GiftSound.play(ctx, giftId); toast(ctx, "Подарок отправлен"); onSent() } else err = e
                }
            }) { Text(if (cost <= 0) "Отправить" else "Отправить за $cost ★") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

/**
 * Выбор подарка для конкретного получателя (из чужого профиля).
 * Happy Birthday показывается только если у получателя сегодня день рождения (birthdayToday); сервер проверяет это ещё раз.
 */
@Composable
fun GiftPicker(toId: String, toNick: String, onDismiss: () -> Unit, onSent: () -> Unit, birthdayToday: Boolean = false) {
    var shop by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var pick by remember { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(Unit) {
        runCatching {
            val a = Api.rows("gifts?active=eq.true&select=*&order=sort")
            shop = List(a.length()) { a.getJSONObject(it) }
        }
    }
    val items = shop.filter { birthdayToday || it.getString("id") != BIRTHDAY_GIFT }
    val g = pick
    if (g == null) AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Подарок для @$toNick") },
        text = {
            if (items.isEmpty()) Text("Подарков пока нет")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items.forEach { s -> GiftTile(s.getString("id"), s.getString("title"), priceText(s.getInt("price"))) { pick = s } }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    ) else SendGiftDialog(
        g.getString("id"), g.getString("title"), g.getInt("price"), toId, toNick,
        onDismiss = { pick = null }, onSent = { onSent(); onDismiss() }
    )
}

/** Содержимое «Подарков»: магазин и мои подарки. Используется и как вкладка (Tab.Gifts), и как страница (GiftsPage). */
@Composable
fun GiftsContent() {
    var shop by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var mine by remember { mutableStateOf<List<UserGift>>(emptyList()) }
    var bal by remember { mutableStateOf(0) }
    var pick by remember { mutableStateOf<JSONObject?>(null) }
    var detail by remember { mutableStateOf<UserGift?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick, GiftState.version) {
        runCatching { bal = Api.rows("profiles?id=eq.${Api.uid}&select=stars").getJSONObject(0).getInt("stars") }
        runCatching {
            val a = Api.rows("gifts?active=eq.true&select=*&order=sort")
            // Happy Birthday в магазине не продаётся: его дарят только из профиля именинника
            shop = List(a.length()) { a.getJSONObject(it) }.filter { it.getString("id") != BIRTHDAY_GIFT }
        }
        mine = loadGifts(Api.uid)
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HeroCard(Icons.Outlined.CardGiftcard, "$bal ★", "баланс fStars")
        Section("Магазин") {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                shop.forEach { g -> GiftTile(g.getString("id"), g.getString("title"), priceText(g.getInt("price"))) { pick = g } }
            }
            Text(
                "Нажмите на подарок, чтобы отправить его. Подарить можно и из профиля другого пользователя. У fPremium скидка 10%. Подарок Happy Birthday доступен только в профиле именинника в день его рождения.",
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Section("Мои подарки") {
            Column(Modifier.padding(16.dp)) {
                if (mine.all { it.id in GiftState.gone }) Text("Пока нет подарков", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else {
                    GiftsGrid(mine) { detail = it }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Откройте подарок, чтобы продать его за 85% цены, передать другому или удалить.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
    detail?.let { GiftDetailDialog(it) { detail = null } }
}

/** Подарки как отдельная страница со своим Scaffold (открывается кнопкой «Магазин» из профиля) */
@Composable
fun GiftsPage(onBack: () -> Unit) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Подарки") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } }
        )
    }) { pad -> Box(Modifier.padding(pad).fillMaxSize()) { GiftsContent() } }
}

/** Профиль другого пользователя: Написать, Подарить и Отправить fStars */
@Composable
fun OtherProfile(id: String, onBack: () -> Unit, onChat: () -> Unit) {
    var p by remember { mutableStateOf<Profile?>(null) }
    var ch by remember { mutableStateOf<JSONObject?>(null) }
    var gifts by remember { mutableStateOf<List<UserGift>>(emptyList()) }
    var cn by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var giftDlg by remember { mutableStateOf(false) }
    var starsDlg by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(id, tick) {
        val r = runCatching { Profile(Api.rows("profile_view?id=eq.$id&select=*").getJSONObject(0)) }.getOrNull()
        if (r == null) failed = true else {
            p = r
            ch = r.long("channel_id")?.let { c -> runCatching { Api.rows("channels?id=eq.$c&select=*").getJSONObject(0) }.getOrNull() }
            cn = isCollectibleName(r.str("username"))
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
            } else ProfileView(pr, ch, gifts, false, cn, {}) {
                ActionBtn(Icons.Outlined.Email, "Написать", onChat)
                ActionBtn(Icons.Outlined.CardGiftcard, "Подарить") { giftDlg = true }
                ActionBtn(Icons.Outlined.Star, "Отправить ★") { starsDlg = true }
            }
        }
    }
    val pr = p
    if (giftDlg && pr != null) GiftPicker(id, pr.str("nick") ?: "", { giftDlg = false }, { tick++ }, isBirthdayToday(pr.str("birthday")))
    if (starsDlg && pr != null) SendStarsDialog(id, pr.str("nick") ?: "", { starsDlg = false }, { starsDlg = false })
}
