package app.fmessage

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Вкладка «Обзор» (update.md, п.3: fStories). Раздел пока не реализован — заглушка,
 * чтобы не выдавать недостроенный функционал за готовый (правило CLAUDE.md «не создавай фиктивные функции»).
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

/**
 * Вкладка «Игры» (update.md, п.15: fGames). Мини-игры ещё не реализованы — заглушка.
 */
@Composable
fun GamesTab() {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HeroCard(Icons.Outlined.SportsEsports, "fGames", "Мини-игры с друзьями")
        Section("В разработке") {
            ListItem(
                headlineContent = { Text("Крестики-нолики, Memory, угадай слово, Reaction Game") },
                supportingContent = { Text("Раздел появится в одном из следующих обновлений") },
                leadingContent = { IconBadge(Icons.Outlined.SportsEsports) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
        }
    }
}
