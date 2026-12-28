package com.ledgerline.app.ui.screens

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ledgerline.app.data.local.entity.DailyMood
import com.ledgerline.app.ui.components.PnlValueText
import com.ledgerline.app.ui.components.RULE_STREAK_SHARED_ELEMENT_KEY
import com.ledgerline.app.ui.components.RuleStreakCard
import com.ledgerline.app.ui.components.SESSION_STRIP_SHARED_ELEMENT_KEY
import com.ledgerline.app.ui.components.SessionStrip
import com.ledgerline.app.ui.theme.LedgerlineThemeExtras
import com.ledgerline.app.ui.theme.tabular
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun TodayScreen(
    onOpenTrade: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenStreak: () -> Unit,
    onOpenSessions: () -> Unit,
    animationsEnabled: Boolean,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    viewModel: TodayViewModel = hiltViewModel(),
    sessionStripViewModel: SessionStripViewModel = hiltViewModel(),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val sessionStripState by sessionStripViewModel.uiState.collectAsStateWithLifecycle()

    val sharedStreakModifier = with(sharedTransitionScope) {
        Modifier.sharedElement(
            state = rememberSharedContentState(key = RULE_STREAK_SHARED_ELEMENT_KEY),
            animatedVisibilityScope = animatedVisibilityScope,
            boundsTransform = BoundsTransform { _, _ ->
                spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                )
            },
        )
    }
    val sharedStripModifier = if (animationsEnabled) {
        with(sharedTransitionScope) {
            Modifier.sharedElement(
                state = rememberSharedContentState(key = SESSION_STRIP_SHARED_ELEMENT_KEY),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = BoundsTransform { _, _ ->
                    spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    )
                },
            )
        }
    } else {
        Modifier
    }
    var newChecklistText by remember { mutableStateOf("") }
    val todayLabel = remember {
        LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))
    }

    Column(modifier = modifier.fillMaxSize()) {
        LargeTopAppBar(
            title = {
                Column {
                    Text(
                        text = "Today",
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Text(
                        text = todayLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            actions = {
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Settings",
                    )
                }
            },
            colors = TopAppBarDefaults.largeTopAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                titleContentColor = MaterialTheme.colorScheme.onBackground,
            ),
        )

        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // ---- Today's session summary ----
                item {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "TODAY'S P&L",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            PnlValueText(
                                amount = state.todayNetPnl,
                                style = MaterialTheme.typography.headlineMedium,
                                iconSize = 22.dp,
                            )
                            Text(
                                text = "${state.todayTradeCount} closed · ${state.todayWins}W / ${state.todayLosses}L",
                                style = MaterialTheme.typography.labelLarge.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Closed trades only — partial exits count on their exit day in the widget & P&L calendar.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            state.lossLimitAmount?.let { limitAmount ->
                                val semantics = LedgerlineThemeExtras.semanticColors
                                val used = state.lossUsedPercent
                                val limitReached = used >= BigDecimal(100)
                                val approaching = used >= BigDecimal(75) && !limitReached
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Daily loss limit (${state.lossLimitPercent?.toPlainString() ?: "0"}%)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = "${used.toPlainString()}% of $${limitAmount.toPlainString()}",
                                        style = MaterialTheme.typography.labelMedium.tabular(),
                                        color = when {
                                            limitReached -> MaterialTheme.colorScheme.error
                                            approaching -> semantics.warning
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = {
                                        (used.toFloat() / 100f).coerceIn(0f, 1f)
                                    },
                                    color = when {
                                        limitReached -> MaterialTheme.colorScheme.error
                                        approaching -> semantics.warning
                                        else -> MaterialTheme.colorScheme.primary
                                    },
                                    trackColor = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                if (limitReached) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.WarningAmber,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                        Text(
                                            text = "Limit reached — consider stopping for today.",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                } else if (approaching) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.WarningAmber,
                                            contentDescription = null,
                                            tint = semantics.warning,
                                        )
                                        Text(
                                            text = "Approaching your daily loss limit.",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = semantics.warning,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // ---- Market sessions (expands into the Session Tracker) ----
                if (!sessionStripState.isLoading && sessionStripState.statuses.isNotEmpty()) {
                    item {
                        SessionStrip(
                            statuses = sessionStripState.statuses,
                            zone = sessionStripState.zone,
                            onClick = onOpenSessions,
                            modifier = sharedStripModifier,
                        )
                    }
                }

                // ---- Rule streak ----
                item {
                    RuleStreakCard(
                        currentStreak = state.currentStreak,
                        bestStreak = state.bestStreak,
                        todayStatus = state.todayStreakStatus,
                        animationsEnabled = animationsEnabled,
                        pendingMilestone = state.pendingMilestone,
                        onMilestoneCelebrated = viewModel::acknowledgeMilestone,
                        onClick = onOpenStreak,
                        modifier = sharedStreakModifier,
                    )
                }

                // ---- Open trades ----
                item {
                    TodaySectionTitle("Open trades (${state.openTrades.size})")
                }
                if (state.openTrades.isEmpty()) {
                    item {
                        Text(
                            text = "No open trades. Planned and open positions will show up here during the session.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    items(state.openTrades, key = { it.trade.id }) { details ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenTrade(details.trade.id) },
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(
                                        text = details.trade.symbol,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = buildString {
                                            append(details.trade.direction.name)
                                            details.setup?.name?.let { append(" · $it") }
                                            details.trade.timeframe.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = details.trade.status.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }

                // ---- Daily review ----
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    TodaySectionTitle("Daily review")
                }
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = "Mood",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(DailyMood.entries) { mood ->
                                    FilterChip(
                                        selected = state.mood == mood,
                                        onClick = { viewModel.setMood(mood) },
                                        label = { Text(mood.name.lowercase().replaceFirstChar { it.titlecase() }) },
                                    )
                                }
                            }

                            Text(
                                text = "Discipline score: ${state.disciplineScore}/5",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                (1..5).forEach { score ->
                                    FilterChip(
                                        selected = state.disciplineScore == score,
                                        onClick = { viewModel.setDisciplineScore(score) },
                                        label = { Text(score.toString()) },
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = state.lesson,
                                onValueChange = viewModel::updateLesson,
                                label = { Text("Today's lesson") },
                                placeholder = { Text("What did today teach you? Saves automatically.") },
                                minLines = 2,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                // ---- Pre-market checklist ----
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val doneCount = state.checklist.count { it.done }
                            Text(
                                text = "Pre-market checklist ($doneCount/${state.checklist.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (state.checklist.isEmpty()) {
                                Text(
                                    text = "Add your pre-session routine: news checked, levels marked, risk defined…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            state.checklist.forEach { item ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Checkbox(
                                            checked = item.done,
                                            onCheckedChange = { viewModel.toggleChecklistItem(item.localId) },
                                        )
                                        Text(
                                            text = item.text,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                textDecoration = if (item.done) {
                                                    TextDecoration.LineThrough
                                                } else {
                                                    TextDecoration.None
                                                },
                                            ),
                                            color = if (item.done) {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                        )
                                    }
                                    IconButton(onClick = { viewModel.removeChecklistItem(item.localId) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Remove checklist item",
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedTextField(
                                    value = newChecklistText,
                                    onValueChange = { newChecklistText = it },
                                    label = { Text("Add checklist item") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = {
                                        viewModel.addChecklistItem(newChecklistText)
                                        newChecklistText = ""
                                    },
                                    enabled = newChecklistText.isNotBlank(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = "Add checklist item",
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TodaySectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp),
    )
}
