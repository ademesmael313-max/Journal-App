package com.ledgerline.app

import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ledgerline.app.data.repository.SettingsRepository
import com.ledgerline.app.ui.components.LedgerlineBottomBar
import com.ledgerline.app.ui.components.LedgerlineNavigationRail
import com.ledgerline.app.ui.navigation.LedgerlineNavHost
import com.ledgerline.app.ui.navigation.Route
import com.ledgerline.app.ui.navigation.TopLevelDestination
import com.ledgerline.app.ui.screens.LockScreen
import com.ledgerline.app.ui.theme.LedgerlineTheme
import com.ledgerline.app.widget.WidgetIntents
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var settingsRepository: SettingsRepository

    /**
     * Pending widget deep link ("today" / "add_trade"). Read by
     * LedgerlineRoot, which only composes after the app lock gate passes —
     * so widget taps are always authenticated first when the lock is on.
     */
    private var widgetDestination by mutableStateOf<String?>(null)

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetDestination = intent?.getStringExtra(WidgetIntents.EXTRA_DESTINATION)
        enableEdgeToEdge()
        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            val useRail = windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact
            val animationsEnabled = remember {
                ValueAnimator.areAnimatorsEnabled()
            }
            val dynamicColor by settingsRepository.dynamicColorEnabled
                .collectAsStateWithLifecycle(initialValue = false)
            val lockEnabled by settingsRepository.appLockEnabled
                .collectAsStateWithLifecycle(initialValue = null)

            LedgerlineTheme(dynamicColor = dynamicColor) {
                LedgerlineLockGate(
                    lockEnabled = lockEnabled,
                    activity = this@MainActivity,
                ) {
                    LedgerlineRoot(
                        useRail = useRail,
                        animationsEnabled = animationsEnabled,
                        widgetDestination = widgetDestination,
                        onWidgetDestinationConsumed = { widgetDestination = null },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        widgetDestination = intent.getStringExtra(WidgetIntents.EXTRA_DESTINATION)
    }
}

/**
 * Optional biometric lock gate. When the lock preference is enabled (and the
 * device can authenticate), content stays hidden until the user authenticates.
 * Backgrounding the app re-engages the lock. If no authenticator is available
 * the gate never engages, so the user can never be locked out of their data.
 */
@Composable
private fun LedgerlineLockGate(
    lockEnabled: Boolean?,
    activity: FragmentActivity,
    content: @Composable () -> Unit,
) {
    var unlocked by remember { mutableStateOf(false) }
    var lockError by remember { mutableStateOf<String?>(null) }

    val biometricAvailable = remember {
        BiometricManager.from(activity).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, lockEnabled) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && lockEnabled == true) {
                unlocked = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val needsLock = lockEnabled == true && biometricAvailable && !unlocked

    val prompt: () -> Unit = {
        showBiometricPrompt(
            activity = activity,
            onSuccess = {
                unlocked = true
                lockError = null
            },
            onError = { message ->
                lockError = message
            },
        )
    }

    LaunchedEffect(needsLock) {
        if (needsLock && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            prompt()
        }
    }

    when {
        lockEnabled == null -> {
            // Preferences still loading: show a neutral surface, never content flash.
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxSize(),
            ) { Box(modifier = Modifier.fillMaxSize()) }
        }
        needsLock -> {
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxSize(),
            ) {
                LockScreen(
                    errorMessage = lockError,
                    onUnlockClick = prompt,
                )
            }
        }
        else -> content()
    }
}

private fun showBiometricPrompt(
    activity: FragmentActivity,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
) {
    val executor = ContextCompat.getMainExecutor(activity)
    val prompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(
                result: BiometricPrompt.AuthenticationResult,
            ) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                    errorCode == BiometricPrompt.ERROR_USER_CANCELED
                ) {
                    onError("Authentication canceled. Tap Unlock to try again.")
                } else {
                    onError(errString.toString())
                }
            }

            override fun onAuthenticationFailed() {
                // Partial mismatch — the prompt stays open; nothing to surface.
            }
        },
    )
    val promptInfo = BiometricPrompt.PromptInfo.Builder()
        .setTitle("Unlock Ledgerline")
        .setSubtitle("Authenticate to open your private trading journal")
        .setAllowedAuthenticators(
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        )
        .build()
    prompt.authenticate(promptInfo)
}

@Composable
private fun LedgerlineRoot(
    useRail: Boolean,
    animationsEnabled: Boolean,
    widgetDestination: String?,
    onWidgetDestinationConsumed: () -> Unit,
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    // Widget deep links: navigate once (post-unlock, since this root only
    // composes behind the lock gate). Trade entry gets a container-style
    // transform (Glance itself only supports simple animations).
    var widgetContainerTransform by remember { mutableStateOf(false) }
    LaunchedEffect(widgetDestination) {
        when (widgetDestination) {
            WidgetIntents.DEST_ADD_TRADE -> {
                widgetContainerTransform = true
                navController.navigate(Route.AddTrade())
                onWidgetDestinationConsumed()
            }
            WidgetIntents.DEST_TODAY -> {
                navController.navigate(Route.Today) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        inclusive = false
                    }
                    launchSingleTop = true
                }
                onWidgetDestinationConsumed()
            }
        }
    }
    LaunchedEffect(currentDestination) {
        if (currentDestination?.hasRoute(Route.AddTrade::class) != true) {
            widgetContainerTransform = false
        }
    }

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

    val onAddMissedTrade: () -> Unit = {
        navController.navigate(Route.MissedTrade())
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            if (showChrome && !useRail) {
                LedgerlineBottomBar(
                    currentDestination = activeTopLevel,
                    onNavigate = onNavigateTopLevel,
                    onAddTrade = onAddTrade,
                    onAddMissedTrade = onAddMissedTrade,
                    animationsEnabled = animationsEnabled,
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
                    onAddMissedTrade = onAddMissedTrade,
                    animationsEnabled = animationsEnabled,
                )
            }
            LedgerlineNavHost(
                navController = navController,
                animationsEnabled = animationsEnabled,
                widgetContainerTransform = widgetContainerTransform,
                modifier = Modifier
                    .weight(1f)
                    .padding(innerPadding),
            )
        }
    }
}
