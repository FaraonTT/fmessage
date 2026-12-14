@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.fmessage

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

fun toast(c: Context, s: String) = Toast.makeText(c, s, Toast.LENGTH_SHORT).show()

/** Место под плавающий док; вне вкладок главного экрана равно нулю */
val LocalDockSpace = compositionLocalOf { 0.dp }

/** Индикатор загрузки Material 3 Expressive (меняющаяся фигура в контейнере); в Retro — просто текст */
@Composable
fun Loading(modifier: Modifier = Modifier.fillMaxWidth().padding(24.dp)) {
    Box(modifier, Alignment.Center) {
        if (Prefs.design == "retro") Text("Загрузка…", color = MaterialTheme.colorScheme.onSurface)
        else ContainedLoadingIndicator()
    }
}

/**
 * Намеренно перекрывает material3.CircularProgressIndicator() без аргументов в файлах пакета
 * с `import androidx.compose.material3.*`: там показывается новый индикатор загрузки.
 */
@Composable
fun CircularProgressIndicator() {
    Loading()
}

/** Клик с нажатием, зависящим от стиля анимации (Prefs.anim); в Retro без анимации */
fun Modifier.bounceClick(onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val style = Prefs.anim
    val spec: AnimationSpec<Float> = when (style) {
        "smooth" -> spring(dampingRatio = 0.5f, stiffness = 500f)
        "sandevistan" -> tween(70)
        "glitch" -> snap()
        else -> spring()
    }
    val down = when (style) {
        "smooth" -> 0.95f
        "sandevistan" -> 0.94f
        "glitch" -> 0.96f
        else -> 0.97f
    }
    val s by animateFloatAsState(if (pressed) down else 1f, spec, label = "press")
    this.scale(if (Prefs.design == "retro") 1f else s).clickable(interactionSource = src, indication = LocalIndication.current, onClick = onClick)
}

/** Появление блока по стилю анимации; в Retro блок появляется сразу */
@Composable
fun Appear(content: @Composable () -> Unit) {
    if (Prefs.design == "retro") {
        content()
        return
    }
    val st = remember { MutableTransitionState(false).apply { targetState = true } }
    val enter: EnterTransition = when (Prefs.anim) {
        "smooth" -> fadeIn(spring(stiffness = Spring.StiffnessLow)) +
            scaleIn(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.9f) +
            slideInVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { it / 6 }
        "sandevistan" -> fadeIn(tween(160)) + slideInHorizontally(tween(durationMillis = 620, easing = FxEase)) { -it / 4 }
        "glitch" -> fadeIn(keyframes {
            durationMillis = 240
            0f at 0
            0.9f at 50
            0.1f at 90
            1f at 140
            0.5f at 180
            1f at 240
        })
        else -> fadeIn(tween(350)) + slideInVertically(tween(350)) { it / 8 }
    }
    AnimatedVisibility(visibleState = st, enter = enter) { content() }
}

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Appear {
        val d = Prefs.design
        Column(Modifier.padding(top = 16.dp)) {
            Text(
                title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 12.dp, bottom = 8.dp)
            )
            Card(
                shape = WinChrome.shape(d, 28.dp), border = WinChrome.cardBorder(d),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) { Column(content = content) }
        }
    }
}

@Composable
fun IconBadge(icon: ImageVector) {
    Box(Modifier.size(44.dp).background(MaterialTheme.colorScheme.primaryContainer, WinChrome.shape(Prefs.design, 16.dp)), Alignment.Center) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

/** Строка сегментированного списка: отдельный блок с небольшим зазором */
@Composable
fun NavRow(icon: ImageVector, title: String, sub: String?, onClick: () -> Unit) {
    val d = Prefs.design
    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp).bounceClick(onClick),
        shape = WinChrome.shape(d, 6.dp), border = WinChrome.cardBorder(d), color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = sub?.let { { Text(it) } },
            leadingContent = { IconBadge(icon) },
            trailingContent = { Icon(Icons.Filled.ChevronRight, null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
    }
}
