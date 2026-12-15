package app.fmessage

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate

/** Сегодня день рождения (по дате на устройстве); iso — дата вида 2000-12-16 или null */
fun isBirthdayToday(iso: String?): Boolean = runCatching {
    val d = LocalDate.parse(iso)
    val t = LocalDate.now()
    d.monthValue == t.monthValue && d.dayOfMonth == t.dayOfMonth
}.getOrDefault(false)

/** Песня карточки (gifts/sounds/profile-happy.mp3): играет, пока карточка открыта */
object BirthdaySong {
    private var mp: MediaPlayer? = null

    @Synchronized
    fun start(ctx: Context) {
        stop()
        runCatching {
            val m = MediaPlayer()
            ctx.applicationContext.assets.openFd("sounds/profile-happy.mp3").use { m.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            m.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            )
            m.setOnCompletionListener { done -> done.release(); synchronized(this) { if (mp === done) mp = null } }
            m.prepare()
            m.start()
            mp = m
        }
    }

    @Synchronized
    fun stop() {
        runCatching { mp?.release() }
        mp = null
    }
}

/** Мини-карточка поздравления: плавно раскрывается и сворачивается (отступы внутри, чтобы в свёрнутом виде места не занимала) */
@Composable
fun BirthdayCard(nick: String, visible: Boolean) {
    AnimatedVisibility(visible, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Box(
            Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(listOf(Color(0xFFFF5FA2), Color(0xFFFF9A5B), Color(0xFF8E5BFF))))
        ) {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                GiftIcon("happy_birthday", 84.dp)
                Spacer(Modifier.height(8.dp))
                Text("С днём рождения!", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White)
                Text("@$nick", style = MaterialTheme.typography.titleMedium, color = Color.White)
                Text(
                    "Сегодня особенный день 🎉", style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.92f), textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                Text("открытки by v0iD.", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.75f))
            }
        }
    }
}
