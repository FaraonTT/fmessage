package app.fmessage

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Настройки этого устройства (не привязаны к аккаунту) */
object Prefs {
    private lateinit var p: SharedPreferences
    var notify by mutableStateOf(true)
    var preview by mutableStateOf(true)
    var sound by mutableStateOf(true)
    var vibrate by mutableStateOf(true)
    var interval by mutableStateOf(10)
    var textScale by mutableStateOf(1f)
    var amoled by mutableStateOf(false)
    var enterSends by mutableStateOf(false)
    var autoMedia by mutableStateOf(true)
    var compress by mutableStateOf(true)
    var secure by mutableStateOf(false)
    var muted by mutableStateOf(emptySet<String>())
    var font by mutableStateOf(Fonts.DEFAULT)
    /** fThemes: standard | glass | neon | social | minimal */
    var design by mutableStateOf("standard")
    /** Стиль анимации: classic | sandevistan | smooth | glitch */
    var anim by mutableStateOf("classic")

    fun init(c: Context) {
        if (::p.isInitialized) return
        p = c.applicationContext.getSharedPreferences("cfg", 0)
        notify = p.getBoolean("notify", true)
        preview = p.getBoolean("preview", true)
        sound = p.getBoolean("sound", true)
        vibrate = p.getBoolean("vibrate", true)
        interval = p.getInt("interval", 10)
        textScale = p.getFloat("textScale", 1f)
        amoled = p.getBoolean("amoled", false)
        enterSends = p.getBoolean("enterSends", false)
        autoMedia = p.getBoolean("autoMedia", true)
        compress = p.getBoolean("compress", true)
        secure = p.getBoolean("secure", false)
        muted = p.getStringSet("muted", emptySet())!!.toSet()
        font = p.getString("font", Fonts.DEFAULT) ?: Fonts.DEFAULT
        design = (p.getString("design", "standard") ?: "standard").let { id -> if (Designs.list.any { it.id == id }) id else "standard" }
        anim = (p.getString("anim", "classic") ?: "classic").let { id -> if (Fx.styles.any { it.id == id }) id else "classic" }
    }

    fun update(block: Prefs.() -> Unit) {
        block()
        p.edit().putBoolean("notify", notify).putBoolean("preview", preview).putBoolean("sound", sound)
            .putBoolean("vibrate", vibrate).putInt("interval", interval).putFloat("textScale", textScale)
            .putBoolean("amoled", amoled).putBoolean("enterSends", enterSends).putBoolean("autoMedia", autoMedia)
            .putBoolean("compress", compress).putBoolean("secure", secure).putStringSet("muted", muted)
            .putString("font", font).putString("design", design).putString("anim", anim).apply()
    }

    fun toggleMute(id: String) = update { muted = if (id in muted) muted - id else muted + id }

    /** id последнего входящего сообщения, о котором служба уже знает; -1 — ещё не знает */
    fun lastSeen(uid: String): Long = p.getLong("seen_$uid", -1L)
    fun setLastSeen(uid: String, id: Long) = p.edit().putLong("seen_$uid", id).apply()
}
