package com.ledgerline.app.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.ledgerline.app.ui.screens.AddTradeScreen
import com.ledgerline.app.ui.screens.InsightsScreen
import com.ledgerline.app.ui.screens.JournalScreen
import com.ledgerline.app.ui.screens.MissedTradeDetailScreen
import com.ledgerline.app.ui.screens.MissedTradeScreen
import com.ledgerline.app.ui.screens.PlaybookScreen
import com.ledgerline.app.ui.screens.PnlCalendarScreen
import com.ledgerline.app.ui.screens.SessionDetailScreen
import com.ledgerline.app.ui.screens.SessionTrackerScreen
import com.ledgerline.app.ui.screens.SettingsScreen
import com.ledgerline.app.ui.screens.SetupDetailScreen
import com.ledgerline.app.ui.screens.StreakDetailScreen
import com.ledgerline.app.ui.screens.TodayScreen
import com.ledgerline.app.ui.screens.TradeDetailScreen
import com.ledgerline.app.ui.screens.TradeReplayScreen

private const val FADE_THROUGH_DURATION_MS = 210
private const val PUSH_DURATION_MS = 260
private const val POP_DURATION_MS = 200

/**
 * Top-level tabs use Material's fade-through (fade + slight scale). Pushed
 * screens (detail, editor, settings) rise gently with a vertical slide.
 * Predictive back follows the incoming screen on gesture-capable devices
 * (manifest: android:enableOnBackInvokedCallback="true").
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun LedgerlineNavHost(
    navController: NavHostController,
    animationsEnabled: Boolean,
    widgetContainerTransform: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val tabEnter: EnterTransition = if (animationsEnabled) {
        fadeIn(animationSpec = tween(FADE_THROUGH_DURATION_MS)) +
            scaleIn(initialScale = 0.96f, animationSpec = tween(FADE_THROUGH_DURATION_MS))
    } else {
        EnterTransition.None
    }
    val tabExit: ExitTransition = if (animationsEnabled) {
        fadeOut(animationSpec = tween(150)) +
            scaleOut(targetScale = 0.98f, animationSpec = tween(150))
    } else {
        ExitTransition.None
    }
    val pushEnter: EnterTransition = if (animationsEnabled) {
        fadeIn(animationSpec = tween(PUSH_DURATION_MS)) +
            slideInVertically(animationSpec = tween(PUSH_DURATION_MS)) { it / 12 }
    } else {
        EnterTransition.None
    }
    val pushExit: ExitTransition = if (animationsEnabled) {
        fadeOut(animationSpec = tween(150))
    } else {
        ExitTransition.None
    }
    val pushPopEnter: EnterTransition = if (animationsEnabled) {
        fadeIn(animationSpec = tween(POP_DURATION_MS))
    } else {
        EnterTransition.None
    }
    val pushPopExit: ExitTransition = if (animationsEnabled) {
        fadeOut(animationSpec = tween(POP_DURATION_MS)) +
            slideOutVertically(animationSpec = tween(POP_DURATION_MS)) { it / 12 }
    } else {
        ExitTransition.None
    }

    // Container transform for trade entry opened from the home widget
    // (Glance widgets can't animate shared elements, so the transform
    // happens here, in-app, as entry opens).
    val containerEnter: EnterTransition = if (animationsEnabled) {
        fadeIn(animationSpec = tween(PUSH_DURATION_MS)) +
            scaleIn(initialScale = 0.85f, animationSpec = tween(PUSH_DURATION_MS)) +
            slideInVertically(animationSpec = tween(PUSH_DURATION_MS)) { it / 12 }
    } else {
        EnterTransition.None
    }
    val containerExit: ExitTransition = if (animationsEnabled) {
        fadeOut(animationSpec = tween(200)) +
            scaleOut(targetScale = 0.92f, animationSpec = tween(200))
    } else {
        ExitTransition.None
    }
    val containerPopEnter: EnterTransition = if (animationsEnabled) {
        fadeIn(animationSpec = tween(POP_DURATION_MS)) +
            scaleIn(initialScale = 0.92f, animationSpec = tween(POP_DURATION_MS))
    } else {
        EnterTransition.None
    }
    val containerPopExit: ExitTransition = if (animationsEnabled) {
        fadeOut(animationSpec = tween(POP_DURATION_MS)) +
            scaleOut(targetScale = 0.85f, animationSpec = tween(POP_DURATION_MS)) +
            slideOutVertically(animationSpec = tween(POP_DURATION_MS)) { it / 12 }
    } else {
        ExitTransition.None
    }

    SharedTransitionLayout {
        NavHost(
            navController = navController,
            startDestination = Route.Today,
        modifier = modifier,
        enterTransition = { tabEnter },
        exitTransition = { tabExit },
        popEnterTransition = { tabEnter },
        popExitTransition = { tabExit },
        predictivePopEnterTransition = { pushPopEnter },
        predictivePopExitTransition = { pushPopExit },
    ) {
            composable<Route.Today> {
                TodayScreen(
                    onOpenTrade = { id -> navController.navigate(Route.TradeDetail(id)) },
                    onOpenSettings = { navController.navigate(Route.Settings) },
                    onOpenStreak = { navController.navigate(Route.StreakDetail) },
                    onOpenSessions = { navController.navigate(Route.SessionTracker) },
                    animationsEnabled = animationsEnabled,
                    sharedTransitionScope = this@SharedTransitionLayout,
                    animatedVisibilityScope = this@composable,
                )
            }
        composable<Route.Journal> {
            JournalScreen(
                onOpenTrade = { id -> navController.navigate(Route.TradeDetail(id)) },
                onEditTrade = { id -> navController.navigate(Route.AddTrade(id)) },
                onOpenMissedTrade = { id -> navController.navigate(Route.MissedTradeDetail(id)) },
                onOpenMissedTradeEdit = { id -> navController.navigate(Route.MissedTrade(id)) },
                onOpenReplayWeek = {
                    navController.navigate(Route.TradeReplay(weekQueue = true))
                },
                animationsEnabled = animationsEnabled,
                sharedTransitionScope = this@SharedTransitionLayout,
                animatedVisibilityScope = this@composable,
            )
        }
        composable<Route.Insights> {
            InsightsScreen(
                onOpenPnlCalendar = { navController.navigate(Route.PnlCalendar) },
            )
        }
        composable<Route.PnlCalendar>(
            enterTransition = { pushEnter },
            exitTransition = { pushExit },
            popEnterTransition = { pushPopEnter },
            popExitTransition = { pushPopExit },
        ) {
            PnlCalendarScreen(
                onBack = { navController.popBackStack() },
                onOpenTrade = { id -> navController.navigate(Route.TradeDetail(id)) },
                animationsEnabled = animationsEnabled,
            )
        }
        composable<Route.Playbook> {
            PlaybookScreen(
                onOpenSetup = { id -> navController.navigate(Route.SetupDetail(id)) },
            )
        }
        composable<Route.AddTrade>(
            enterTransition = { if (widgetContainerTransform) containerEnter else pushEnter },
            exitTransition = { if (widgetContainerTransform) containerExit else pushExit },
            popEnterTransition = { if (widgetContainerTransform) containerPopEnter else pushPopEnter },
            popExitTransition = { if (widgetContainerTransform) containerPopExit else pushPopExit },
        ) { backStackEntry ->
            val args = backStackEntry.toRoute<Route.AddTrade>()
            AddTradeScreen(
                tradeId = args.tradeId,
                onBack = { navController.popBackStack() },
            )
        }
        composable<Route.TradeDetail>(
            enterTransition = { pushEnter },
            exitTransition = { pushExit },
            popEnterTransition = { pushPopEnter },
            popExitTransition = { pushPopExit },
        ) { backStackEntry ->
            val args = backStackEntry.toRoute<Route.TradeDetail>()
            TradeDetailScreen(
                tradeId = args.tradeId,
                onBack = { navController.popBackStack() },
                onEdit = { id -> navController.navigate(Route.AddTrade(id)) },
                onReplay = { id -> navController.navigate(Route.TradeReplay(tradeId = id)) },
                animationsEnabled = animationsEnabled,
                sharedTransitionScope = this@SharedTransitionLayout,
                animatedVisibilityScope = this@composable,
            )
        }
        composable<Route.TradeReplay>(
            enterTransition = { pushEnter },
            exitTransition = { pushExit },
            popEnterTransition = { pushPopEnter },
            popExitTransition = { pushPopExit },
        ) { backStackEntry ->
            val args = backStackEntry.toRoute<Route.TradeReplay>()
            TradeReplayScreen(
                tradeId = args.tradeId,
                weekQueue = args.weekQueue,
                onBack = { navController.popBackStack() },
                animationsEnabled = animationsEnabled,
                sharedTransitionScope = this@SharedTransitionLayout,
                animatedVisibilityScope = this@composable,
            )
        }
        composable<Route.SetupDetail>(
            enterTransition = { pushEnter },
            exitTransition = { pushExit },
            popEnterTransition = { pushPopEnter },
            popExitTransition = { pushPopExit },
        ) { backStackEntry ->
            val args = backStackEntry.toRoute<Route.SetupDetail>()
            SetupDetailScreen(
                setupId = args.setupId,
                onBack = { navController.popBackStack() },
                onOpenTrade = { id -> navController.navigate(Route.TradeDetail(id)) },
            )
        }
            composable<Route.Settings>(
                enterTransition = { pushEnter },
                exitTransition = { pushExit },
                popEnterTransition = { pushPopEnter },
                popExitTransition = { pushPopExit },
            ) {
                SettingsScreen(
                    onBack = { navController.popBackStack() },
                )
            }
        composable<Route.MissedTrade>(
            enterTransition = { pushEnter },
            exitTransition = { pushExit },
            popEnterTransition = { pushPopEnter },
            popExitTransition = { pushPopExit },
        ) { backStackEntry ->
            val args = backStackEntry.toRoute<Route.MissedTrade>()
            MissedTradeScreen(
                missedTradeId = args.missedTradeId,
                onBack = { navController.popBackStack() },
            )
        }
        composable<Route.MissedTradeDetail>(
            enterTransition = { pushEnter },
            exitTransition = { pushExit },
            popEnterTransition = { pushPopEnter },
            popExitTransition = { pushPopExit },
        ) { backStackEntry ->
            val args = backStackEntry.toRoute<Route.MissedTradeDetail>()
            MissedTradeDetailScreen(
                missedTradeId = args.missedTradeId,
                onBack = { navController.popBackStack() },
                onEdit = { id -> navController.navigate(Route.MissedTrade(id)) },
                animationsEnabled = animationsEnabled,
                sharedTransitionScope = this@SharedTransitionLayout,
                animatedVisibilityScope = this@composable,
            )
        }
            composable<Route.StreakDetail>(
                enterTransition = { pushEnter },
                exitTransition = { pushExit },
                popEnterTransition = { pushPopEnter },
                popExitTransition = { pushPopExit },
            ) {
                StreakDetailScreen(
                    onBack = { navController.popBackStack() },
                    onOpenTrade = { id -> navController.navigate(Route.TradeDetail(id)) },
                    animationsEnabled = animationsEnabled,
                    sharedTransitionScope = this@SharedTransitionLayout,
                    animatedVisibilityScope = this@composable,
                )
            }
        composable<Route.SessionTracker>(
            enterTransition = { pushEnter },
            exitTransition = { pushExit },
            popEnterTransition = { pushPopEnter },
            popExitTransition = { pushPopExit },
        ) {
            SessionTrackerScreen(
                onBack = { navController.popBackStack() },
                onOpenSession = { id ->
                    navController.navigate(Route.SessionDetail(id.name))
                },
                animationsEnabled = animationsEnabled,
                sharedTransitionScope = this@SharedTransitionLayout,
                animatedVisibilityScope = this@composable,
            )
        }
        composable<Route.SessionDetail>(
            enterTransition = { pushEnter },
            exitTransition = { pushExit },
            popEnterTransition = { pushPopEnter },
            popExitTransition = { pushPopExit },
        ) {
            // The sessionId argument is read from the SavedStateHandle by
            // the detail ViewModel.
            SessionDetailScreen(
                onBack = { navController.popBackStack() },
                animationsEnabled = animationsEnabled,
                sharedTransitionScope = this@SharedTransitionLayout,
                animatedVisibilityScope = this@composable,
            )
        }
        }
    }
}
