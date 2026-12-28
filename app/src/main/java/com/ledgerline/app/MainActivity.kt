package com.ledgerline.app

import android.animation.ValueAnimator
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ledgerline.app.ui.components.LedgerlineBottomBar
import com.ledgerline.app.ui.components.LedgerlineNavigationRail
import com.ledgerline.app.ui.navigation.LedgerlineNavHost
import com.ledgerline.app.ui.navigation.Route
import com.ledgerline.app.ui.navigation.TopLevelDestination
import com.ledgerline.app.ui.theme.LedgerlineTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            val useRail = windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact
            val animationsEnabled = remember {
                ValueAnimator.areAnimatorsEnabled()
            }

            LedgerlineTheme {
                LedgerlineRoot(
                    useRail = useRail,
                    animationsEnabled = animationsEnabled,
                )
            }
        }
    }
}

@Composable
private fun LedgerlineRoot(
    useRail: Boolean,
    animationsEnabled: Boolean,
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    val activeTopLevel = TopLevelDestination.entries.firstOrNull { destination ->
        currentDestination?.hasRoute(destination.route::class) == true
    }
    val showChrome = activeTopLevel != null

    val onNavigateTopLevel: (TopLevelDestination) -> Unit = { destination ->
        navController.navigate(destination.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val onAddTrade: () -> Unit = {
        navController.navigate(Route.AddTrade())
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            if (showChrome && !useRail) {
                LedgerlineBottomBar(
                    currentDestination = activeTopLevel,
                    onNavigate = onNavigateTopLevel,
                    onAddTrade = onAddTrade,
                )
            }
        },
    ) { innerPadding ->
        Row(modifier = Modifier.fillMaxSize()) {
            if (showChrome && useRail) {
                LedgerlineNavigationRail(
                    currentDestination = activeTopLevel,
                    onNavigate = onNavigateTopLevel,
                    onAddTrade = onAddTrade,
                )
            }
            LedgerlineNavHost(
                navController = navController,
                animationsEnabled = animationsEnabled,
                modifier = Modifier
                    .weight(1f)
                    .padding(innerPadding),
            )
        }
    }
}
