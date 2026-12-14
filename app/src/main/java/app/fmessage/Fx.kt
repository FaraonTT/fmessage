@file:OptIn(ExperimentalMaterial3Api::class)

package app.fmessage

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toIntSize
import kotlinx.coroutines.delay
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Кривая Sandevistan: почти мгновенный рывок, затем долгое «замедление времени» */
val FxEase = CubicBezierEasing(0.04f, 0.9f, 0.12f, 1f)

/** Доступные стили анимации (Prefs.anim). classic — прежнее поведение. */
class AnimStyle(val id: String, val title: String, val desc: String)

object Fx {
    val styles = listOf(
        AnimStyle("classic", "Классическая", "Мягкое появление и сдвиг, как раньше."),
        AnimStyle(
            "sandevistan", "Sandevistan",
            "Как в Cyberpunk: Edgerunners: мгновенный рывок, затем замедление времени. Цветные послеобразы по кадрам (голубой → синий → фиолетовый → маджента), обесцвечивание, тёмно-синяя виньетка, скоростные линии."
        ),
        AnimStyle("smooth", "Hyper Smooth", "Гиперплавные пружинные переходы, мягкое масштабирование и появление элементов, упругое нажатие."),
        AnimStyle("glitch", "Glitch / Lag", "Цифровые помехи: покадровые рывки, RGB-смещение, срезы картинки, строки развёртки, резкие вспышки и редкий случайный сбой.")
    )

    fun transition(style: String, dir: Int, root: Boolean): ContentTransform = when (style) {
        "sandevistan" ->
            (fadeIn(tween(180)) + slideInHorizontally(tween(durationMillis = if (root) 720 else 560, easing = FxEase)) { full -> dir * full / (if (root) 3 else 4) }) togetherWith
                (fadeOut(tween(120)) + slideOutHorizontally(tween(durationMillis = 260, easing = FastOutLinearInEasing)) { full -> -dir * full / 10 })
        "smooth" ->
            (fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                scaleIn(spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.94f) +
                slideInVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { full -> full / 28 }) togetherWith
                (fadeOut(tween(160)) + scaleOut(tween(220), targetScale = 0.98f))
        "glitch" ->
            fadeIn(keyframes {
                durationMillis = 220
                0f at 0
                1f at 40
                0.25f at 80
                1f at 120
                0.6f at 160
                1f at 220
            }) togetherWith fadeOut(snap())
        else ->
            (fadeIn(tween(if (root) 260 else 240)) + (if (root) slideInHorizontally(tween(260)) { full -> full / 14 } else EnterTransition.None)) togetherWith
                fadeOut(tween(120))
    }
}

/** Данные текущего импульса; не состояние Compose, читаются только при рисовании */
private class FxFrame {
    var seed = 1
    var dir = 1
}

private val SandColors = listOf(Color(0xFF00F0FF), Color(0xFF2D7BFF), Color(0xFF8A3CFF), Color(0xFFFF2BD6))
private val speedLines = java.util.Random(11).let { r -> FloatArray(42) { r.nextFloat() } }

private fun DrawScope.rec(l: GraphicsLayer, block: DrawScope.() -> Unit) {
    l.record(drawContext.density, layoutDirection, size.toIntSize()) { block() }
}

/**
 * Хост эффектов: оборачивает экран. Пока импульса нет, просто рисует содержимое (0 затрат).
 * Во время импульса (≈0,4–1,1 с) содержимое один раз записывается в слой и перерисовывается копиями.
 * Всё рисуется в фазе draw: пересоздания (recomposition) нет.
 */
@Composable
fun FxHost(key: Any, dir: Int, modifier: Modifier = Modifier.fillMaxSize(), content: @Composable () -> Unit) {
    val style = Prefs.anim
    val retro = Prefs.design == "retro"
    val p = remember { Animatable(1f) }
    val st = remember { FxFrame() }
    val first = remember { booleanArrayOf(true) }
    val base = rememberGraphicsLayer()
    val main = rememberGraphicsLayer()
    val g0 = rememberGraphicsLayer()
    val g1 = rememberGraphicsLayer()
    val g2 = rememberGraphicsLayer()
    val g3 = rememberGraphicsLayer()
    val ghosts = remember(g0, g1, g2, g3) { listOf(g0, g1, g2, g3) }
    val active = !retro && (style == "sandevistan" || style == "glitch")

    suspend fun fire(strength: Float) {
        st.seed = (System.nanoTime() and 0xFFFFFF).toInt()
        st.dir = dir
        if (style == "sandevistan") {
            p.snapTo(0f)
            p.animateTo(1f, tween(durationMillis = 1100, easing = FxEase))
        } else {
            p.snapTo(1f - strength)
            p.animateTo(1f, tween(durationMillis = max(160, (460 * strength).toInt()), easing = LinearEasing))
        }
    }

    LaunchedEffect(key, style) {
        if (first[0]) { first[0] = false; return@LaunchedEffect }
        if (active) fire(1f)
    }
    // редкий случайный сбой в простое
    LaunchedEffect(style, retro) {
        if (style == "glitch" && !retro) {
            val r = java.util.Random()
            while (true) {
                delay(12000L + r.nextInt(8000))
                fire(0.45f)
            }
        }
    }

    Box(modifier.drawWithContent {
        val t = p.value
        if (!active || t >= 1f) {
            drawContent()
        } else {
            base.record(drawContext.density, layoutDirection, size.toIntSize()) { this@drawWithContent.drawContent() }
            if (style == "sandevistan") sandevistan(t, st, base, main, ghosts) else glitch(t, st, base, ghosts[0], ghosts[1])
        }
    }) { content() }
}

private fun DrawScope.sandevistan(t: Float, st: FxFrame, base: GraphicsLayer, main: GraphicsLayer, gh: List<GraphicsLayer>) {
    val e = 1f - t
    // смещение держится по кадрам, как «растянутые» кадры в аниме
    val s = floor(e * 8f) / 8f
    val w = size.width
    val h = size.height
    val d = st.dir.toFloat()
    for (i in gh.indices.reversed()) {
        val k = (i + 1).toFloat()
        rec(gh[i]) { drawLayer(base) }
        gh[i].colorFilter = ColorFilter.tint(SandColors[i], BlendMode.SrcIn)
        gh[i].alpha = (s * (0.66f - i * 0.12f)).coerceIn(0f, 1f)
        translate(d * w * 0.055f * k * s, 0f) { drawLayer(gh[i]) }
    }
    rec(main) { drawLayer(base) }
    main.colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1f - 0.75f * e) })
    drawLayer(main)
    // тёмно-синяя виньетка
    drawRect(
        Brush.radialGradient(
            listOf(Color.Transparent, Color(0xFF020A2E).copy(alpha = 0.6f * e)),
            center = Offset(w / 2f, h / 2f), radius = max(w, h) * 0.75f
        )
    )
    // скоростные линии
    val lw = 2f * density
    for (i in 0 until 14) {
        val y = h * speedLines[i * 3]
        val len = w * (0.25f + 0.5f * speedLines[i * 3 + 1])
        val x = speedLines[i * 3 + 2] * w + d * e * w * 0.3f
        val c = if (i % 3 == 0) Color.White else SandColors[0]
        drawLine(c.copy(alpha = 0.5f * e), Offset(x, y), Offset(x + len, y), strokeWidth = lw)
    }
    // короткая вспышка в момент включения
    if (e > 0.92f) drawRect(Color.White.copy(alpha = (e - 0.92f) * 3f))
}

private fun DrawScope.glitch(t: Float, st: FxFrame, base: GraphicsLayer, ra: GraphicsLayer, ba: GraphicsLayer) {
    val e = 1f - t
    val frame = (t * 9f).toInt()
    val r = java.util.Random(st.seed.toLong() * 31 + frame)
    val w = size.width
    val h = size.height
    val amp = e * w * 0.035f
    // RGB-смещение: красная и бирюзовая копии по краям
    rec(ra) { drawLayer(base) }
    ra.colorFilter = ColorFilter.tint(Color(0xFFFF0040), BlendMode.SrcIn)
    ra.alpha = 0.6f * e
    translate(-amp * (0.5f + r.nextFloat()), 0f) { drawLayer(ra) }
    rec(ba) { drawLayer(base) }
    ba.colorFilter = ColorFilter.tint(Color(0xFF00FFE0), BlendMode.SrcIn)
    ba.alpha = 0.6f * e
    translate(amp * (0.5f + r.nextFloat()), 0f) { drawLayer(ba) }
    drawLayer(base)
    // срезы картинки со сдвигом
    repeat(2 + (e * 4).toInt()) {
        val y = r.nextFloat() * h
        val sh = h * (0.02f + r.nextFloat() * 0.09f)
        val dx = (r.nextFloat() - 0.5f) * w * 0.25f * e
        clipRect(0f, y, w, min(h, y + sh)) { translate(dx, 0f) { drawLayer(base) } }
    }
    // цветные блоки
    repeat(2) {
        val bw = w * (0.05f + r.nextFloat() * 0.2f)
        val c = if (r.nextBoolean()) Color(0xFFFF0040) else Color(0xFF00FFE0)
        drawRect(c.copy(alpha = 0.3f * e), Offset(r.nextFloat() * (w - bw), r.nextFloat() * h), Size(bw, h * 0.015f))
    }
    // строки развёртки
    var y = 0f
    val step = 6f * density
    while (y < h) {
        drawLine(Color.Black.copy(alpha = 0.12f * e), Offset(0f, y), Offset(w, y), strokeWidth = density)
        y += step
    }
}

/** Экран выбора анимации; выбор сразу запускает импульс выбранного стиля как предпросмотр */
@Composable
fun AnimScreen(onBack: () -> Unit) {
    Scaffold(containerColor = Color.Transparent, topBar = {
        TopAppBar(
            title = { Text("Анимации") },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } }
        )
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "Стили независимы: действует один выбранный. Эффекты рисуются без пересоздания экрана и включаются только на время перехода.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp)
            )
            Fx.styles.forEach { s ->
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp).bounceClick { Prefs.update { anim = s.id } },
                    shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                        RadioButton(selected = Prefs.anim == s.id, onClick = { Prefs.update { anim = s.id } })
                        Column(Modifier.weight(1f).padding(start = 4.dp, top = 12.dp)) {
                            Text(s.title, style = MaterialTheme.typography.titleMedium)
                            Text(s.desc, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            if (Prefs.design == "retro") Text(
                "В теме Retro анимации отключены.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}
