@file:OptIn(ExperimentalMaterial3Api::class)

package app.fmessage

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as SystemSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import coil3.imageLoader
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.OffsetDateTime

@Composable
fun SettingsScreen(isAdmin: Boolean, onPage: (String) -> Unit, onLogout: () -> Unit) {
    val ctx = LocalContext.current
    var iconDlg by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { enforceIconAccess(ctx) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)
    ) {
        Text(
            "Настройки", style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(top = 24.dp, start = 12.dp)
        )
        Section("Основное") {
            NavRow(Icons.Outlined.Palette, "Кастомизация", "Тема, цвета, размер текста") { onPage("look") }
            NavRow(Icons.Outlined.AutoAwesome, "Дизайн (fThemes)", Designs.list.first { it.id == Prefs.design }.title) { onPage("design") }
            NavRow(Icons.Outlined.TextFields, "Шрифт", Fonts.byId(Prefs.font).name) { onPage("fonts") }
            NavRow(Icons.Outlined.Apps, "Иконка приложения", "Значок на рабочем столе") { iconDlg = true }
            NavRow(Icons.Outlined.Notifications, "Уведомления", if (Prefs.notify) "Включены" else "Выключены") { onPage("notif") }
            NavRow(Icons.Outlined.Lock, "Конфиденциальность", "Кто видит и пишет вам, чёрный список") { onPage("privacy") }
            NavRow(Icons.Outlined.Storage, "Чаты и данные", "Отправка, фото, кэш") { onPage("data") }
            NavRow(Icons.Outlined.Devices, "Аккаунт и устройства", "Почта, пароль, сеансы, удаление") { onPage("account") }
        }
        Section("Нужное") {
            NavRow(Icons.Outlined.WorkspacePremium, "fPremium", "Подписка и преимущества") { onPage("premium") }
            NavRow(Icons.Outlined.Star, "fStars", "Внутренняя валюта") { onPage("stars") }
            NavRow(Icons.Outlined.CardGiftcard, "Подарки", "Магазин и мои подарки") { onPage("gifts") }
        }
        if (isAdmin) Section("Администрирование") {
            NavRow(Icons.Outlined.AdminPanelSettings, "Админ-панель", "Пользователи, подарки, FAQ, коллекционные") { onPage("admin") }
        }
        Section("Помощь") {
            NavRow(Icons.Outlined.SupportAgent, "Поддержка", "Написать и посмотреть обращения") { onPage("support") }
            NavRow(Icons.Outlined.QuestionAnswer, "Вопросы о fMessage", null) { onPage("faq") }
            NavRow(Icons.Outlined.Info, "О приложении", "Версия и обновления") { onPage("about") }
        }
        Spacer(Modifier.height(20.dp))
        OutlinedButton(onClick = { confirmLogout = true }, modifier = Modifier.fillMaxWidth()) { Text("Выйти из аккаунта") }
    }
    if (iconDlg) IconDialog { iconDlg = false }
    if (confirmLogout) Confirm("Выйти из аккаунта?", "Уведомления на этом устройстве перестанут приходить.", "Выйти", { confirmLogout = false }, onLogout)
}

@Composable
fun Confirm(title: String, text: String, ok: String, onDismiss: () -> Unit, onOk: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onClick = { onDismiss(); onOk() }) { Text(ok) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

/** Блок внутри секции настроек */
@Composable
fun SettingBlock(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
        shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content) }
}

@Composable
fun SwitchRow(title: String, sub: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
        shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        ListItem(
            headlineContent = { Text(title) }, supportingContent = { Text(sub) },
            trailingContent = { Switch(checked = checked, onCheckedChange = onChange, enabled = enabled) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
    }
}

private fun open(c: Context, i: Intent) {
    runCatching { c.startActivity(i) }.onFailure { toast(c, "Не удалось открыть") }
}

// ---------- Кастомизация ----------

@Composable
fun LookPage() {
    val dynOk = Build.VERSION.SDK_INT >= 31
    Section("Тема") {
        SettingBlock {
            listOf("system" to "Как в системе", "light" to "Светлая", "dark" to "Тёмная").forEach { (k, l) ->
                Row(Modifier.fillMaxWidth().clickable { Api.setLook(t = k) }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = Api.theme == k, onClick = { Api.setLook(t = k) })
                    Text(l)
                }
            }
        }
        SwitchRow("Чёрный фон (AMOLED)", "Действует в тёмной теме", Prefs.amoled) { v -> Prefs.update { amoled = v } }
    }
    Section("Цвета") {
        if (dynOk) SwitchRow("Динамические цвета", "Из обоев телефона", Api.dynamic) { Api.setLook(d = it) }
        if (!dynOk || !Api.dynamic) SettingBlock {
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
    Section("Размер текста") {
        SettingBlock {
            Text("Так будут выглядеть сообщения", style = MaterialTheme.typography.bodyLarge)
            Slider(value = Prefs.textScale, onValueChange = { v -> Prefs.update { textScale = v } }, valueRange = 0.85f..1.3f, steps = 8)
            TextButton(onClick = { Prefs.update { textScale = 1f } }) { Text("Как в системе") }
        }
    }
}

// ---------- Уведомления ----------

@Composable
fun NotifPage() {
    val ctx = LocalContext.current
    var allowed by remember { mutableStateOf(Notifier.allowed(ctx)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = Notifier.allowed(ctx)
        NotifyService.sync(ctx)
    }
    LaunchedEffect(Unit) { while (true) { allowed = Notifier.allowed(ctx); delay(1000) } }
    LaunchedEffect(Prefs.muted) { Prefs.muted.filter { it !in Api.nicks }.forEach { Api.loadPeer(it) } }
    val appSettings = Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SystemSettings.EXTRA_APP_PACKAGE, ctx.packageName)
    Section("Уведомления") {
        SwitchRow("Уведомления о сообщениях", "Фоновая служба проверяет новые сообщения", Prefs.notify) { v ->
            if (v) Prefs.setLastSeen(Api.uid, -1L)
            Prefs.update { notify = v }
            NotifyService.sync(ctx)
            if (v && !allowed && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (!allowed) SettingBlock {
            Text("Система не разрешает fMessage показывать уведомления", color = MaterialTheme.colorScheme.error)
            Button(onClick = { open(ctx, appSettings) }) { Text("Разрешить в настройках") }
        }
        SwitchRow("Текст в уведомлении", "Если выключено, видно только имя", Prefs.preview) { v -> Prefs.update { preview = v } }
        SwitchRow("Звук", "Звуковой сигнал", Prefs.sound) { v -> Prefs.update { sound = v }; Notifier.ensureChannels(ctx) }
        SwitchRow("Вибрация", "Вибросигнал", Prefs.vibrate) { v -> Prefs.update { vibrate = v }; Notifier.ensureChannels(ctx) }
    }
    Section("Как часто проверять") {
        SettingBlock {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 30, 60).forEach { s ->
                    FilterChip(selected = Prefs.interval == s, onClick = { Prefs.update { interval = s } }, label = { Text("$s с") })
                }
            }
            Text("Чем чаще проверка, тем быстрее уведомления и выше расход батареи", style = MaterialTheme.typography.bodySmall)
        }
    }
    Section("Надёжность") {
        SettingBlock {
            Text("Чтобы телефон не усыплял службу, уберите для fMessage ограничения батареи")
            OutlinedButton(onClick = { open(ctx, Intent(SystemSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }) { Text("Настройки батареи") }
            OutlinedButton(onClick = { open(ctx, appSettings) }) { Text("Системные настройки уведомлений") }
            Button(onClick = { Notifier.show(ctx, null, "Проверка", "Уведомления работают") }, enabled = allowed) { Text("Показать пробное") }
        }
    }
    Section("Чаты без звука") {
        if (Prefs.muted.isEmpty()) SettingBlock { Text("Нет. Отключить уведомления чата можно в его меню ⋮") }
        Prefs.muted.forEach { id ->
            SettingBlock {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Api.nicks[id] ?: "…", Modifier.weight(1f))
                    TextButton(onClick = { Prefs.toggleMute(id) }) { Text("Включить") }
                }
            }
        }
    }
}

// ---------- Конфиденциальность ----------

@Composable
fun PrivacyPage() {
    val ctx = LocalContext.current
    val sc = rememberCoroutineScope()
    var s by remember { mutableStateOf<JSONObject?>(null) }
    var blocked by remember { mutableStateOf(emptyList<String>()) }
    var name by remember { mutableStateOf("") }
    suspend fun loadBlocked() {
        val l = Api.blocked()
        l.filter { it !in Api.nicks }.forEach { Api.loadPeer(it) }
        blocked = l
    }
    LaunchedEffect(Unit) {
        runCatching { s = Api.rows("user_settings?user_id=eq.${Api.uid}&select=*").getJSONObject(0) }
        loadBlocked()
    }
    fun put(k: String, v: Boolean) {
        val old = s ?: return
        s = JSONObject(old.toString()).put(k, v)
        sc.launch {
            Api.problem(Api.rest("PATCH", "user_settings?user_id=eq.${Api.uid}", JSONObject().put(k, v), "return=minimal"))
                ?.let { toast(ctx, it); s = old }
        }
    }
    val j = s
    Section("Кто что видит") {
        if (j == null) SettingBlock { Text("Загружаю настройки…") }
        else {
            SwitchRow("Номер телефона", "Виден всем в профиле", j.optBoolean("show_phone")) { put("show_phone", it) }
            SwitchRow("День рождения", "Виден всем в профиле", j.optBoolean("show_birthday")) { put("show_birthday", it) }
            SwitchRow("Писать могут все", "Если выключено, только те, кому вы писали сами", j.optBoolean("allow_messages", true)) { put("allow_messages", it) }
            SwitchRow("Отчёты о прочтении", "Собеседник видит ✓✓", j.optBoolean("read_receipts", true)) { put("read_receipts", it) }
        }
    }
    Section("Почта") {
        SettingBlock { Text("Адрес почты никогда не показывается другим пользователям: она хранится только в защищённом разделе авторизации.", style = MaterialTheme.typography.bodySmall) }
    }
    Section("Это устройство") {
        SwitchRow("Защита экрана", "Запрет снимков экрана и превью в недавних", Prefs.secure) { v -> Prefs.update { secure = v } }
    }
    Section("Чёрный список") {
        SettingBlock {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.lowercase().trim() }, Modifier.weight(1f), singleLine = true, label = { Text("Ник") })
                Button(enabled = name.isNotEmpty(), onClick = {
                    sc.launch {
                        val id = runCatching { Api.findUser(name) }.getOrNull()
                        if (id == null) toast(ctx, "Не найден")
                        else if (id == Api.uid) toast(ctx, "Это вы")
                        else {
                            val e = Api.setBlocked(id, true)
                            if (e != null) toast(ctx, e) else name = ""
                            loadBlocked()
                        }
                    }
                }) { Text("Добавить") }
            }
            if (blocked.isEmpty()) Text("Список пуст", style = MaterialTheme.typography.bodySmall)
        }
        blocked.forEach { id ->
            SettingBlock {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Api.nicks[id] ?: "…", Modifier.weight(1f))
                    TextButton(onClick = { sc.launch { Api.setBlocked(id, false)?.let { toast(ctx, it) }; loadBlocked() } }) { Text("Убрать") }
                }
            }
        }
    }
}

// ---------- Чаты и данные ----------

@Composable
fun DataPage() {
    val ctx = LocalContext.current
    var size by remember { mutableStateOf(ctx.imageLoader.diskCache?.size ?: 0L) }
    Section("Чаты") {
        SwitchRow("Enter отправляет сообщение", "Поле ввода станет однострочным", Prefs.enterSends) { v -> Prefs.update { enterSends = v } }
    }
    Section("Фото") {
        SwitchRow("Загружать фото в чатах", "Если выключено, фото открываются по нажатию", Prefs.autoMedia) { v -> Prefs.update { autoMedia = v } }
        SwitchRow("Сжимать перед отправкой", "JPEG до 1600 точек, Android 9 и новее", Prefs.compress) { v -> Prefs.update { compress = v } }
    }
    Section("Память") {
        SettingBlock {
            Text("Кэш изображений: ${size / 1024 / 1024} МБ")
            OutlinedButton(onClick = {
                ctx.imageLoader.diskCache?.clear(); ctx.imageLoader.memoryCache?.clear(); size = 0L
            }) { Text("Очистить кэш") }
        }
    }
}

// ---------- Аккаунт и устройства ----------

@Composable
fun AccountPage() {
    val ctx = LocalContext.current
    val sc = rememberCoroutineScope()
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var devices by remember { mutableStateOf(emptyList<JSONObject>()) }
    var endAll by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var email by remember { mutableStateOf<String?>(null) }
    var waiting by remember { mutableStateOf<String?>(null) }
    var newEmail by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    suspend fun load() {
        runCatching {
            val a = Api.rows("devices?select=*&order=last_seen.desc")
            devices = List(a.length()) { a.getJSONObject(it) }
        }
    }
    LaunchedEffect(Unit) {
        Api.userInfo()?.let { email = it.first; waiting = it.second }
        load()
    }
    Section("Почта") {
        SettingBlock {
            val real = email?.takeIf { !it.endsWith("@fmessage.app") }
            Text(real ?: "Почта не привязана", style = MaterialTheme.typography.titleMedium)
            Text(
                if (real == null) "Вы входите по нику. Привяжите почту, чтобы входить и по ней. Другим пользователям она не видна."
                else "Вход работает по нику и по почте. Другим пользователям почта не видна.",
                style = MaterialTheme.typography.bodySmall
            )
            val w = waiting
            if (w != null) {
                Text("Код отправлен на $w")
                OutlinedTextField(
                    code, { v -> code = v.filter { it.isDigit() }.take(8) }, Modifier.fillMaxWidth(),
                    singleLine = true, label = { Text("Код из письма") }
                )
                Button(enabled = code.length >= 6, onClick = {
                    sc.launch {
                        val e = Api.confirmEmailChange(w, code)
                        if (e == null) {
                            toast(ctx, "Почта подтверждена"); waiting = null; code = ""
                            Api.userInfo()?.let { email = it.first }
                        } else toast(ctx, e)
                    }
                }) { Text("Подтвердить") }
                TextButton(onClick = { waiting = null; code = "" }) { Text("Отмена") }
            } else {
                OutlinedTextField(
                    newEmail, { v -> newEmail = v.trim().lowercase().take(80) }, Modifier.fillMaxWidth(),
                    singleLine = true, label = { Text("Новая почта") }
                )
                Button(enabled = Api.emailRe.matches(newEmail), onClick = {
                    sc.launch {
                        val e = Api.changeEmail(newEmail)
                        if (e == null) { waiting = newEmail; newEmail = "" } else toast(ctx, e)
                    }
                }) { Text(if (real == null) "Привязать почту" else "Сменить почту") }
            }
        }
    }
    Section("Пароль · ${Api.nick}") {
        SettingBlock {
            OutlinedTextField(pw, { pw = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Новый пароль") }, visualTransformation = PasswordVisualTransformation())
            OutlinedTextField(pw2, { pw2 = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Повторите") }, visualTransformation = PasswordVisualTransformation())
            Button(enabled = pw.length >= 6 && pw == pw2, onClick = {
                sc.launch {
                    val e = Api.changePassword(pw)
                    if (e == null) { pw = ""; pw2 = ""; toast(ctx, "Пароль изменён") } else toast(ctx, e)
                }
            }) { Text("Сменить пароль") }
        }
    }
    Section("Устройства") {
        if (devices.isEmpty()) SettingBlock { Text("Нет данных") }
        devices.forEach { d ->
            val id = d.getString("id")
            val current = id == Api.devId
            SettingBlock {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(d.getString("name") + if (current) " · это устройство" else "")
                        Text(d.optString("platform") + " · " + d.getString("last_seen").take(16).replace('T', ' '), style = MaterialTheme.typography.bodySmall)
                    }
                    if (!current) IconButton(onClick = {
                        sc.launch { Api.problem(Api.rest("DELETE", "devices?id=eq.$id", null, "return=minimal"))?.let { toast(ctx, it) }; load() }
                    }) { Icon(Icons.Outlined.Delete, "Выйти на устройстве") }
                }
            }
        }
        SettingBlock { OutlinedButton(onClick = { endAll = true }) { Text("Завершить все другие сеансы") } }
    }
    Section("Опасная зона") {
        SettingBlock {
            Text("Удаление аккаунта стирает профиль, сообщения и подарки без восстановления")
            Button(
                onClick = { typed = ""; delete = true },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)
            ) { Text("Удалить аккаунт") }
        }
    }
    if (endAll) Confirm("Завершить другие сеансы?", "На всех остальных устройствах придётся войти заново.", "Завершить", { endAll = false }) {
        sc.launch { toast(ctx, Api.endOtherSessions() ?: "Готово"); load() }
    }
    if (delete) AlertDialog(
        onDismissRequest = { delete = false }, title = { Text("Удалить аккаунт?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Введите свой ник, чтобы подтвердить")
                OutlinedTextField(typed, { typed = it.lowercase().trim() }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(enabled = typed == Api.nick, onClick = {
                delete = false
                sc.launch {
                    val e = Api.problem(Api.rest("POST", "rpc/delete_account", JSONObject()))
                    if (e == null) Api.logout() else toast(ctx, e)
                }
            }) { Text("Удалить навсегда", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { delete = false }) { Text("Отмена") } }
    )
}

// ---------- Поддержка и о приложении ----------

@Composable
fun SupportPage() {
    var sub by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var mine by remember { mutableStateOf(emptyList<JSONObject>()) }
    val sc = rememberCoroutineScope()
    val ctx = LocalContext.current
    suspend fun load() {
        runCatching {
            val a = Api.rows("support_tickets?user_id=eq.${Api.uid}&select=*&order=id.desc")
            mine = List(a.length()) { a.getJSONObject(it) }
        }
    }
    LaunchedEffect(Unit) { load() }
    Section("Новое обращение") {
        SettingBlock {
            OutlinedTextField(sub, { sub = it.take(100) }, Modifier.fillMaxWidth(), label = { Text("Тема") }, singleLine = true)
            OutlinedTextField(body, { body = it.take(2000) }, Modifier.fillMaxWidth(), label = { Text("Сообщение") }, minLines = 3)
            Button(enabled = sub.isNotBlank() && body.isNotBlank(), onClick = {
                sc.launch {
                    val e = Api.problem(Api.rest("POST", "support_tickets", JSONObject().put("subject", sub.trim()).put("body", body.trim()), "return=minimal"))
                    if (e == null) { sub = ""; body = ""; toast(ctx, "Обращение отправлено"); load() } else toast(ctx, e)
                }
            }) { Text("Отправить") }
        }
    }
    Section("Мои обращения") {
        if (mine.isEmpty()) SettingBlock { Text("Пока нет") }
        mine.forEach { t ->
            SettingBlock {
                Text(t.getString("subject"), style = MaterialTheme.typography.titleMedium)
                Text(t.getString("body"))
                Text(
                    (if (t.getString("status") == "open") "Открыто" else "Закрыто") + " · " + t.getString("created_at").take(10),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
fun AboutPage() {
    val ctx = LocalContext.current
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
    HeroCard(Icons.Outlined.Info, "fMessage", "версия $version")
    Section("Обновления") {
        SettingBlock {
            Button(onClick = { open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/FaraonTT/fmessage/releases"))) }) { Text("Скачать свежую сборку") }
            OutlinedButton(onClick = { open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/FaraonTT/fmessage"))) }) { Text("Исходный код") }
        }
    }
}

// ---------- Страницы ----------

@Composable
fun PageHost(page: String, onBack: () -> Unit) {
    val title = when (page) {
        "look" -> "Кастомизация"
        "design" -> "Дизайн (fThemes)"
        "fonts" -> "Шрифт"
        "notif" -> "Уведомления"
        "privacy" -> "Конфиденциальность"
        "data" -> "Чаты и данные"
        "account" -> "Аккаунт и устройства"
        "support" -> "Поддержка"
        "about" -> "О приложении"
        "premium" -> "fPremium"
        "stars" -> "fStars"
        else -> "Вопросы о fMessage"
    }
    Scaffold(containerColor = Color.Transparent, topBar = {
        TopAppBar(
            title = { Text(title) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } }
        )
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when (page) {
                "look" -> LookPage()
                "design" -> DesignPage()
                "fonts" -> FontsPage()
                "notif" -> NotifPage()
                "privacy" -> PrivacyPage()
                "data" -> DataPage()
                "account" -> AccountPage()
                "support" -> SupportPage()
                "about" -> AboutPage()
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
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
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
            headlineContent = { Text("Часы работы") }, supportingContent = { Text("Дни недели и время в профиле") },
            leadingContent = { IconBadge(Icons.Outlined.Schedule) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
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
