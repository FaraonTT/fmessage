package app.fmessage

import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Онлайн-статус и «печатает…» (SQL v16: presence_ping, presence_get). Опрос, как и остальной обмен. */
object Presence {
    class St(val online: Boolean, val agoSec: Long, val typing: Boolean)

    val map = mutableStateMapOf<String, St>()
    private var started = false

    /** Раз в 25 секунд отмечает «я в сети», пока приложение на экране; безопасно вызывать много раз */
    @Synchronized
    fun start() {
        if (started) return
        started = true
        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            while (true) {
                if (AppState.visible && Api.token.isNotEmpty()) ping(null, true)
                delay(25_000)
            }
        }
    }

    /** typingTo = собеседник, которому вы печатаете; null = не печатаете. keep = только «в сети» */
    suspend fun ping(typingTo: String?, keep: Boolean = false) {
        Api.rest(
            "POST", "rpc/presence_ping",
            JSONObject().put("p_typing_to", typingTo ?: JSONObject.NULL).put("p_keep", keep)
        )
    }

    suspend fun refresh(ids: List<String>) {
        if (ids.isEmpty()) return
        val r = Api.rest("POST", "rpc/presence_get", JSONObject().put("p_ids", JSONArray(ids)))
        if (r.first !in 200..299) return
        runCatching {
            val a = JSONArray(r.second)
            val seen = HashSet<String>()
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val id = o.getString("user_id")
                map[id] = St(o.optBoolean("online"), o.optLong("ago_s"), o.optBoolean("typing"))
                seen += id
            }
            // статус скрыт или не записан: не показываем старое значение
            ids.filter { it !in seen }.forEach { map.remove(it) }
        }
    }

    fun label(s: St): String = when {
        s.online -> "в сети"
        s.agoSec < 3600 -> "был(а) ${maxOf(1, s.agoSec / 60)} мин назад"
        s.agoSec < 86400 -> "был(а) ${s.agoSec / 3600} ч назад"
        s.agoSec < 3 * 86400 -> "был(а) ${s.agoSec / 86400} дн. назад"
        else -> "был(а) давно"
    }
}
