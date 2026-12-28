package com.ledgerline.app.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.Today
import androidx.compose.ui.graphics.vector.ImageVector
import com.ledgerline.app.R

enum class TopLevelDestination(
    val route: Route,
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    TODAY(
        route = Route.Today,
        labelRes = R.string.nav_today,
        selectedIcon = Icons.Rounded.Today,
        unselectedIcon = Icons.Outlined.Today,
    ),
    JOURNAL(
        route = Route.Journal,
        labelRes = R.string.nav_journal,
        selectedIcon = Icons.Rounded.AutoStories,
        unselectedIcon = Icons.Outlined.AutoStories,
    ),
    INSIGHTS(
        route = Route.Insights,
        labelRes = R.string.nav_insights,
        selectedIcon = Icons.Rounded.Insights,
        unselectedIcon = Icons.Outlined.Insights,
    ),
    PLAYBOOK(
        route = Route.Playbook,
        labelRes = R.string.nav_playbook,
        selectedIcon = Icons.Rounded.LibraryBooks,
        unselectedIcon = Icons.Outlined.LibraryBooks,
    ),
}
