package app.fmessage

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Общее для трёх «Windows»-дизайнов: Win XP, Win XP Aero, Retro */
object WinChrome {
    fun isWin(id: String) = id == "xp" || id == "aero" || id == "retro"

    /** Толщина рамки окна по бокам */
    fun frameWidth(id: String): Dp = if (id == "aero") 5.dp else 3.dp

    fun frame(id: String): Brush = when (id) {
        "xp" -> SolidColor(Color(0xFF0A4FD8))
        "aero" -> Brush.verticalGradient(listOf(Color(0xFFB4D8F6), Color(0xFF86BBEA)))
        else -> SolidColor(Color(0xFFC0C0C0))
    }

    /** Скругление для жёстко заданных радиусов: в Retro квадратные углы, в XP и Aero маленькие */
    fun shape(id: String, r: Dp): Shape = when (id) {
        "retro" -> RectangleShape
        "xp" -> RoundedCornerShape((r.value / 4f).coerceAtMost(8f).dp)
        "aero" -> RoundedCornerShape((r.value / 3f).coerceAtMost(10f).dp)
        else -> RoundedCornerShape(r)
    }

    fun cardBorder(id: String): BorderStroke? = when (id) {
        "retro" -> BorderStroke(1.dp, Color(0xFF808080))
        "xp" -> BorderStroke(1.dp, Color(0xFF7F9DB9))
        "aero" -> BorderStroke(1.dp, Color.White.copy(alpha = 0.7f))
        else -> null
    }

    /** Скругления Retro почти нулевые: точный ноль ломает анимацию форм Material 3 */
    fun retroShapes(): Shapes {
        val s = RoundedCornerShape(1.dp)
        return Shapes(s, s, s, s, s)
    }
}

/** Выпуклая (raised) или вдавленная рамка в стиле Windows 98 */
fun Modifier.bevel(raised: Boolean, face: Color): Modifier = this.background(face).drawBehind {
    val w = 2.dp.toPx()
    val hi = Color.White
    val lo = Color(0xFF404040)
    val tl = if (raised) hi else lo
    val br = if (raised) lo else hi
    drawRect(tl, Offset.Zero, Size(size.width, w))
    drawRect(tl, Offset.Zero, Size(w, size.height))
    drawRect(br, Offset(0f, size.height - w), Size(size.width, w))
    drawRect(br, Offset(size.width - w, 0f), Size(w, size.height))
}

@Composable
private fun CapButton(glyph: String, design: String, close: Boolean) {
    val shape: Shape = if (design == "retro") RectangleShape else RoundedCornerShape(3.dp)
    val base: Modifier = Modifier.size(20.dp)
    val m: Modifier = when (design) {
        "retro" -> base.bevel(true, Color(0xFFC0C0C0))
        "xp" -> base.clip(shape).background(if (close) Color(0xFFE0452B) else Color(0xFF3A7BEB)).border(1.dp, Color.White, shape)
        else -> base.clip(shape).background(if (close) Color(0xFFC74B3B) else Color.White.copy(alpha = 0.45f))
            .border(1.dp, Color.White.copy(alpha = 0.8f), shape)
    }
    val fg = when {
        design == "retro" -> Color.Black
        design == "aero" && !close -> Color(0xFF0B2A4A)
        else -> Color.White
    }
    Box(m, Alignment.Center) { Text(glyph, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
}

/** Заголовок окна вверху (занимает и область статус-бара). Кнопки — украшение */
@Composable
fun WinTitleBar(design: String) {
    val brush: Brush = when (design) {
        "xp" -> Brush.verticalGradient(listOf(Color(0xFF3A8CFF), Color(0xFF0A55E0), Color(0xFF0A4FD8)))
        "aero" -> Brush.verticalGradient(listOf(Color(0xFFD2E8FA), Color(0xFF9CC8EE)))
        else -> Brush.horizontalGradient(listOf(Color(0xFF000080), Color(0xFF1084D0)))
    }
    val fg = if (design == "aero") Color(0xFF0B2A4A) else Color.White
    Row(
        Modifier.fillMaxWidth().background(brush).statusBarsPadding().height(32.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("fMessage", Modifier.weight(1f), color = fg, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        CapButton("–", design, false)
        CapButton("□", design, false)
        CapButton("✕", design, true)
    }
}

@Composable
private fun TaskButton(design: String, t: Tab, sel: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val base = modifier.height(48.dp).clickable(interactionSource = src, indication = null, onClick = onClick)
    val look: Modifier
    val fg: Color
    when (design) {
        "retro" -> {
            look = base.bevel(!sel, if (sel) Color(0xFFDCDCDC) else Color(0xFFC0C0C0)); fg = Color.Black
        }
        "xp" -> {
            val s = RoundedCornerShape(4.dp)
            look = base.clip(s).background(
                if (sel) SolidColor(Color(0xFF1C47A8)) else Brush.verticalGradient(listOf(Color(0xFF5AA0FF), Color(0xFF2A68E8)))
            ); fg = Color.White
        }
        else -> {
            val s = RoundedCornerShape(5.dp)
            look = base.clip(s).background(Color.White.copy(alpha = if (sel) 0.38f else 0.12f))
                .border(1.dp, Color.White.copy(alpha = if (sel) 0.7f else 0.3f), s); fg = Color.White
        }
    }
    Column(look, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(if (sel) t.on else t.off, t.label, Modifier.size(20.dp), tint = fg)
        Text(t.label, color = fg, fontSize = 10.sp, maxLines = 1, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
    }
}

/** Панель задач внизу вместо плавающего дока: вкладки — кнопки на панели, активная «вдавлена» */
@Composable
fun WinTaskbar(design: String, tab: Tab, onTab: (Tab) -> Unit) {
    val bar: Brush = when (design) {
        "xp" -> Brush.verticalGradient(listOf(Color(0xFF3C7BF0), Color(0xFF245EDC), Color(0xFF1B4FC2)))
        "aero" -> Brush.verticalGradient(listOf(Color(0xE63A6EA5), Color(0xE61C3F6E)))
        else -> SolidColor(Color(0xFFC0C0C0))
    }
    Row(
        Modifier.fillMaxWidth().background(bar)
            .then(
                if (design == "retro") Modifier.drawBehind { drawRect(Color.White, Offset.Zero, Size(size.width, 2.dp.toPx())) }
                else Modifier
            )
            .navigationBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Tab.values().forEach { t ->
            TaskButton(design, t, tab == t, Modifier.weight(1f)) { onTab(t) }
        }
    }
}
