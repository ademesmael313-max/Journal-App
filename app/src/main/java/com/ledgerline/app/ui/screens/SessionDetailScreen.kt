package com.ledgerline.app.ui.screens

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.ledgerline.app.domain.calendar.PnlCalendarFormat
import com.ledgerline.app.domain.session.SessionCalculator
import com.ledgerline.app.domain.session.TransitionKind
import com.ledgerline.app.session.SessionConfig
import com.ledgerline.app.ui.components.AlertLeadPicker
import com.ledgerline.app.ui.components.EditTimeButton
import com.ledgerline.app.ui.components.PnlValueText
import com.ledgerline.app.ui.components.SessionPalette
import com.ledgerline.app.ui.components.SessionTimesDialog
import com.ledgerline.app.ui.components.formatLocalTime
import com.ledgerline.app.ui.components.formatRemaining
import com.ledgerline.app.ui.components.sessionCardSharedElementKey
import com.ledgerline.app.ui.theme.tabular
import java.time.Duration

/**
 * One session in detail: live status, city-local clock, editable hours,
 * progress, performance, and per-session alert leads. Reached by tapping
 * a tracker card (shared-element morph) and opened from the strip flow.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun SessionDetailScreen(
    onBack: () -> Unit,
    animationsEnabled: Boolean,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    viewModel: SessionDetailViewModel = hiltViewModel(),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var editingTimes by remember { mutableStateOf(false) }

    val sharedModifier = if (animationsEnabled) {
        with(sharedTransitionScope) {
            Modifier.sharedElement(
                state = rememberSharedContentState(
                    key = sessionCardSharedElementKey(state.schedule.id),
                ),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = sessionSharedBoundsTransform(),
            )
        }
    } else {
        Modifier
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(state.schedule.displayName, style = MaterialTheme.typography.titleLarge) },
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

        if (state.isLoading || state.status == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Column
        }

        val status = state.status!!
        val schedule = state.schedule
        val color = SessionPalette.color(schedule.id)
        val now = state.now
        val zone = state.zone
        val stat = state.stat
        val todayInstance = status.currentInstance ?: status.nextInstance

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().then(sharedModifier),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = schedule.displayName,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "${schedule.zone.id} · ${formatLocalTime(now, schedule.zone)} local",
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = if (status.isOpen) "Open now" else "Closed",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (status.isOpen) color else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    LinearProgressIndicator(
                        progress = { status.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = color,
                        trackColor = MaterialTheme.colorScheme.surface,
                    )

                    when {
                        status.isOpen && status.nextClose != null -> Text(
                            text = "Closes in ${formatRemaining(Duration.between(now, status.nextClose))} · " +
                                "${formatLocalTime(status.nextClose!!, zone)} your time",
                            style = MaterialTheme.typography.bodyMedium.tabular(),
                        )
                        status.nextInstance != null -> Text(
                            text = "Opens in ${formatRemaining(Duration.between(now, status.nextInstance.open))} · " +
                                "${formatLocalTime(status.nextInstance.open, zone)} your time",
                            style = MaterialTheme.typography.bodyMedium.tabular(),
                        )
                        else -> Text(
                            text = "Closed",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = "Hours (${schedule.zone.id})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "${SessionConfig.formatTime(schedule.openTime)}–" +
                                    "${SessionConfig.formatTime(schedule.closeTime)}",
                                style = MaterialTheme.typography.titleMedium.tabular(),
                            )
                            todayInstance?.let { instance ->
                                Text(
                                    text = "${formatLocalTime(instance.open, zone)}–" +
                                        "${formatLocalTime(instance.close, zone)} your time today",
                                    style = MaterialTheme.typography.bodySmall.tabular(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        EditTimeButton(
                            onClick = { editingTimes = true },
                            contentDescription = "Edit ${schedule.displayName} hours",
                        )
                    }

                    Text(
                        text = "Monday–Friday city-local time. The forex week runs " +
                            "Sunday 17:00 to Friday 17:00 New York time; holidays are not tracked.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Performance
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Performance",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (state.accountName.isNotBlank()) {
                        Text(
                            text = state.accountName,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (stat == null || stat.trades == 0) {
                        Text(
                            text = "No trades entered during this session yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${stat.trades} trades · ${stat.wins} wins · " +
                                    "${PnlCalendarFormat.percent(stat.winRatePercent)} win rate",
                                style = MaterialTheme.typography.bodyMedium.tabular(),
                            )
                            PnlValueText(
                                amount = stat.netPnl,
                                currencySymbol = state.currencySymbol,
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        Text(
                            text = "Average ${PnlCalendarFormat.rMultiple(stat.averageR)}",
                            style = MaterialTheme.typography.labelLarge.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Tagged by entry time. Trades entered while another " +
                                "session overlaps also count there.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Alerts
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Alerts & quiet hours",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Choose how far ahead to be notified. Quiet hours are " +
                            "set on the Session Tracker and suppress these alerts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    AlertLeadPicker(
                        label = "Before ${schedule.displayName} opens",
                        selectedMinutes = state.alertConfig.openLeadMinutes,
                        onSelected = { lead ->
                            viewModel.setAlertLead(TransitionKind.OPEN, lead)
                        },
                    )
                    AlertLeadPicker(
                        label = "Before ${schedule.displayName} closes",
                        selectedMinutes = state.alertConfig.closeLeadMinutes,
                        onSelected = { lead ->
                            viewModel.setAlertLead(TransitionKind.CLOSE, lead)
                        },
                    )
                    // Next scheduled boundary for context.
                    val nextOpen = SessionCalculator.nextTransition(listOf(schedule), now)
                    nextOpen?.let { transition ->
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Next boundary: " +
                                "${if (transition.kind == TransitionKind.OPEN) "opens" else "closes"} " +
                                formatLocalTime(transition.at, zone) + " your time",
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }

    if (editingTimes) {
        SessionTimesDialog(
            schedule = state.schedule,
            onConfirm = { open, close ->
                viewModel.setSessionTimes(open, close)
                editingTimes = false
            },
            onDismiss = { editingTimes = false },
        )
    }
}
