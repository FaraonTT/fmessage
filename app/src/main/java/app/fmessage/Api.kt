package app.fmessage

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

data class Msg(
    val id: Long, val from: String, val to: String, val body: String, val at: String,
    val readAt: String? = null, val replyTo: Long? = null, val image: String? = null, val edited: Boolean = false,
    val gift: String? = null, val giftPrice: Int = 0
)

data class ChatPreview(val peer: String, val last: Msg, val unread: Int)

/** Сохранённый на устройстве аккаунт (токены лежат только в SharedPreferences) */
data class Acc(val uid: String, val nick: String, val premium: Boolean)

class Profile(private val j: JSONObject) {
    fun str(k: String): String? = if (j.isNull(k)) null else j.optString(k).ifEmpty { null }
    fun long(k: String): Long? = if (j.isNull(k)) null else j.optLong(k)
    val premium: Boolean get() = j.optBoolean("is_premium")
    val stars: Int get() = j.optInt("stars")
    val hours: JSONObject? get() = j.optJSONObject("work_hours")
}

/** Итог входа или регистрации */
sealed interface AuthRes {
    object Ok : AuthRes
    /** почта ещё не подтверждена: нужен код из письма */
    data class Code(val email: String) : AuthRes
    data class Fail(val msg: String) : AuthRes
}

object Api {
    const val URL = "https://rcyyqhdpugcksoxefurm.supabase.co"
    const val KEY = "sb_publishable_6OvkfU7HTxMpDJLg2hXiJA_s-atiT0f"
    /** сколько аккаунтов может занять одно устройство (то же число в SQL v15) */
    const val ACCOUNTS_PER_DEVICE = 4
    private const val MSG_COLS = "id,sender,receiver,body,created_at,read_at,reply_to,image_url,edited_at,gift_id,gift_price"
    val emailRe = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+[.][A-Za-z]{2,}$")
    private val http = OkHttpClient()
    private lateinit var p: SharedPreferences
    var token = ""
    var refresh = ""
    var uid = ""
    var nick = ""
    var devId = ""
    /** отпечаток устройства: SHA-256 от ANDROID_ID (IMEI обычному приложению недоступен с Android 10) */
    var hw = ""
    val nicks = mutableStateMapOf<String, String>()
    val avatars = mutableStateMapOf<String, String?>()
    val handles = mutableStateMapOf<String, Handles>()
    val giftTitles = mutableStateMapOf<String, String>()
    var theme by mutableStateOf("system")
    var dynamic by mutableStateOf(true)
    var accent by mutableStateOf("violet")
    /** растёт при каждом выходе: экран следит за этим, даже если выход случился в фоне */
    var sessionEnds by mutableStateOf(0)
    /** растёт при смене активного аккаунта: экраны пересоздаются и загружают данные заново */
    var accountEpoch by mutableStateOf(0)
    /** все аккаунты этого устройства (активный тоже) */
    var accounts by mutableStateOf<List<Acc>>(emptyList())

    /** Не более 4 аккаунтов на устройство; проверяется и в приложении, и на сервере (device_claim) */
    val accountLimit: Int get() = ACCOUNTS_PER_DEVICE

    fun init(c: Context) {
        if (::p.isInitialized) return
        p = c.applicationContext.getSharedPreferences("s", 0)
        token = p.getString("t", "")!!
        refresh = p.getString("r", "")!!
        uid = p.getString("u", "")!!
        nick = p.getString("n", "")!!
        devId = p.getString("dev", "")!!
        theme = p.getString("theme", "system")!!
        dynamic = p.getBoolean("dyn", true)
        accent = p.getString("acc", "violet")!!
        hw = deviceHash(c)
        // старые версии хранили один аккаунт: переносим его в список
        val a = readAccs()
        if (a.length() == 0 && uid.isNotEmpty() && token.isNotEmpty()) upsert() else writeAccs(a)
    }

    /** SHA-256 от ANDROID_ID; если такого нет (эмуляторы с бракованным значением), случайный код, запомненный на устройстве */
    private fun deviceHash(c: Context): String {
        val raw = runCatching { Settings.Secure.getString(c.applicationContext.contentResolver, Settings.Secure.ANDROID_ID) }.getOrNull()
            ?.takeIf { it.isNotBlank() && it != "9774d56d682e549c" }
            ?: p.getString("hw0", null)
            ?: java.util.UUID.randomUUID().toString().also { p.edit().putString("hw0", it).apply() }
        return MessageDigest.getInstance("SHA-256").digest(("fmessage:" + raw).toByteArray()).joinToString("") { "%02x".format(it) }
    }

    fun setLook(t: String = theme, d: Boolean = dynamic, a: String = accent) {
        theme = t; dynamic = d; accent = a
        p.edit().putString("theme", t).putBoolean("dyn", d).putString("acc", a).apply()
    }

    // ---- несколько аккаунтов ----
    private fun readAccs(): JSONArray = runCatching { JSONArray(p.getString("accs", "[]")) }.getOrDefault(JSONArray())

    private fun writeAccs(a: JSONArray) {
        p.edit().putString("accs", a.toString()).apply()
        accounts = List(a.length()) {
            val o = a.getJSONObject(it)
            Acc(o.getString("u"), o.getString("n"), o.optBoolean("p"))
        }
    }

    /** Записывает текущий аккаунт (токены, ник, устройство) в список */
    @Synchronized
    private fun upsert() {
        if (uid.isEmpty() || token.isEmpty()) return
        val a = readAccs()
        var found = false
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            if (o.getString("u") == uid) {
                o.put("n", nick).put("t", token).put("r", refresh).put("d", devId)
                found = true
            }
        }
        if (!found) a.put(JSONObject().put("u", uid).put("n", nick).put("t", token).put("r", refresh).put("d", devId).put("p", false))
        writeAccs(a)
    }

    private fun activate(o: JSONObject) {
        token = o.getString("t"); refresh = o.getString("r"); uid = o.getString("u"); nick = o.getString("n"); devId = o.optString("d")
        p.edit().putString("t", token).putString("r", refresh).putString("u", uid).putString("n", nick).putString("dev", devId).apply()
    }

    /** Переключает активный аккаунт; экраны перезагрузятся по accountEpoch */
    @Synchronized
    fun switchTo(id: String): Boolean {
        if (id == uid) return true
        upsert()
        val a = readAccs()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            if (o.getString("u") == id) {
                nicks.clear(); avatars.clear(); handles.clear(); giftTitles.clear()
                activate(o)
                accountEpoch++
                return true
            }
        }
        return false
    }

    /** Запоминает, есть ли у активного аккаунта fPremium */
    @Synchronized
    fun setPremium(on: Boolean) {
        val a = readAccs()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            if (o.getString("u") == uid) o.put("p", on)
        }
        writeAccs(a)
    }

    private fun save() {
        p.edit().putString("t", token).putString("r", refresh).putString("u", uid).putString("n", nick).apply()
        upsert()
    }

    /** Выход из активного аккаунта: если есть другие, приложение переключается на следующий */
    @Synchronized
    fun logout() {
        val gone = uid
        nicks.clear(); avatars.clear(); handles.clear(); giftTitles.clear()
        val rest = JSONArray()
        val a = readAccs()
        for (i in 0 until a.length()) if (a.getJSONObject(i).getString("u") != gone) rest.put(a.getJSONObject(i))
        if (gone.isNotEmpty() && rest.length() > 0) {
            writeAccs(rest)
            activate(rest.getJSONObject(0))
            accountEpoch++
        } else {
            writeAccs(JSONArray())
            token = ""; refresh = ""; uid = ""; nick = ""; devId = ""
            p.edit().putString("t", "").putString("r", "").putString("u", "").putString("n", "").remove("dev").apply()
            sessionEnds++
        }
    }

    private fun req(m: String, path: String, body: JSONObject?, auth: Boolean, extra: Map<String, String>): Pair<Int, String> {
        val b = Request.Builder().url(URL + path).header("apikey", KEY)
        if (auth && token.isNotEmpty()) b.header("Authorization", "Bearer $token")
        extra.forEach { (k, v) -> b.header(k, v) }
        b.method(m, if (m == "GET") null else (body?.toString() ?: "").toRequestBody("application/json".toMediaType()))
        return http.newCall(b.build()).execute().use { it.code to it.body.string() }
    }

    private fun call(m: String, path: String, body: JSONObject? = null, extra: Map<String, String> = emptyMap()): Pair<Int, String> {
        val used = token
        var r = req(m, path, body, true, extra)
        if (r.first == 401 && refresh.isNotEmpty() && doRefresh(used)) r = req(m, path, body, true, extra)
        return r
    }

    // экран и фоновая служба могут обновлять токен одновременно, а refresh-токен одноразовый
    @Synchronized
    private fun doRefresh(used: String): Boolean {
        if (token != used) return token.isNotEmpty()
        val r = req("POST", "/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", refresh), false, emptyMap())
        if (r.first !in 200..299) {
            if (r.first in 400..403) logout()
            return false
        }
        val j = JSONObject(r.second)
        token = j.getString("access_token"); refresh = j.getString("refresh_token"); save()
        return true
    }

    private fun err(s: String): String = try {
        val j = JSONObject(s)
        j.optString("msg").ifEmpty { j.optString("error_description").ifEmpty { j.optString("message") } }
    } catch (e: Exception) { s }

    private fun authError(r: Pair<Int, String>): String {
        val e = err(r.second)
        val l = e.lowercase()
        return when {
            r.first == 429 || "rate limit" in l -> "Слишком много попыток. Подождите немного"
            "invalid login" in l -> "Неверный логин или пароль"
            "already registered" in l || "already been registered" in l -> "Этот ник уже зарегистрирован"
            "database error" in l -> "Ник занят или недопустим"
            "expired" in l || ("invalid" in l && "token" in l) -> "Неверный или просроченный код"
            "password" in l && "should" in l -> "Пароль слишком простой"
            "unable to validate email" in l || "invalid format" in l -> "Некорректная почта"
            e.isEmpty() -> "Ошибка ${r.first}"
            else -> e
        }
    }

    /**
     * Занимает место на этом устройстве для аккаунта текущего токена (RPC device_claim, SQL v15).
     * null = место есть, иначе текст «Устройство заняло 4/4 аккаунтов». Если SQL v15 ещё не выполнен
     * или сервер недоступен, работает только локальный лимит.
     */
    private fun claimDevice(): String? = try {
        val r = call("POST", "/rest/v1/rpc/device_claim", JSONObject().put("p_hw", hw))
        if (r.first !in 200..299) null
        else JSONObject(r.second).let {
            if (it.optBoolean("ok", true)) null
            else it.optString("error").ifEmpty { "Устройство заняло $ACCOUNTS_PER_DEVICE/$ACCOUNTS_PER_DEVICE аккаунтов" }
        }
    } catch (e: Exception) { null }

    /** Освобождает место активного аккаунта на этом устройстве */
    private fun releaseDevice() {
        runCatching { call("POST", "/rest/v1/rpc/device_release", JSONObject().put("p_hw", hw)) }
    }

    /** Принимает ответ с сеансом: сохраняет токены и подтягивает ник из профиля. При неудаче возвращает прежний аккаунт */
    private fun grant(r: Pair<Int, String>): AuthRes {
        if (r.first !in 200..299) return AuthRes.Fail(authError(r))
        val j = JSONObject(r.second)
        if (!j.has("access_token")) return AuthRes.Fail("Сервер не выдал сеанс")
        val pt = token; val pr = refresh; val pu = uid; val pn = nick
        token = j.getString("access_token"); refresh = j.getString("refresh_token")
        uid = j.getJSONObject("user").getString("id")
        val a = runCatching { JSONArray(call("GET", "/rest/v1/profiles?id=eq.$uid&select=nick").second) }.getOrNull()
        if (a == null || a.length() == 0) {
            token = pt; refresh = pr; uid = pu; nick = pn
            return AuthRes.Fail("Профиль не найден. Выполнен ли SQL v8?")
        }
        // не более 4 аккаунтов на устройство: проверка на сервере, чтобы очистка данных или переустановка не сбрасывали счётчик
        val full = claimDevice()
        if (full != null) {
            runCatching { call("POST", "/auth/v1/logout?scope=local") }
            token = pt; refresh = pr; uid = pu; nick = pn
            return AuthRes.Fail(full)
        }
        nick = a.getJSONObject(0).getString("nick")
        if (uid != pu) {
            // устройство принадлежало прежнему аккаунту: для этого зарегистрируется новое
            devId = ""; p.edit().remove("dev").apply()
            nicks.clear(); avatars.clear(); handles.clear(); giftTitles.clear()
        }
        save()
        return AuthRes.Ok
    }

    /** Регистрация только по нику и паролю: служебная почта ник@fmessage.app (в Supabase должно быть выключено Confirm email) */
    suspend fun signUp(n: String, pw: String): AuthRes = withContext(Dispatchers.IO) {
        try {
            val email = "$n@fmessage.app"
            val free = req("POST", "/rest/v1/rpc/nick_free", JSONObject().put("p_nick", n), false, emptyMap())
            if (free.first in 200..299 && free.second.trim() == "false") return@withContext AuthRes.Fail("Ник занят или недопустим")
            val body = JSONObject().put("email", email).put("password", pw).put("data", JSONObject().put("nick", n))
            val r = req("POST", "/auth/v1/signup", body, false, emptyMap())
            when {
                r.first !in 200..299 -> AuthRes.Fail(authError(r))
                JSONObject(r.second).has("access_token") -> grant(r)
                else -> AuthRes.Code(email) // Confirm email включён в Supabase
            }
        } catch (e: Exception) { AuthRes.Fail("Нет сети") }
    }

    /** Вход по нику или почте. Ник проверяется на сервере (login_email), почта отдаётся только при верном пароле */
    suspend fun login(who: String, pw: String): AuthRes = withContext(Dispatchers.IO) {
        try {
            var email = who.trim().lowercase()
            if ('@' !in email) {
                val r = req("POST", "/rest/v1/rpc/login_email", JSONObject().put("p_nick", email).put("p_password", pw), false, emptyMap())
                if (r.first !in 200..299) return@withContext AuthRes.Fail(problem(r) ?: "Ошибка")
                val j = JSONObject(r.second)
                if (j.has("error")) return@withContext AuthRes.Fail(j.getString("error"))
                email = j.getString("email")
            }
            val body = JSONObject().put("email", email).put("password", pw)
            val r = req("POST", "/auth/v1/token?grant_type=password", body, false, emptyMap())
            if (r.first == 400 && err(r.second).contains("not confirmed", true)) AuthRes.Code(email) else grant(r)
        } catch (e: Exception) { AuthRes.Fail("Нет сети") }
    }

    /** Подтверждение почты кодом из письма; при успехе сразу входит */
    suspend fun verifySignup(email: String, code: String): AuthRes = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("type", "signup").put("email", email).put("token", code)
            grant(req("POST", "/auth/v1/verify", body, false, emptyMap()))
        } catch (e: Exception) { AuthRes.Fail("Нет сети") }
    }

    suspend fun resendSignup(email: String): String? = withContext(Dispatchers.IO) {
        try {
            val r = req("POST", "/auth/v1/resend", JSONObject().put("type", "signup").put("email", email), false, emptyMap())
            if (r.first in 200..299) null else authError(r)
        } catch (e: Exception) { "Нет сети" }
    }

    // ---- аккаунт и сеансы ----
    suspend fun changePassword(pw: String): String? = withContext(Dispatchers.IO) {
        try {
            val r = call("PUT", "/auth/v1/user", JSONObject().put("password", pw))
            if (r.first in 200..299) null else err(r.second).ifEmpty { "Ошибка ${r.first}" }
        } catch (e: Exception) { "Нет сети" }
    }

    /** Почта аккаунта и адрес, ожидающий подтверждения (видны только владельцу) */
    suspend fun userInfo(): Pair<String?, String?>? = withContext(Dispatchers.IO) {
        runCatching {
            val r = call("GET", "/auth/v1/user")
            if (r.first !in 200..299) null
            else JSONObject(r.second).let { it.optString("email").ifEmpty { null } to it.optString("new_email").ifEmpty { null } }
        }.getOrNull()
    }

    /** Привязка или смена почты: на новый адрес приходит код */
    suspend fun changeEmail(email: String): String? = withContext(Dispatchers.IO) {
        try {
            val r = call("PUT", "/auth/v1/user", JSONObject().put("email", email))
            if (r.first in 200..299) null else authError(r)
        } catch (e: Exception) { "Нет сети" }
    }

    suspend fun confirmEmailChange(email: String, code: String): String? = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("type", "email_change").put("email", email).put("token", code)
            val r = req("POST", "/auth/v1/verify", body, false, emptyMap())
            if (r.first !in 200..299) authError(r)
            else {
                val j = JSONObject(r.second)
                if (j.has("access_token") && j.has("refresh_token")) {
                    token = j.getString("access_token"); refresh = j.getString("refresh_token"); save()
                }
                null
            }
        } catch (e: Exception) { "Нет сети" }
    }

    /** Отзывает все сеансы, кроме текущего */
    suspend fun endOtherSessions(): String? = withContext(Dispatchers.IO) {
        try {
            val r = call("POST", "/auth/v1/logout?scope=others")
            if (r.first !in 200..299) err(r.second).ifEmpty { "Ошибка ${r.first}" }
            else {
                if (devId.isNotEmpty()) call("DELETE", "/rest/v1/devices?id=neq.$devId")
                null
            }
        } catch (e: Exception) { "Нет сети" }
    }

    /** Выход по кнопке: убирает устройство из списка, освобождает место и отзывает сеанс; локально выходит в любом случае */
    suspend fun signOut() {
        withContext(Dispatchers.IO) {
            runCatching {
                if (devId.isNotEmpty()) call("DELETE", "/rest/v1/devices?id=eq.$devId")
                releaseDevice()
                call("POST", "/auth/v1/logout?scope=local")
            }
        }
        logout()
    }

    /** true, если это устройство удалили из списка с другого телефона */
    suspend fun revoked(): Boolean {
        val id = devId
        if (id.isEmpty()) return false
        val r = rest("GET", "devices?id=eq.$id&select=id")
        return r.first == 200 && r.second.trim() == "[]" && id == devId
    }

    // ---- общий REST-доступ для экранов ----
    suspend fun rest(m: String, path: String, body: JSONObject? = null, prefer: String? = null): Pair<Int, String> =
        withContext(Dispatchers.IO) {
            try {
                call(m, "/rest/v1/$path", body, if (prefer != null) mapOf("Prefer" to prefer) else emptyMap())
            } catch (e: Exception) { 0 to "" }
        }

    suspend fun rows(path: String): JSONArray = JSONArray(rest("GET", path).second)

    /** null = успех, иначе текст ошибки (в том числе сообщения серверных проверок) */
    fun problem(r: Pair<Int, String>): String? {
        if (r.first in 200..299) return null
        if (r.first == 0) return "Нет сети"
        val j = runCatching { JSONObject(r.second) }.getOrNull()
        val msg = j?.optString("message").orEmpty()
        return when {
            j?.optString("code") == "23505" -> "Уже занято"
            j?.optString("code") == "42501" -> "Нет прав"
            msg.isNotEmpty() -> msg
            else -> "Ошибка ${r.first}"
        }
    }

    suspend fun profile(): Profile? =
        runCatching { Profile(rows("profile_view?id=eq.$uid&select=*").getJSONObject(0)) }.getOrNull()

    suspend fun upload(name: String, bytes: ByteArray, mime: String): String? = withContext(Dispatchers.IO) {
        try {
            val rq = Request.Builder().url("$URL/storage/v1/object/profile-media/$uid/$name")
                .header("apikey", KEY).header("Authorization", "Bearer $token").header("x-upsert", "true")
                .post(bytes.toRequestBody(mime.toMediaType())).build()
            http.newCall(rq).execute().use {
                if (it.isSuccessful) "$URL/storage/v1/object/public/profile-media/$uid/$name" else null
            }
        } catch (e: Exception) { null }
    }

    suspend fun registerDevice() {
        runCatching {
            if (revoked()) {
                logout()
            } else {
                // аккаунты, вошедшие до обновления, занимают место на устройстве при первом запуске
                withContext(Dispatchers.IO) { claimDevice() }
                if (devId.isNotEmpty()) {
                    rest("PATCH", "devices?id=eq.$devId", JSONObject().put("last_seen", java.time.Instant.now().toString()), "return=minimal")
                } else {
                    val r = rest("POST", "devices", JSONObject().put("name", Build.MODEL).put("platform", "Android ${Build.VERSION.RELEASE}"), "return=representation")
                    val id = JSONArray(r.second).getJSONObject(0).getString("id")
                    devId = id; p.edit().putString("dev", id).apply()
                    upsert()
                }
            }
        }
    }

    // ---- чаты ----
    private fun parse(s: String): List<Msg> {
        val a = JSONArray(s)
        return List(a.length()) {
            val o = a.getJSONObject(it)
            Msg(
                o.getLong("id"), o.getString("sender"), o.getString("receiver"), o.getString("body"), o.optString("created_at"),
                if (o.isNull("read_at")) null else o.getString("read_at"),
                if (o.isNull("reply_to")) null else o.getLong("reply_to"),
                if (o.isNull("image_url")) null else o.getString("image_url"),
                !o.isNull("edited_at"),
                if (o.isNull("gift_id")) null else o.getString("gift_id"),
                o.optInt("gift_price")
            )
        }
    }

    /** GET, который при неудаче бросает исключение с понятным текстом */
    private fun fetch(path: String): String {
        val r = try { call("GET", path) } catch (e: Exception) { throw Exception("Нет сети") }
        problem(r)?.let { throw Exception(it) }
        return r.second
    }

    private fun remember(o: JSONObject) {
        val id = o.getString("id")
        nicks[id] = o.getString("nick")
        avatars[id] = if (o.isNull("avatar_url")) null else o.getString("avatar_url")
    }

    private fun firstRow(path: String): JSONObject? {
        val a = JSONArray(call("GET", path).second)
        return if (a.length() == 0) null else a.getJSONObject(0)
    }

    /** Имена пользователей: основное и коллекционные, которыми владеют эти люди */
    suspend fun loadHandles(ids: List<String>) {
        if (ids.isEmpty()) return
        withContext(Dispatchers.IO) {
            runCatching {
                val list = ids.joinToString(",")
                val pr = JSONArray(fetch("/rest/v1/profiles?id=in.($list)&select=id,username"))
                val co = JSONArray(fetch("/rest/v1/collectible_usernames?owner_id=in.($list)&select=name,owner_id&order=name"))
                val owned = HashMap<String, MutableList<String>>()
                for (i in 0 until co.length()) {
                    val o = co.getJSONObject(i)
                    if (!o.isNull("owner_id")) owned.getOrPut(o.getString("owner_id")) { mutableListOf() }.add(o.getString("name"))
                }
                for (i in 0 until pr.length()) {
                    val o = pr.getJSONObject(i)
                    val id = o.getString("id")
                    val main = if (o.isNull("username")) null else o.getString("username")
                    val mine = owned[id].orEmpty()
                    handles[id] = Handles(main, mine.filter { !it.equals(main, true) }, main != null && mine.any { it.equals(main, true) })
                }
            }
        }
    }

    /** Поиск по нику или коллекционному имени */
    suspend fun findUser(input: String): String? = withContext(Dispatchers.IO) {
        val n = input.trim().removePrefix("@").lowercase()
        if (!Regex("^[a-z0-9_]{3,20}$").matches(n)) return@withContext null
        val byNick = firstRow("/rest/v1/profiles?nick=eq.$n&select=id,nick,avatar_url")
        if (byNick != null) {
            remember(byNick)
            return@withContext byNick.getString("id")
        }
        val owned = firstRow("/rest/v1/collectible_usernames?name=eq.$n&select=owner_id")
        if (owned == null || owned.isNull("owner_id")) return@withContext null
        val id = owned.getString("owner_id")
        loadPeer(id)
        id
    }

    /** Подгружает ник, аватарку и имена собеседника (например, когда чат открыт из чужого профиля) */
    suspend fun loadPeer(id: String) {
        withContext(Dispatchers.IO) {
            runCatching {
                val a = JSONArray(call("GET", "/rest/v1/profiles?id=eq.$id&select=id,nick,avatar_url").second)
                if (a.length() > 0) remember(a.getJSONObject(0))
            }
        }
        loadHandles(listOf(id))
    }

    /** До какого сообщения прочитан каждый чат (нужно, когда отчёты о прочтении выключены) */
    private fun readMarks(): Map<String, Long> = runCatching {
        val a = JSONArray(call("GET", "/rest/v1/chat_reads?select=peer_id,last_id").second)
        (0 until a.length()).associate { a.getJSONObject(it).getString("peer_id") to a.getJSONObject(it).getLong("last_id") }
    }.getOrDefault(emptyMap())

    suspend fun chats(): List<ChatPreview> = withContext(Dispatchers.IO) {
        val list = parse(fetch("/rest/v1/messages?or=(sender.eq.$uid,receiver.eq.$uid)&order=id.desc&limit=500&select=$MSG_COLS"))
        val reads = readMarks()
        val last = LinkedHashMap<String, Msg>()
        val unread = HashMap<String, Int>()
        list.forEach {
            val peer = if (it.from == uid) it.to else it.from
            if (peer !in last) last[peer] = it
            if (it.to == uid && it.readAt == null && it.id > (reads[peer] ?: 0L)) unread[peer] = (unread[peer] ?: 0) + 1
        }
        val miss = last.keys.filter { it !in avatars || it !in nicks }
        if (miss.isNotEmpty()) {
            val a = JSONArray(fetch("/rest/v1/profiles?id=in.(${miss.joinToString(",")})&select=id,nick,avatar_url"))
            for (i in 0 until a.length()) remember(a.getJSONObject(i))
        }
        loadHandles(last.keys.filter { it !in handles })
        last.map { ChatPreview(it.key, it.value, unread[it.key] ?: 0) }
    }

    suspend fun thread(peer: String): List<Msg> = withContext(Dispatchers.IO) {
        val q = "or=(and(sender.eq.$uid,receiver.eq.$peer),and(sender.eq.$peer,receiver.eq.$uid))"
        val list = parse(fetch("/rest/v1/messages?$q&order=id.desc&limit=300&select=$MSG_COLS")).reversed()
        if (list.any { it.gift != null && it.gift !in giftTitles }) runCatching {
            val a = JSONArray(call("GET", "/rest/v1/gifts?select=id,title").second)
            for (i in 0 until a.length()) giftTitles[a.getJSONObject(i).getString("id")] = a.getJSONObject(i).getString("title")
        }
        list
    }

    /** Входящие новее after; null при ошибке */
    suspend fun incoming(after: Long): List<Msg>? = withContext(Dispatchers.IO) {
        runCatching { parse(fetch("/rest/v1/messages?receiver=eq.$uid&id=gt.$after&order=id.asc&limit=50&select=$MSG_COLS")) }.getOrNull()
    }

    suspend fun lastIncomingId(): Long? = withContext(Dispatchers.IO) {
        runCatching {
            parse(fetch("/rest/v1/messages?receiver=eq.$uid&order=id.desc&limit=1&select=$MSG_COLS")).firstOrNull()?.id ?: 0L
        }.getOrNull()
    }

    suspend fun send(peer: String, text: String, replyTo: Long? = null, image: String? = null): Boolean = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("sender", uid).put("receiver", peer).put("body", text)
            if (replyTo != null && replyTo > 0) body.put("reply_to", replyTo)
            if (image != null) body.put("image_url", image)
            call("POST", "/rest/v1/messages", body, mapOf("Prefer" to "return=minimal")).first in 200..299
        } catch (e: Exception) { false }
    }

    suspend fun markRead(peer: String) { rest("POST", "rpc/mark_read", JSONObject().put("p_peer", peer)) }

    suspend fun editMessage(id: Long, text: String) = rest("POST", "rpc/edit_message", JSONObject().put("p_id", id).put("p_body", text))

    suspend fun deleteMessage(id: Long) = rest("DELETE", "messages?id=eq.$id", null, "return=minimal")

    // ---- чёрный список ----
    suspend fun blocked(): List<String> = runCatching {
        val a = rows("blocked_users?select=blocked_id&order=created_at")
        List(a.length()) { a.getJSONObject(it).getString("blocked_id") }
    }.getOrDefault(emptyList())

    suspend fun setBlocked(id: String, on: Boolean): String? = problem(
        if (on) rest("POST", "blocked_users", JSONObject().put("blocked_id", id), "return=minimal")
        else rest("DELETE", "blocked_users?blocked_id=eq.$id", null, "return=minimal")
    )
}
