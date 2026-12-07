package app.fmessage

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Вкладка «Обзор» (update.md, п.13: fStories). Раздел пока не реализован — заглушка,
 * чтобы не выдавать недостроенный функционал за готовый (правило «не создавай фиктивные функции»).
 * Вкладка «Игры» реализована в Games.kt.
 */
@Composable
fun OverviewTab() {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HeroCard(Icons.Outlined.Explore, "Обзор", "Лента историй и обновлений")
        Section("В разработке") {
            ListItem(
                headlineContent = { Text("fStories") },
                supportingContent = { Text("Истории друзей и каналов появятся здесь в одном из следующих обновлений") },
                leadingContent = { IconBadge(Icons.Outlined.AutoStories) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
        }
    }
}
