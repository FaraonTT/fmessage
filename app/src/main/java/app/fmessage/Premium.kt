@file:OptIn(ExperimentalMaterial3Api::class)

package app.fmessage

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.Duration
import java.time.OffsetDateTime

/** Размер ежедневного бонуса fPremium; то же число зашито в SQL (claim_daily_bonus) */
private const val DAILY_BONUS = 3

/** Есть ли fPremium у активного аккаунта по локальному флагу (подсказка для интерфейса, сервер проверяет сам) */
fun localPremium(): Boolean = Api.accounts.any { it.uid == Api.uid && it.premium }

private fun premiumActive(until: String?): Boolean =
    until?.let { runCatching { OffsetDateTime.parse(it).isAfter(OffsetDateTime.now()) }.getOrDefault(false) } ?: false

/** Страница с заголовком и кнопкой «Назад» для fPremium и fStars */
@Composable
fun FinanceHost(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Scaffold(containerColor = Color.Transparent, topBar = {
        TopAppBar(
            title = { Text(title) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } }
        )
    }) { pad ->
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp), content = content
        )
    }
}

private class PremiumPerk(val icon: ImageVector, val title: String, val text: String)

/** Всё, что даёт fPremium. Каждый пункт проверяется на сервере (SQL v14 и ранее) или в приложении (иконка, лимит аккаунтов) */
private val premiumPerks = listOf(
    PremiumPerk(Icons.Outlined.LocationOn, "Адрес в профиле", "Покажите, где вас найти"),
    PremiumPerk(Icons.Outlined.Schedule, "Часы работы", "Дни недели и время в профиле"),
    PremiumPerk(Icons.Outlined.WorkspacePremium, "Золотая рамка и значок", "Рамка вокруг аватарки и значок fPremium в профиле"),
    PremiumPerk(Icons.Outlined.Apps, "Иконка Exclusive Edition", "Настройки → Иконка приложения"),
    PremiumPerk(Icons.Outlined.Person, "4 аккаунта на устройстве", "Вместо трёх"),
    PremiumPerk(Icons.Outlined.CardGiftcard, "Скидка 10% на подарки", "Подарки из магазина обходятся на 10% дешевле"),
    PremiumPerk(Icons.Outlined.SwapHoriz, "Передача подарков без лимита", "Без fPremium можно передать 5 подарков в сутки"),
    PremiumPerk(Icons.Outlined.Bolt, "Ежедневный бонус", "+$DAILY_BONUS ★ каждые 24 часа"),
    PremiumPerk(Icons.Outlined.Groups, "30 групп и каналов", "Создавайте до 30 вместо 10"),
    PremiumPerk(Icons.Outlined.Explore, "100 историй в сутки", "Вместо 30"),
    PremiumPerk(Icons.Outlined.Timer, "Истории живут 48 часов", "Вместо 24"),
    PremiumPerk(Icons.Outlined.VisibilityOff, "Анонимный просмотр историй", "Вы не попадаете в список просмотров"),
    PremiumPerk(Icons.Outlined.Lock, "Скрытые подарки", "Спрячьте полученные подарки от других"),
    PremiumPerk(Icons.Outlined.EmojiEmotions, "30 наборов стикеров", "Создавайте до 30 наборов вместо 10"),
    PremiumPerk(Icons.Outlined.Image, "120 стикеров в наборе", "Вместо 60"),
    PremiumPerk(Icons.Outlined.Storage, "100 добавленных наборов", "Вместо 30"),
    PremiumPerk(Icons.Outlined.SupportAgent, "Приоритет в поддержке", "Ваши обращения помечаются ★")
)

@Composable
fun PremiumScreen(onPage: (String) -> Unit) {
    val ctx = LocalContext.current
    val sc = rememberCoroutineScope()
    var until by remember { mutableStateOf<String?>(null) }
    var bal by remember { mutableIntStateOf(0) }
    var plans by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var settings by remember { mutableStateOf<JSONObject?>(null) }
    var lastClaim by remember { mutableStateOf<String?>(null) }
    var buy by remember { mutableStateOf<JSONObject?>(null) }
    var busy by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick) {
        runCatching {
            val o = Api.rows("profiles?id=eq.${Api.uid}&select=premium_until,stars").getJSONObject(0)
            until = if (o.isNull("premium_until")) null else o.getString("premium_until")
            bal = o.getInt("stars")
            Api.setPremium(premiumActive(until))
        }
        runCatching {
            val a = Api.rows("premium_plans?select=*&order=sort")
            plans = List(a.length()) { a.getJSONObject(it) }
        }
        runCatching { settings = Api.rows("user_settings?user_id=eq.${Api.uid}&select=ghost_story_views,hide_gifts").getJSONObject(0) }
        runCatching {
            val a = Api.rows("daily_bonus?user_id=eq.${Api.uid}&select=last_claim")
            lastClaim = if (a.length() == 0) null else a.getJSONObject(0).getString("last_claim")
        }
    }
    val active = premiumActive(until)
    val wait = lastClaim?.let { runCatching { Duration.between(OffsetDateTime.now(), OffsetDateTime.parse(it).plusHours(24)) }.getOrNull() }
    val ready = wait == null || wait.isNegative || wait.isZero
    val transparent = ListItemDefaults.colors(containerColor = Color.Transparent)

    fun put(k: String, v: Boolean) {
        val old = settings ?: return
        settings = JSONObject(old.toString()).put(k, v)
        sc.launch {
            Api.problem(Api.rest("PATCH", "user_settings?user_id=eq.${Api.uid}", JSONObject().put(k, v), "return=minimal"))
                ?.let { toast(ctx, it); settings = old }
        }
    }

    HeroCard(
        Icons.Outlined.WorkspacePremium, "fPremium",
        if (active) "Активен до ${dateText(until?.take(10)) ?: ""}" else "Не активен"
    )
    Section("Баланс") {
        ListItem(
            headlineContent = { Text("$bal ★") },
            supportingContent = { Text("Тарифы оплачиваются fStars") },
            leadingContent = { IconBadge(Icons.Filled.Star) },
            trailingContent = { TextButton(onClick = { onPage("stars") }) { Text("fStars") } },
            colors = transparent
        )
    }
    Section("Тарифы") {
        if (plans.isEmpty()) SettingBlock { Text("Тарифы не загрузились. Выполнен ли SQL v14?") }
        plans.forEach { p ->
            val price = p.getInt("price")
            ListItem(
                headlineContent = { Text(p.getString("title")) },
                supportingContent = { Text("≈ ${price / p.getInt("months")} ★ в месяц") },
                trailingContent = { Button(enabled = !busy, onClick = { buy = p }) { Text("$price ★") } },
                colors = transparent
            )
        }
        if (active) SettingBlock {
            Text("Повторная покупка продлевает подписку с даты окончания", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (active) Section("Ежедневный бонус") {
        SettingBlock {
            Text("+$DAILY_BONUS ★ раз в 24 часа", style = MaterialTheme.typography.titleMedium)
            Text(
                if (ready || wait == null) "Бонус доступен" else "Следующий через ${wait.toHours()} ч ${wait.toMinutes() % 60} мин",
                style = MaterialTheme.typography.bodySmall
            )
            Button(enabled = ready && !busy, onClick = {
                busy = true
                sc.launch {
                    val e = Api.problem(Api.rest("POST", "rpc/claim_daily_bonus", JSONObject()))
                    busy = false
                    if (e == null) { toast(ctx, "Бонус получен: +$DAILY_BONUS ★"); tick++ } else toast(ctx, e)
                }
            }) { Text("Забрать +$DAILY_BONUS ★") }
        }
    }
    if (active) Section("Настройки fPremium") {
        val s = settings
        if (s == null) SettingBlock { Text("Не удалось загрузить настройки. Выполнен ли SQL v14?") }
        else {
            SwitchRow("Анонимный просмотр историй", "Вы не попадаете в список просмотров", s.optBoolean("ghost_story_views")) { v -> put("ghost_story_views", v) }
            SwitchRow("Скрыть мои подарки", "Другие не видят подарки в вашем профиле", s.optBoolean("hide_gifts")) { v -> put("hide_gifts", v) }
        }
    }
    Section("Что даёт fPremium (${premiumPerks.size})") {
        premiumPerks.forEach { p ->
            ListItem(
                headlineContent = { Text(p.title) }, supportingContent = { Text(p.text) },
                leadingContent = { IconBadge(p.icon) }, colors = transparent
            )
        }
    }
    buy?.let { p ->
        val price = p.getInt("price")
        val verb = if (active) "продлится" else "начнётся сразу"
        Confirm(
            "fPremium: ${p.getString("title")}",
            "Спишется $price ★ (баланс: $bal ★). Подписка $verb.",
            "Купить", { buy = null }
        ) {
            sc.launch {
                val e = Api.problem(Api.rest("POST", "rpc/buy_premium", JSONObject().put("p_plan", p.getString("id"))))
                if (e == null) { Api.setPremium(true); toast(ctx, "fPremium активен"); tick++ } else toast(ctx, e)
            }
        }
    }
}

@Composable
fun StarsScreen(onPage: (String) -> Unit) {
    var bal by remember { mutableIntStateOf(0) }
    var log by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var send by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    val transparent = ListItemDefaults.colors(containerColor = Color.Transparent)
    LaunchedEffect(tick) {
        runCatching { bal = Api.rows("profiles?id=eq.${Api.uid}&select=stars").getJSONObject(0).getInt("stars") }
        runCatching {
            val a = Api.rows("stars_log?select=*&order=id.desc&limit=50")
            log = List(a.length()) { a.getJSONObject(it) }
        }
    }
    HeroCard(Icons.Filled.Star, "$bal", "ваш баланс fStars")
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { send = true }, modifier = Modifier.weight(1f)) { Text("Отправить ★") }
        FilledTonalButton(onClick = { onPage("premium") }, modifier = Modifier.weight(1f)) { Text("fPremium") }
    }
    Section("Что можно делать с fStars") {
        ListItem(
            headlineContent = { Text("Отправлять людям") },
            supportingContent = { Text("Любое количество: сумма спишется с вашего баланса и сразу придёт получателю") },
            leadingContent = { IconBadge(Icons.Outlined.Email) }, colors = transparent
        )
        ListItem(
            headlineContent = { Text("Оплачивать fPremium") },
            supportingContent = { Text("Тарифы на 1, 3, 6 месяцев и на год — на странице fPremium") },
            leadingContent = { IconBadge(Icons.Outlined.WorkspacePremium) }, colors = transparent
        )
        ListItem(
            headlineContent = { Text("Покупать подарки") },
            supportingContent = { Text("Полученные подарки можно продать за 85% их цены") },
            leadingContent = { IconBadge(Icons.Outlined.CardGiftcard) }, colors = transparent
        )
        ListItem(
            headlineContent = { Text("Откуда берутся") },
            supportingContent = { Text("Начисляет администратор void_fworld, приходят от других людей, дают ежедневный бонус fPremium и продажа подарков") },
            leadingContent = { IconBadge(Icons.Filled.Star) }, colors = transparent
        )
    }
    if (log.isNotEmpty()) Section("История") {
        log.forEach {
            val a = it.getInt("amount")
            ListItem(
                headlineContent = { Text((if (a > 0) "+" else "") + a + " ★") },
                supportingContent = { Text(it.optString("reason").ifEmpty { "Без причины" } + " · " + it.getString("created_at").take(10)) },
                colors = transparent
            )
        }
    }
    if (send) SendStarsDialog(null, null, { send = false }) { send = false; tick++ }
}

/** Отправка fStars: из страницы fStars (получатель по нику) или из чужого профиля (получатель известен) */
@Composable
fun SendStarsDialog(toId: String?, toNick: String?, onDismiss: () -> Unit, onSent: () -> Unit) {
    val ctx = LocalContext.current
    val sc = rememberCoroutineScope()
    var nick by remember { mutableStateOf(toNick ?: "") }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var bal by remember { mutableStateOf<Int?>(null) }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        runCatching { bal = Api.rows("profiles?id=eq.${Api.uid}&select=stars").getJSONObject(0).getInt("stars") }
    }
    val n = amount.toIntOrNull() ?: 0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Отправить fStars") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (toId == null) OutlinedTextField(nick, { nick = it.lowercase().trim() }, label = { Text("Ник получателя") }, singleLine = true)
                else Text("Получатель: @$toNick")
                OutlinedTextField(
                    amount, { amount = it.filter { c -> c.isDigit() }.take(9) },
                    label = { Text("Сколько ★") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                OutlinedTextField(note, { note = it.take(100) }, label = { Text("Комментарий (необязательно)") })
                Text("Ваш баланс: ${bal ?: "…"} ★")
                if (err.isNotEmpty()) Text(err, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && n > 0 && (toId != null || nick.length >= 3), onClick = {
                busy = true; err = ""
                sc.launch {
                    val id = toId ?: runCatching { Api.findUser(nick) }.getOrNull()
                    if (id == null) { err = "Пользователь не найден"; busy = false; return@launch }
                    val body = JSONObject().put("p_to", id).put("p_amount", n)
                        .put("p_note", if (note.isBlank()) JSONObject.NULL else note.trim())
                    val e = Api.problem(Api.rest("POST", "rpc/stars_send", body))
                    busy = false
                    if (e == null) { toast(ctx, "Отправлено $n ★"); onSent() } else err = e
                }
            }) { Text(if (n > 0) "Отправить $n ★" else "Отправить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}
