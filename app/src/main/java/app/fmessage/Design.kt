package app.fmessage

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

class DesignInfo(val id: String, val title: String, val tagline: String, val features: List<String>)

/** Цвета одного дизайна для светлой или тёмной темы */
private class Pal(
    val primary: Long, val onPrimary: Long, val container: Long, val onContainer: Long,
    val secondary: Long, val tertiary: Long, val onSurface: Long, val onVariant: Long, val outline: Long,
    val low: Long, val mid: Long, val high: Long, val highest: Long
)

private fun build(dark: Boolean, p: Pal): ColorScheme {
    val clear = Color.Transparent
    return if (dark) darkColorScheme(
        primary = Color(p.primary), onPrimary = Color(p.onPrimary),
        primaryContainer = Color(p.container), onPrimaryContainer = Color(p.onContainer),
        secondary = Color(p.secondary), secondaryContainer = Color(p.container), onSecondaryContainer = Color(p.onContainer),
        tertiary = Color(p.tertiary),
        background = clear, onBackground = Color(p.onSurface), surface = clear, onSurface = Color(p.onSurface),
        surfaceVariant = Color(p.high), onSurfaceVariant = Color(p.onVariant),
        outline = Color(p.outline), outlineVariant = Color(p.outline).copy(alpha = 0.5f),
        surfaceContainerLowest = clear, surfaceContainerLow = Color(p.low), surfaceContainer = Color(p.mid),
        surfaceContainerHigh = Color(p.high), surfaceContainerHighest = Color(p.highest)
    ) else lightColorScheme(
        primary = Color(p.primary), onPrimary = Color(p.onPrimary),
        primaryContainer = Color(p.container), onPrimaryContainer = Color(p.onContainer),
        secondary = Color(p.secondary), secondaryContainer = Color(p.container), onSecondaryContainer = Color(p.onContainer),
        tertiary = Color(p.tertiary),
        background = clear, onBackground = Color(p.onSurface), surface = clear, onSurface = Color(p.onSurface),
        surfaceVariant = Color(p.high), onSurfaceVariant = Color(p.onVariant),
        outline = Color(p.outline), outlineVariant = Color(p.outline).copy(alpha = 0.5f),
        surfaceContainerLowest = clear, surfaceContainerLow = Color(p.low), surfaceContainer = Color(p.mid),
        surfaceContainerHigh = Color(p.high), surfaceContainerHighest = Color(p.highest)
    )
}

/**
 * fThemes: пять оформлений. Standard — прежний вид (динамические цвета, акценты). Остальные сами задают цвета,
 * скругления и фон всего приложения: фон рисует корневой Box, поэтому у них background/surface прозрачные.
 */
object Designs {
    val list = listOf(
        DesignInfo("standard", "Standard", "Оригинальный fMessage", listOf("Material 3 Expressive", "Динамические цвета", "Ваши акценты")),
        DesignInfo("glass", "Glass", "Стеклянные панели", listOf("Полупрозрачные карточки", "Мягкие градиенты", "Светлая и тёмная")),
        DesignInfo("neon", "Dark Neon", "Тёмный и футуристичный", listOf("Неоновые акценты", "Контрастные сообщения", "Только тёмная")),
        DesignInfo("social", "Social", "Яркий и дружелюбный", listOf("Выразительные цвета", "Крупные скругления", "Светлая и тёмная")),
        DesignInfo("minimal", "Premium Minimal", "Чистый и строгий", listOf("Минимум визуального шума", "Графит и золото", "Светлая и тёмная"))
    )

    fun forcesDark(id: String) = id == "neon"

    private val glassDark = Pal(0xFF8AB4FF, 0xFF06204D, 0xFF34468F, 0xFFDDE6FF, 0xFFC3A6FF, 0xFF7AE0FF, 0xFFEAEAF8, 0xFFB9BBD6, 0xFF7C80A8, 0x1FFFFFFF, 0xF01B2048, 0xF0262C5C, 0xF0303768)
    private val glassLight = Pal(0xFF3F6BFF, 0xFFFFFFFF, 0xFFD6E0FF, 0xFF0B1B52, 0xFF7B4DFF, 0xFF008CC7, 0xFF16182E, 0xFF4D5070, 0xFF8286A8, 0x99FFFFFF, 0xF2F4F6FF, 0xF2E9EDFF, 0xF2DEE4FF)
    private val neon = Pal(0xFF00E5FF, 0xFF00212A, 0xFF0B2E73, 0xFFC6F3FF, 0xFFB26BFF, 0xFFFF4FD8, 0xFFEDEBFF, 0xFFA9A5D1, 0xFF5B4FA8, 0xFF0D0A22, 0xFF130E30, 0xFF1B1442, 0xFF251A56)
    private val socialLight = Pal(0xFFE91E78, 0xFFFFFFFF, 0xFFFFD9E8, 0xFF3B0020, 0xFF7C4DFF, 0xFFFF9800, 0xFF2B1620, 0xFF6B4A5A, 0xFFB08A9C, 0xFFFFF0F6, 0xFFFFE8F1, 0xFFFFE0EC, 0xFFFFD6E6)
    private val socialDark = Pal(0xFFFF7AB0, 0xFF4A0027, 0xFF6A1E43, 0xFFFFD9E8, 0xFFB89CFF, 0xFFFFB74D, 0xFFFBE8F0, 0xFFD6B3C4, 0xFF9C7587, 0xFF2A1722, 0xFF331C2A, 0xFF3D2231, 0xFF482838)
    private val minimalLight = Pal(0xFF1B1B1B, 0xFFFFFFFF, 0xFFEAE8E1, 0xFF1B1B1B, 0xFF8C7A55, 0xFFB08D57, 0xFF1B1B1B, 0xFF6A675F, 0xFFB9B5AA, 0xFFF4F2EC, 0xFFEFEDE6, 0xFFE9E7DF, 0xFFE2E0D7)
    private val minimalDark = Pal(0xFFEDEDED, 0xFF111111, 0xFF2B2B2B, 0xFFEDEDED, 0xFFC9B27C, 0xFFD4B26E, 0xFFEDEDED, 0xFFA3A19B, 0xFF55534E, 0xFF171717, 0xFF1C1C1C, 0xFF232323, 0xFF2B2B2B)

    /** null — Standard: цвета берутся из динамической палитры или выбранного акцента */
    fun scheme(id: String, dark: Boolean): ColorScheme? = when (id) {
        "glass" -> build(dark, if (dark) glassDark else glassLight)
        "neon" -> build(true, neon)
        "social" -> build(dark, if (dark) socialDark else socialLight)
        "minimal" -> build(dark, if (dark) minimalDark else minimalLight)
        else -> null
    }

    fun shapes(id: String): Shapes {
        fun r(a: Int, b: Int, c: Int, d: Int, e: Int) =
            Shapes(RoundedCornerShape(a.dp), RoundedCornerShape(b.dp), RoundedCornerShape(c.dp), RoundedCornerShape(d.dp), RoundedCornerShape(e.dp))
        return when (id) {
            "glass" -> r(10, 16, 22, 28, 36)
            "neon" -> r(6, 10, 14, 18, 24)
            "social" -> r(12, 18, 24, 32, 40)
            "minimal" -> r(4, 8, 10, 14, 20)
            else -> Shapes()
        }
    }

    /** Фон всего приложения (под прозрачными экранами) */
    fun background(id: String, dark: Boolean): Brush = when (id) {
        "glass" -> Brush.verticalGradient(
            if (dark) listOf(Color(0xFF0F1230), Color(0xFF2A1B5C), Color(0xFF0E3A5F))
            else listOf(Color(0xFFE6ECFF), Color(0xFFF1E8FF), Color(0xFFDFF3FF))
        )
        "neon" -> Brush.verticalGradient(listOf(Color(0xFF05030F), Color(0xFF0B0724), Color(0xFF16093A)))
        "social" -> Brush.verticalGradient(
            if (dark) listOf(Color(0xFF1E0F17), Color(0xFF1A1030)) else listOf(Color(0xFFFFF0F6), Color(0xFFF3ECFF))
        )
        "minimal" -> SolidColor(if (dark) Color(0xFF0F0F0F) else Color(0xFFFAFAF7))
        else -> SolidColor(Color.Transparent)
    }
}

/** Тёмная ли тема сейчас: Dark Neon всегда тёмный, остальные следуют выбору в «Кастомизации» */
@Composable
fun appDark(): Boolean = Designs.forcesDark(Prefs.design) || when (Api.theme) {
    "light" -> false
    "dark" -> true
    else -> isSystemInDarkTheme()
}

/** Мини-макет чата в цветах дизайна */
@Composable
fun DesignPreview(id: String) {
    val dark = Designs.forcesDark(id) || appDark()
    val cs = Designs.scheme(id, dark) ?: if (dark) darkColorScheme() else lightColorScheme()
    val bg: Brush = if (id == "standard") SolidColor(cs.background) else Designs.background(id, dark)
    val shapes = Designs.shapes(id)
    Box(Modifier.fillMaxWidth().height(132.dp).clip(RoundedCornerShape(20.dp)).background(bg).padding(12.dp)) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.clip(shapes.large).background(cs.surfaceContainerHigh).padding(horizontal = 12.dp, vertical = 6.dp)) {
                Text("Привет! Как дела?", color = cs.onSurface, style = MaterialTheme.typography.bodyMedium)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Box(Modifier.clip(shapes.large).background(cs.primaryContainer).padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Text("Отлично, смотри дизайн", color = cs.onPrimaryContainer, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(width = 56.dp, height = 10.dp).clip(CircleShape).background(cs.primary))
                Box(Modifier.size(width = 36.dp, height = 10.dp).clip(CircleShape).background(cs.secondary))
                Box(Modifier.size(width = 24.dp, height = 10.dp).clip(CircleShape).background(cs.tertiary))
            }
        }
    }
}

/** Страница «Дизайн (fThemes)»: карточки пяти оформлений, предпросмотр, применение и возврат к Standard */
@Composable
fun DesignPage() {
    var pick by remember { mutableStateOf(Prefs.design) }
    Text(
        "Оформление меняет цвета, скругления и фон всего приложения. Акценты и динамические цвета действуют только в Standard, светлая или тёмная тема — во всех, кроме Dark Neon.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Designs.list.forEach { d ->
        val active = Prefs.design == d.id
        val selected = pick == d.id
        Card(
            shape = RoundedCornerShape(28.dp),
            border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).clickable { pick = d.id }
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DesignPreview(d.id)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(d.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(d.tagline, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (active) AssistChip(
                        onClick = {}, label = { Text("Активен") },
                        leadingIcon = { Icon(Icons.Outlined.CheckCircle, null, Modifier.size(18.dp)) }
                    )
                }
                Text(d.features.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Button(
        onClick = { Prefs.update { design = pick } }, enabled = pick != Prefs.design,
        modifier = Modifier.fillMaxWidth().height(52.dp)
    ) { Text("Применить: " + Designs.list.first { it.id == pick }.title) }
    if (Prefs.design != "standard") OutlinedButton(
        onClick = { pick = "standard"; Prefs.update { design = "standard" } }, modifier = Modifier.fillMaxWidth()
    ) { Text("Вернуть Standard") }
}
