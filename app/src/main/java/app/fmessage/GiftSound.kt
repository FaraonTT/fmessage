package app.fmessage

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer

/**
 * Картинки и звуки подарков лежат в папке gifts/ репозитория (logo/ и sounds/): Gradle кладёт её в assets приложения.
 * У Void Star своей картинки нет, он по-прежнему рисуется кодом; звук есть у всех подарков.
 */
object GiftSound {
    /** id подарка -> файл картинки в gifts/logo */
    val art = mapOf(
        "fpv_drone" to "fpv-drone.png",
        "glass" to "glass.jpg",
        "portal" to "portal.jpg",
        "tnt" to "tnt.jpg",
        "totem" to "totem.jpg",
        "happy_birthday" to "happy.jpg"
    )

    /** id подарка -> файл звука в gifts/sounds */
    private val sounds = mapOf(
        "void_star" to "void-star.mp3",
        "fpv_drone" to "fpv_drone.mp3",
        "glass" to "glass.mp3",
        "portal" to "portal.mp3",
        "tnt" to "tnt.mp3",
        "totem" to "totem.mp3",
        "happy_birthday" to "happy.mp3"
    )

    private var player: MediaPlayer? = null

    fun artUri(id: String): String? = art[id]?.let { "file:///android_asset/logo/$it" }

    /** Проигрывает звук подарка; новый звук обрывает предыдущий */
    @Synchronized
    fun play(ctx: Context, id: String) {
        val f = sounds[id] ?: return
        runCatching {
            player?.release()
            player = null
            val m = MediaPlayer()
            ctx.applicationContext.assets.openFd("sounds/$f").use { m.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            m.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            )
            m.setOnCompletionListener { done -> done.release(); synchronized(this) { if (player === done) player = null } }
            m.prepare()
            m.start()
            player = m
        }
    }
}
