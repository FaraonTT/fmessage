package app.fmessage

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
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

data class Msg(
    val id: Long, val from: String, val to: String, val body: String, val at: String,
    val readAt: String? = null, val replyTo: Long? = null, val image: String? = null, val edited: Boolean = false,
    val gift: String? = null, val giftPrice: Int = 0
)

data class ChatPreview(val peer: String, val last: Msg, val unread: Int)

class Profile(private val j: JSONObject) {
    fun str(k: String): String? = if (j.isNull(k)) null else j.optString(k).ifEmpty { null }
    fun long(k: String): Long? = if (j.isNull(k)) null else j.optLong(k)
    val premium: Boolean get() = j.optBoolean("is_premium")
    val stars: Int get() = j.optInt("stars")
    val hours: JSONObject? get() = j.optJSONObject("work_hours")
}

object Api {
    const val URL = "https://rcyyqhdpugcksoxefurm.supabase.co"
    const val KEY = "sb_publishable_6OvkfU7HTxMpDJLg2hXiJA_s-atiT0f"
    private const val MSG_COLS = "id,sender,receiver,body,created_at,read_at,reply_to,image_url,edited_at,gift_id,gift_price"
    private val http = OkHttpClient()
    private lateinit var p: SharedPreferences
    var token = ""
    var refresh = ""
    var uid = ""
    var nick = ""
    var devId = ""
    val nicks = mutableStateMapOf<String, String>()
    val avatars = mutableStateMapOf<String, String?>()
    val giftTitles = mutableStateMapOf<String, String>()
    var theme by mutableStateOf("system")
    var dynamic by mutableStateOf(true)
    var accent by mutableStateOf("violet")

    fun init(c: Context) {
        p = c.getSharedPreferences("s", 0)
        token = p.getString("t", "")!!
        refresh = p.getString("r", "")!!
        uid = p.getString("u", "")!!
        nick = p.getString("n", "")!!
        devId = p.getString("dev", "")!!
        theme = p.getString("theme", "system")!!
        dynamic = p.getBoolean("dyn", true)
        accent = p.getString("acc", "violet")!!
    }

    fun setLook(t: String = theme, d: Boolean = dynamic, a: String = accent) {
        theme = t; dynamic = d; accent = a
        p.edit().putString("theme", t).putBoolean("dyn", d).putString("acc", a).apply()
    }

    private fun save() {
        p.edit().putString("t", token).putString("r", refresh).putString("u", uid).putString("n", nick).apply()
    }

    fun logout() {
        token = ""; refresh = ""; uid = ""; nick = ""; devId = ""
        nicks.clear(); avatars.clear()
        save(); p.edit().remove("dev").apply()
    }

    private fun req(m: String, path: String, body: JSONObject?, auth: Boolean, extra: Map<String, String>): Pair<Int, String> {
        val b = Request.Builder().url(URL + path).header("apikey", KEY)
        if (auth && token.isNotEmpty()) b.header("Authorization", "Bearer $token")
        extra.forEach { (k, v) -> b.header(k, v) }
        b.method(m, if (m == "GET") null else (body?.toString() ?: "").toRequestBody("application/json".toMediaType()))
        return http.newCall(b.build()).execute().use { it.code to it.body.string() }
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
            if (devId.isNotEmpty()) {
                rest("PATCH", "devices?id=eq.$devId", JSONObject().put("last_seen", java.time.Instant.now().toString()), "return=minimal")
            } else {
                val r = rest("POST", "devices", JSONObject().put("name", Build.MODEL).put("platform", "Android ${Build.VERSION.RELEASE}"), "return=representation")
                val id = JSONArray(r.second).getJSONObject(0).getString("id")
                devId = id; p.edit().putString("dev", id).apply()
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

    private fun remember(o: JSONObject) {
        val id = o.getString("id")
        nicks[id] = o.getString("nick")
        avatars[id] = if (o.isNull("avatar_url")) null else o.getString("avatar_url")
    }

    private fun firstRow(path: String): JSONObject? {
        val a = JSONArray(call("GET", path).second)
        return if (a.length() == 0) null else a.getJSONObject(0)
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

    /** Подгружает ник и аватарку собеседника (например, когда чат открыт из чужого профиля) */
    suspend fun loadPeer(id: String) {
        withContext(Dispatchers.IO) {
            runCatching {
                val a = JSONArray(call("GET", "/rest/v1/profiles?id=eq.$id&select=id,nick,avatar_url").second)
                if (a.length() > 0) remember(a.getJSONObject(0))
            }
        }
    }

    suspend fun chats(): List<ChatPreview> = withContext(Dispatchers.IO) {
        val r = call("GET", "/rest/v1/messages?or=(sender.eq.$uid,receiver.eq.$uid)&order=id.desc&limit=500&select=$MSG_COLS")
        val last = LinkedHashMap<String, Msg>()
        val unread = HashMap<String, Int>()
        parse(r.second).forEach {
            val peer = if (it.from == uid) it.to else it.from
            if (peer !in last) last[peer] = it
            if (it.to == uid && it.readAt == null) unread[peer] = (unread[peer] ?: 0) + 1
        }
        val miss = last.keys.filter { it !in avatars || it !in nicks }
        if (miss.isNotEmpty()) {
            val a = JSONArray(call("GET", "/rest/v1/profiles?id=in.(${miss.joinToString(",")})&select=id,nick,avatar_url").second)
            for (i in 0 until a.length()) remember(a.getJSONObject(i))
        }
        last.map { ChatPreview(it.key, it.value, unread[it.key] ?: 0) }
    }

    suspend fun thread(peer: String): List<Msg> = withContext(Dispatchers.IO) {
        val q = "or=(and(sender.eq.$uid,receiver.eq.$peer),and(sender.eq.$peer,receiver.eq.$uid))"
        val list = parse(call("GET", "/rest/v1/messages?$q&order=id.desc&limit=300&select=$MSG_COLS").second).reversed()
        if (list.any { it.gift != null && it.gift !in giftTitles }) runCatching {
            val a = JSONArray(call("GET", "/rest/v1/gifts?select=id,title").second)
            for (i in 0 until a.length()) giftTitles[a.getJSONObject(i).getString("id")] = a.getJSONObject(i).getString("title")
        }
        list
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
}
