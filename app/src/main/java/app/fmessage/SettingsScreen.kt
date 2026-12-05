@file:OptIn(ExperimentalMaterial3Api::class)

package app.fmessage

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.imageLoader
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.OffsetDateTime

@Composable
fun SettingsScreen(onPage: (String) -> Unit, onLogout: () -> Unit) {
    val sc = rememberCoroutineScope()
    val ctx = LocalContext.current
    var s by remember { mutableStateOf(JSONObject()) }
    var dlg by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { enforceIconAccess(ctx) }
    LaunchedEffect(Unit) {
        runCatching { s = Api.rows("user_settings?user_id=eq.${Api.uid}&select=*").getJSONObject(0) }
    }
    fun put(k: String, v: Any) {
        s = JSONObject(s.toString()).put(k, v)
        sc.launch {
            Api.problem(Api.rest("PATCH", "user_settings?user_id=eq.${Api.uid}", JSONObject().put(k, v), "return=minimal"))
                ?.let { toast(ctx, it) }
        }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)
    ) {
        Text(
            "Настройки", style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(top = 24.dp, start = 12.dp)
        )
        Section("Основное") {
            NavRow(Icons.Outlined.Palette, "Кастомизация", "Тема и цвета") { dlg = "look" }
            NavRow(Icons.Outlined.Apps, "Иконка приложения", "Значок на рабочем столе") { dlg = "icon" }
            NavRow(Icons.Outlined.Lock, "Конфиденциальность", "Кто видит ваши данные") { dlg = "privacy" }
            NavRow(Icons.Outlined.Notifications, "Уведомления", null) { dlg = "notif" }
            NavRow(Icons.Outlined.Storage, "Данные и память", null) { dlg = "data" }
            NavRow(Icons.Outlined.Devices, "Устройства", "Активные сеансы") { dlg = "devices" }
            NavRow(Icons.Outlined.Language, "Язык", if (s.optString("language") == "en") "English" else "Русский") { dlg = "lang" }
        }
        Section("Нужное") {
            NavRow(Icons.Outlined.WorkspacePremium, "fPremium", "Подписка и преимущества") { onPage("premium") }
            NavRow(Icons.Outlined.Star, "fStars", "Внутренняя валюта") { onPage("stars") }
            NavRow(Icons.Outlined.CardGiftcard, "Подарки", "Магазин и мои подарки") { onPage("gifts") }
        }
        Section("Помощь") {
            NavRow(Icons.Outlined.SupportAgent, "Поддержка", "Написать в службу поддержки") { dlg = "support" }
            NavRow(Icons.Outlined.QuestionAnswer, "Вопросы о fMessage", null) { onPage("faq") }
        }
        Spacer(Modifier.height(20.dp))
        OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth()) { Text("Выйти из аккаунта") }
    }
    val close = { dlg = null }
    when (dlg) {
        "look" -> LookDialog({ k, v -> put(k, v) }, close)
        "privacy" -> SwitchDialog(
            "Конфиденциальность",
            listOf(
                Triple("show_phone", "Показывать номер телефона", "Виден всем в профиле"),
                Triple("show_birthday", "Показывать день рождения", "Виден всем в профиле"),
                Triple("allow_messages", "Личные сообщения", "Разрешить новым людям писать вам")
            ), s, { k, v -> put(k, v) }, close
        )
        "notif" -> SwitchDialog(
            "Уведомления",
            listOf(
                Triple("notifications", "Уведомления", "Разрешить уведомления о сообщениях"),
                Triple("notify_preview", "Предпросмотр текста", "Показывать текст в уведомлении"),
                Triple("notify_sound", "Звук", "Звуковой сигнал")
            ), s, { k, v -> put(k, v) }, close
        )
        "data" -> SwitchDialog(
            "Данные и память",
            listOf(Triple("auto_download_media", "Автозагрузка медиа", "Загружать фото автоматически")),
            s, { k, v -> put(k, v) }, close
        ) {
            var size by remember { mutableStateOf(ctx.imageLoader.diskCache?.size ?: 0L) }
            Text("Кэш изображений: ${size / 1024 / 1024} МБ", Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            TextButton(onClick = {
                ctx.imageLoader.diskCache?.clear(); ctx.imageLoader.memoryCache?.clear(); size = 0L
            }) { Text("Очистить кэш") }
        }
        "lang" -> AlertDialog(
            onDismissRequest = close, title = { Text("Язык") },
            text = {
                Column {
                    listOf("ru" to "Русский", "en" to "English").forEach { (k, l) ->
                        Row(Modifier.fillMaxWidth().clickable { put("language", k) }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = (s.optString("language", "ru") == k), onClick = { put("language", k) })
                            Text(l)
                        }
                    }
                    Text("Полный перевод интерфейса появится позже.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = close) { Text("Готово") } }
        )
        "icon" -> IconDialog(close)
        "devices" -> DevicesDialog(close)
        "support" -> SupportDialog(close)
    }
}

@Composable
fun LookDialog(put: (String, Any) -> Unit, onDismiss: () -> Unit) {
    val dynOk = Build.VERSION.SDK_INT >= 31
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Кастомизация") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Тема", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                listOf("system" to "Как в системе", "light" to "Светлая", "dark" to "Тёмная").forEach { (k, l) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { Api.setLook(t = k); put("theme", k) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = Api.theme == k, onClick = { Api.setLook(t = k); put("theme", k) })
                        Text(l)
                    }
                }
                if (dynOk) {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Динамические цвета", Modifier.weight(1f))
                        Switch(checked = Api.dynamic, onCheckedChange = { Api.setLook(d = it) })
                    }
                }
                if (!dynOk || !Api.dynamic) {
                    Text(
                        "Цветовая схема", style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        accents.forEach { (k, a) ->
                            val sel = Api.accent == k
                            Box(
                                Modifier.size(40.dp).background(Color(a.light), CircleShape)
                                    .then(if (sel) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                    .clickable { Api.setLook(a = k) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Готово") } }
    )
}

@Composable
fun SwitchDialog(
    title: String, items: List<Triple<String, String, String>>, s: JSONObject,
    put: (String, Any) -> Unit, onDismiss: () -> Unit, extra: @Composable () -> Unit = {}
) {
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = {
            Column {
                items.forEach { (k, t, sub) ->
                    ListItem(
                        headlineContent = { Text(t) }, supportingContent = { Text(sub) },
                        trailingContent = { Switch(checked = s.optBoolean(k), onCheckedChange = { put(k, it) }) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
                extra()
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Готово") } }
    )
}

@Composable
fun DevicesDialog(onDismiss: () -> Unit) {
    val sc = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    suspend fun load() {
        runCatching {
            val a = Api.rows("devices?select=*&order=last_seen.desc")
            list = List(a.length()) { a.getJSONObject(it) }
        }
    }
    LaunchedEffect(Unit) { load() }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Устройства") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (list.isEmpty()) Text("Нет данных")
                list.forEach { d ->
                    val id = d.getString("id")
                    val cur = id == Api.devId
                    ListItem(
                        headlineContent = { Text(d.getString("name") + if (cur) " · это устройство" else "") },
                        supportingContent = { Text(d.optString("platform") + " · " + d.getString("last_seen").take(16).replace('T', ' ')) },
                        trailingContent = if (cur) null else ({
                            IconButton(onClick = {
                                sc.launch { Api.rest("DELETE", "devices?id=eq.$id", null, "return=minimal"); load() }
                            }) { Icon(Icons.Outlined.Delete, "Удалить") }
                        }),
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Готово") } }
    )
}

@Composable
fun SupportDialog(onDismiss: () -> Unit) {
    var sub by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    val sc = rememberCoroutineScope()
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Поддержка") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(sub, { sub = it.take(100) }, label = { Text("Тема") }, singleLine = true)
                OutlinedTextField(body, { body = it.take(2000) }, label = { Text("Сообщение") }, minLines = 3)
            }
        },
        confirmButton = {
            TextButton(enabled = sub.isNotBlank() && body.isNotBlank(), onClick = {
                sc.launch {
                    val e = Api.problem(Api.rest("POST", "support_tickets", JSONObject().put("subject", sub.trim()).put("body", body.trim()), "return=minimal"))
                    if (e == null) { toast(ctx, "Обращение отправлено"); onDismiss() } else toast(ctx, e)
                }
            }) { Text("Отправить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

// ---------- Страницы: fPremium, fStars, FAQ ----------

@Composable
fun PageHost(page: String, onBack: () -> Unit) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(when (page) { "premium" -> "fPremium"; "stars" -> "fStars"; else -> "Вопросы о fMessage" }) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } }
        )
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (page) {
                "premium" -> PremiumPage()
                "stars" -> StarsPage()
                else -> FaqPage()
            }
        }
    }
}

@Composable
fun HeroCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String) {
    Appear {
        Card(
            shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(icon, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.height(8.dp))
                Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(sub, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}

@Composable
fun PremiumPage() {
    var until by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        runCatching {
            val o = Api.rows("profiles?id=eq.${Api.uid}&select=premium_until").getJSONObject(0)
            until = if (o.isNull("premium_until")) null else o.getString("premium_until")
        }
    }
    val active = until?.let { runCatching { OffsetDateTime.parse(it).isAfter(OffsetDateTime.now()) }.getOrDefault(false) } ?: false
    HeroCard(Icons.Outlined.WorkspacePremium, "fPremium", if (active) "Активен до ${until?.take(10)}" else "Не активен")
    Section("Преимущества") {
        ListItem(
            headlineContent = { Text("Адрес в профиле") }, supportingContent = { Text("Укажите, где вас найти") },
            leadingContent = { IconBadge(Icons.Outlined.LocationOn) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
        ListItem(
            headlineContent = { Text("Часы работы") }, supportingContent = { Text("График п–дней недели и время в профиле") },
            leadingContent = { IconBadge(Icons.Outlined.Schedule) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
    }
    Section("Эксклюзив") {
        ListItem(
            headlineContent = { Text("Иконка Exclusive Edition") }, supportingContent = { Text("Настройки → Иконка приложения") },
            leadingContent = { IconBadge(Icons.Outlined.Apps) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
    }
    Section("Как получить") {
        ListItem(
            headlineContent = { Text("Через void_fworld") },
            supportingContent = { Text("Подписку выдаёт администратор void_fworld. Напишите ему в чат или в поддержку.") },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
    }
}

@Composable
fun StarsPage() {
    var bal by remember { mutableStateOf(0) }
    var log by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    LaunchedEffect(Unit) {
        runCatching { bal = Api.rows("profiles?id=eq.${Api.uid}&select=stars").getJSONObject(0).getInt("stars") }
        runCatching {
            val a = Api.rows("stars_log?select=*&order=id.desc&limit=20")
            log = List(a.length()) { a.getJSONObject(it) }
        }
    }
    HeroCard(Icons.Filled.Star, "$bal", "ваш баланс fStars")
    Section("О fStars") {
        ListItem(
            headlineContent = { Text("Внутренняя валюта fMessage") },
            supportingContent = { Text("fStars начисляет администратор void_fworld. Их можно потратить на подарки.") },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
    }
    if (log.isNotEmpty()) Section("История") {
        log.forEach {
            val a = it.getInt("amount")
            ListItem(
                headlineContent = { Text((if (a > 0) "+" else "") + a) },
                supportingContent = { Text(it.optString("reason").ifEmpty { "Без причины" } + " · " + it.getString("created_at").take(10)) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
        }
    }
}

@Composable
fun FaqPage() {
    var list by remember { mutableStateOf<List<JSONObject>?>(null) }
    var open by remember { mutableStateOf(-1L) }
    LaunchedEffect(Unit) {
        runCatching {
            val a = Api.rows("faq?select=*&order=sort")
            list = List(a.length()) { a.getJSONObject(it) }
        }.onFailure { list = emptyList() }
    }
    val l = list
    if (l == null) CircularProgressIndicator()
    else if (l.isEmpty()) Text("Вопросов пока нет")
    l?.forEach { q ->
        val id = q.getLong("id")
        Appear {
            Card(
                shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth().bounceClick { open = if (open == id) -1L else id },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(q.getString("question"), style = MaterialTheme.typography.titleMedium)
                    AnimatedVisibility(open == id) {
                        Text(q.getString("answer"), Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
