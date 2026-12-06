package app.fmessage

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Фирменный градиент коллекционных имён и номеров (как в Telegram) */
val CollectibleBrush = Brush.horizontalGradient(listOf(Color(0xFF4FACFE), Color(0xFF8E6BFF), Color(0xFFD86BFF)))
val CollectibleColor = Color(0xFF8E6BFF)

@Composable
fun DiamondMark(dim: Dp = 14.dp, color: Color = Color.White) {
    Canvas(Modifier.size(dim)) {
        val w = this.size.width
        val h = this.size.height
        val shape = Path().apply {
            moveTo(w * 0.5f, 0f); lineTo(w, h * 0.38f); lineTo(w * 0.5f, h); lineTo(0f, h * 0.38f); close()
        }
        drawPath(shape, color)
        drawLine(Color.Black.copy(alpha = 0.25f), Offset(0f, h * 0.38f), Offset(w, h * 0.38f), strokeWidth = w * 0.06f)
    }
}

@Composable
fun CollectibleChip(label: String = "Коллекционный") {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(CollectibleBrush).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DiamondMark(11.dp)
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.SemiBold)
    }
}

/** Коллекционный номер: +0 777 123 */
fun prettyPhone(p: String): String =
    if (p.startsWith("+0")) "+0 " + p.drop(2).chunked(3).joinToString(" ") else p

suspend fun isCollectibleName(name: String?): Boolean {
    if (name.isNullOrBlank()) return false
    return runCatching { Api.rows("collectible_usernames?name=eq.${name.lowercase()}&select=name").length() > 0 }.getOrDefault(false)
}

/** Коллекционные имена пользователя: показываются в профиле дополнительными под основным */
suspend fun ownedNames(userId: String): List<String> = runCatching {
    val a = Api.rows("collectible_usernames?owner_id=eq.$userId&select=name&order=name")
    List(a.length()) { a.getJSONObject(it).getString("name") }
}.getOrDefault(emptyList())

/** Коллекционные имена и номера, которыми владеет текущий пользователь */
suspend fun loadOwned(): Pair<List<String>, List<String>> = runCatching {
    val m = Api.rows("collectible_numbers?owner_id=eq.${Api.uid}&select=number")
    ownedNames(Api.uid) to List(m.length()) { m.getJSONObject(it).getString("number") }
}.getOrDefault(emptyList<String>() to emptyList<String>())

/** Имена пользователя: основное (если задано) и дополнительные коллекционные, которыми он владеет */
class Handles(val main: String?, val extra: List<String>, val mainCollectible: Boolean) {
    /** все имена по порядку: (имя, коллекционное ли) */
    val names: List<Pair<String, Boolean>>
        get() = (if (main != null) listOf(main to mainCollectible) else emptyList()) + extra.map { it to true }
}

/**
 * Одна строка в стиле Telegram: «@основное · также @второе @третье +1».
 * Коллекционные имена с градиентом, основное — спокойным цветом; в compact показывается только «+N».
 */
@Composable
fun HandleLine(
    h: Handles, style: TextStyle, modifier: Modifier = Modifier,
    compact: Boolean = false, align: TextAlign = TextAlign.Unspecified
) {
    val all = h.names
    if (all.isEmpty()) return
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val text = buildAnnotatedString {
        fun name(n: Pair<String, Boolean>) {
            if (n.second) withStyle(SpanStyle(brush = CollectibleBrush, fontWeight = FontWeight.SemiBold)) { append("@" + n.first) }
            else withStyle(SpanStyle(color = muted)) { append("@" + n.first) }
        }
        name(all[0])
        val rest = all.drop(1)
        if (rest.isNotEmpty()) {
            if (compact) withStyle(SpanStyle(color = muted)) { append(" +" + rest.size) }
            else {
                withStyle(SpanStyle(color = muted)) { append(" · также ") }
                rest.take(2).forEachIndexed { i, n -> if (i > 0) append(" "); name(n) }
                if (rest.size > 2) withStyle(SpanStyle(color = muted)) { append(" +" + (rest.size - 2)) }
            }
        }
    }
    Text(text, modifier, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = align)
}
