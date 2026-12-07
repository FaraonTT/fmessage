package app.fmessage

import androidx.compose.runtime.Composable

/**
 * Вкладка «Обзор». Сейчас в нём только fStories (сам экран — StoriesOverview в Stories.kt).
 * Вкладка «Игры» реализована в Games.kt.
 */
@Composable
fun OverviewTab() {
    StoriesOverview()
}
