package app.fmessage

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

sealed interface ChatItem
data class DayItem(val label: String) : ChatItem
data class MsgItem(val m: Msg, val first: Boolean, val last: Boolean) : ChatItem

fun parseTime(iso: String): ZonedDateTime? =
    runCatching { OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()) }.getOrNull()

fun timeOf(iso: String): String = parseTime(iso)?.format(DateTimeFormatter.ofPattern("HH:mm")) ?: ""

fun dayLabel(iso: String): String {
    val d = parseTime(iso)?.toLocalDate() ?: return ""
    val today = LocalDate.now()
    return when (d) {
        today -> "Сегодня"
        today.minusDays(1) -> "Вчера"
        else -> d.format(DateTimeFormatter.ofPattern("d MMMM", Locale("ru")))
    }
}

/** Время в списке чатов: сегодня — ЧЧ:ММ, вчера — «вчера», иначе дата */
fun listTime(iso: String): String {
    val t = parseTime(iso) ?: return ""
    val today = LocalDate.now()
    return when (t.toLocalDate()) {
        today -> t.format(DateTimeFormatter.ofPattern("HH:mm"))
        today.minusDays(1) -> "вчера"
        else -> t.format(DateTimeFormatter.ofPattern("dd.MM"))
    }
}

/** Сообщения + разделители по дням; first/last — границы группы подряд идущих от одного автора */
fun buildRows(msgs: List<Msg>): List<ChatItem> {
    val out = ArrayList<ChatItem>()
    var lastDay = ""
    msgs.forEachIndexed { i, m ->
        val d = dayLabel(m.at)
        if (d != lastDay) { out.add(DayItem(d)); lastDay = d }
        val prev = msgs.getOrNull(i - 1)
        val next = msgs.getOrNull(i + 1)
        val first = prev == null || prev.from != m.from || prev.gift != null || dayLabel(prev.at) != d
        val last = next == null || next.from != m.from || next.gift != null || dayLabel(next.at) != d
        out.add(MsgItem(m, first, last))
    }
    return out
}

/** Аватарка собеседника: фото, или буква на градиенте, уникальном для каждого имени */
@Composable
fun ChatAvatar(peer: String, name: String, dim: Dp = 52.dp) {
    val h = ((name.hashCode() and 0x7fffffff) % 360).toFloat()
    val url = Api.avatars[peer]
    Box(
        Modifier.size(dim).clip(CircleShape)
            .background(Brush.linearGradient(listOf(Color.hsv(h, 0.5f, 0.92f), Color.hsv((h + 35f) % 360f, 0.7f, 0.70f)))),
        Alignment.Center
    ) {
        if (url != null) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (dim.value * 0.42f).sp)
    }
}
