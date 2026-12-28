package com.ledgerline.app.ui.screens

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ledgerline.app.domain.session.SessionCalculator
import com.ledgerline.app.domain.session.SessionId
import com.ledgerline.app.domain.session.SessionStatus
import com.ledgerline.app.session.SessionConfig
import com.ledgerline.app.ui.components.SESSION_STRIP_SHARED_ELEMENT_KEY
import com.ledgerline.app.ui.components.SessionCard
import com.ledgerline.app.ui.components.SessionDial
import com.ledgerline.app.ui.components.SessionPermissionHelp
import com.ledgerline.app.ui.components.SessionStatsSection
import com.ledgerline.app.ui.components.SessionTimeline
import com.ledgerline.app.ui.components.SingleTimePickerDialog
import com.ledgerline.app.ui.components.nextBoundaryLabel
import com.ledgerline.app.ui.components.rememberExactAlarmExplainer
import com.ledgerline.app.ui.components.rememberNotificationPermissionRequester
import com.ledgerline.app.ui.components.sessionCardSharedElementKey
import com.ledgerline.app.ui.theme.tabular
import java.time.LocalTime

/**
 * Session Tracker: 24-hour dial hero, draggable timeline preview, the
 * four session cards (tap to expand into details with a shared element),
 * per-session performance, and alert settings (master switch, quiet
 * hours, permission help). Opened from the Today strip.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun SessionTrackerScreen(
    onBack: () -> Unit,
    onOpenSession: (SessionId) -> Unit,
    animationsEnabled: Boolean,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    viewModel: SessionTrackerViewModel = hiltViewModel(),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val requestNotifications = rememberNotificationPermissionRequester()
    val explainExactAlarms = rememberExactAlarmExplainer()

    var editingQuietStart by remember { mutableStateOf(false) }
    var editingQuietEnd by remember { mutableStateOf(false) }

    val dialSharedModifier = if (animationsEnabled) {
        with(sharedTransitionScope) {
            Modifier.sharedElement(
                state = rememberSharedContentState(key = SESSION_STRIP_SHARED_ELEMENT_KEY),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = sessionSharedBoundsTransform(),
            )
        }
    } else {
        Modifier
    }

    val deviceDay = remember(state.now, state.zone) { state.now.atZone(state.zone).toLocalDate() }
    val segments = remember(deviceDay, state.schedules) {
        SessionCalculator.dialSegments(state.schedules, deviceDay, state.zone)
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Session tracker", style = MaterialTheme.typography.titleLarge) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                titleContentColor = MaterialTheme.colorScheme.onBackground,
            ),
        )

        if (state.isLoading) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    SessionDial(
                        segments = segments,
                        statuses = state.statuses,
                        openNow = state.openNow,
                        nextBoundary = state.nextTransition,
                        now = state.now,
                        zone = state.zone,
                        animationsEnabled = animationsEnabled,
                        modifier = dialSharedModifier,
                    )
                }
                item {
                    Text(
                        text = nextBoundaryLabel(state.nextTransition, state.zone),
                        style = MaterialTheme.typography.bodyMedium.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SessionTimeline(
                            segments = segments,
                            now = state.now,
                            zone = state.zone,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }

                item {
                    Text(
                        text = "Sessions",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                items(state.statuses, key = { it.schedule.id.name }) { status ->
                    SessionCardWithSharedElement(
                        status = status,
                        stat = state.stats?.perSession?.get(status.schedule.id),
                        currencySymbol = state.currencySymbol,
                        now = state.now,
                        animationsEnabled = animationsEnabled,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        onClick = { onOpenSession(status.schedule.id) },
                    )
                }

                state.stats?.let { stats ->
                    item {
                        SessionStatsSection(
                            perSession = stats.perSession,
                            overlaps = stats.overlaps,
                            outsideHours = stats.outsideHours,
                            untaggedTrades = stats.untaggedTrades,
                            accountName = state.accountName,
                            currencySymbol = state.currencySymbol,
                        )
                    }
                }

                item {
                    SessionAlertsSettings(
                        alertsEnabled = state.alertsEnabled,
                        notificationsGranted = state.notificationsGranted,
                        exactAlarmsGranted = state.exactAlarmsGranted,
                        quietEnabled = state.quietHours.enabled,
                        quietStart = state.quietHours.start,
                        quietEnd = state.quietHours.end,
                        onToggleAlerts = { enabled ->
                            viewModel.setAlertsEnabled(enabled)
                            if (enabled && !state.notificationsGranted) {
                                requestNotifications()
                            }
                        },
                        onRequestNotifications = requestNotifications,
                        onOpenExactAlarmSettings = explainExactAlarms,
                        onToggleQuietHours = { enabled ->
                            viewModel.setQuietHours(state.quietHours.copy(enabled = enabled))
                        },
                        onClickQuietStart = { editingQuietStart = true },
                        onClickQuietEnd = { editingQuietEnd = true },
                    )
                }
            }
        }
    }

    if (editingQuietStart) {
        SingleTimePickerDialog(
            title = "Quiet hours start",
            initial = state.quietHours.start,
            onConfirm = { time ->
                viewModel.setQuietHours(state.quietHours.copy(start = time, enabled = true))
                editingQuietStart = false
            },
            onDismiss = { editingQuietStart = false },
        )
    }
    if (editingQuietEnd) {
        SingleTimePickerDialog(
            title = "Quiet hours end",
            initial = state.quietHours.end,
            onConfirm = { time ->
                viewModel.setQuietHours(state.quietHours.copy(end = time, enabled = true))
                editingQuietEnd = false
            },
            onDismiss = { editingQuietEnd = false },
        )
    }
}

/** Spring bounds used by the strip/card shared-element morphs. */
@OptIn(ExperimentalSharedTransitionApi::class)
fun sessionSharedBoundsTransform(): BoundsTransform = BoundsTransform { _, _ ->
    spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun SessionCardWithSharedElement(
    status: SessionStatus,
    stat: com.ledgerline.app.domain.session.SessionStatRow?,
    currencySymbol: String,
    now: java.time.Instant,
    animationsEnabled: Boolean,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onClick: () -> Unit,
) {
    val sharedModifier = if (animationsEnabled) {
        with(sharedTransitionScope) {
            Modifier.sharedElement(
                state = rememberSharedContentState(
                    key = sessionCardSharedElementKey(status.schedule.id),
                ),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = sessionSharedBoundsTransform(),
            )
        }
    } else {
        Modifier
    }
    SessionCard(
        status = status,
        stat = stat,
        currencySymbol = currencySymbol,
        now = now,
        onClick = onClick,
        modifier = sharedModifier,
    )
}

@Composable
private fun SessionAlertsSettings(
    alertsEnabled: Boolean,
    notificationsGranted: Boolean,
    exactAlarmsGranted: Boolean,
    quietEnabled: Boolean,
    quietStart: LocalTime,
    quietEnd: LocalTime,
    onToggleAlerts: (Boolean) -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onToggleQuietHours: (Boolean) -> Unit,
    onClickQuietStart: () -> Unit,
    onClickQuietEnd: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "Alerts",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Notifications,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.padding(horizontal = 4.dp))
                        Column {
                            Text(
                                text = "Session alerts",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Notify before sessions open or close (set per session below).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Switch(checked = alertsEnabled, onCheckedChange = onToggleAlerts)
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "Quiet hours",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "No session alerts ${SessionConfig.formatTime(quietStart)}–" +
                                "${SessionConfig.formatTime(quietEnd)} your time.",
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = quietEnabled, onCheckedChange = onToggleQuietHours)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Start ${SessionConfig.formatTime(quietStart)}",
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable(onClick = onClickQuietStart)
                            .padding(vertical = 8.dp),
                    )
                    Text(
                        text = "End ${SessionConfig.formatTime(quietEnd)}",
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable(onClick = onClickQuietEnd)
                            .padding(vertical = 8.dp),
                    )
                }
            }
        }

        SessionPermissionHelp(
            notificationsGranted = notificationsGranted,
            exactAlarmsGranted = exactAlarmsGranted,
            onRequestNotifications = onRequestNotifications,
            onOpenExactAlarmSettings = onOpenExactAlarmSettings,
        )

        Text(
            text = "Per-session times and alert leads are edited on each " +
                "session's detail screen (tap a session card). Alerts are " +
                "re-armed automatically after reboots and time-zone changes.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
