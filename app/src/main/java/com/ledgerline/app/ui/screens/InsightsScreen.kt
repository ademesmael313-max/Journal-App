package com.ledgerline.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ledgerline.app.domain.missed.MissedTradeCalculator
import com.ledgerline.app.ui.components.DrawdownChart
import com.ledgerline.app.ui.components.EquityCurveChart
import com.ledgerline.app.ui.components.PlaceholderScreenState
import com.ledgerline.app.ui.components.PnlValueText
import com.ledgerline.app.ui.theme.LedgerlineThemeExtras
import com.ledgerline.app.ui.theme.tabular
import java.math.BigDecimal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightsScreen(
    onOpenPnlCalendar: () -> Unit = {},
    viewModel: InsightsViewModel = hiltViewModel(),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var scrubIndex by remember { mutableStateOf<Int?>(null) }
    var selectedDay by remember { mutableStateOf<CalendarDayCell?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        LargeTopAppBar(
            title = {
                Text(
                    text = "Insights",
                    style = MaterialTheme.typography.headlineMedium,
                )
            },
            colors = TopAppBarDefaults.largeTopAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                titleContentColor = MaterialTheme.colorScheme.onBackground,
            ),
        )

        when {
            state.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            (!state.hasTrades || state.stats == null) && state.missedInsights == null -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    PlaceholderScreenState(
                        icon = Icons.Outlined.Insights,
                        title = "Analytics unlock with closed trades",
                        subtitle = "Log and close trades to view your equity curve, drawdown, calendar heatmap, and breakdowns.",
                        modifier = Modifier.weight(1f).padding(bottom = 48.dp),
                    )
                    PnlCalendarEntryCard(
                        onClick = onOpenPnlCalendar,
                        modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp),
                    )
                }
            }
            state.stats == null -> {
                // Missed trades only — real-trade analytics need closed trades,
                // but the (isolated, hypothetical) missed section still shows.
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        PnlCalendarEntryCard(onClick = onOpenPnlCalendar)
                    }
                    item {
                        MissedInsightsCard(state.missedInsights!!)
                    }
                }
            }
            else -> {
                val stats = state.stats!!
                val semantics = LedgerlineThemeExtras.semanticColors

                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // P&L calendar (full month view, opened as its own screen)
                    item {
                        PnlCalendarEntryCard(onClick = onOpenPnlCalendar)
                    }

                    // Key stats grid
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatTile("Win rate", "${stats.winRate.toPlainString()}%", Modifier.weight(1f))
                                StatTile("Profit factor", stats.profitFactor?.toPlainString() ?: "—", Modifier.weight(1f))
                                StatTile("Expectancy", stats.expectancyR?.let { "${it.toPlainString()}R" } ?: "—", Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatTile("Max DD", "$${stats.maxDrawdown.toPlainString()}", Modifier.weight(1f))
                                StatTile("Best streak", "${stats.longestWinStreak}W", Modifier.weight(1f))
                                StatTile("Worst streak", "${stats.longestLossStreak}L", Modifier.weight(1f))
                            }
                        }
                    }

                    // Equity curve + What-if filter
                    item {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val scrubbed = scrubIndex?.let { state.equityCurve.getOrNull(it) }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("Equity curve", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = scrubbed?.let { "${it.label}: $${it.equity.toPlainString()}" } ?: "Drag to scrub",
                                        style = MaterialTheme.typography.labelMedium.tabular(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                EquityCurveChart(
                                    points = state.equityCurve,
                                    whatIfPoints = state.whatIfCurve,
                                    onScrubIndexChanged = { scrubIndex = it },
                                )

                                if (state.excludedSymbol != null) {
                                    Text(
                                        text = "Dashed amber line: hindsight what-if excluding ${state.excludedSymbol}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = semantics.warning,
                                    )
                                }

                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(state.availableSymbolsToExclude) { sym ->
                                        FilterChip(
                                            selected = state.excludedSymbol == sym,
                                            onClick = { viewModel.toggleExcludeSymbol(sym) },
                                            label = { Text("Excl. $sym") },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Drawdown
                    item {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text("Drawdown", style = MaterialTheme.typography.titleSmall)
                                DrawdownChart(points = state.equityCurve)
                            }
                        }
                    }

                    // Calendar heatmap (last 30 days)
                    item {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text("30-day calendar", style = MaterialTheme.typography.titleSmall)
                                state.calendarDays.chunked(6).forEach { week ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        week.forEach { cell ->
                                            val bg = when {
                                                cell.tradeCount == 0 -> MaterialTheme.colorScheme.surface
                                                cell.netPnl > BigDecimal.ZERO -> semantics.profit.copy(alpha = 0.45f)
                                                cell.netPnl < BigDecimal.ZERO -> semantics.loss.copy(alpha = 0.45f)
                                                else -> semantics.breakeven.copy(alpha = 0.35f)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .aspectRatio(1.4f)
                                                    .clip(MaterialTheme.shapes.extraSmall)
                                                    .background(bg)
                                                    .clickable { selectedDay = cell },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = cell.date.dayOfMonth.toString(),
                                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                                )
                                            }
                                        }
                                    }
                                }
                                selectedDay?.let { day ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "${day.date} · ${day.tradeCount} trade(s)",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        PnlValueText(
                                            amount = day.netPnl,
                                            style = MaterialTheme.typography.labelLarge,
                                            iconSize = 14.dp,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Breakdowns
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(BreakdownDimension.entries) { dim ->
                                    FilterChip(
                                        selected = state.selectedDimension == dim,
                                        onClick = { viewModel.selectDimension(dim) },
                                        label = { Text(dim.label) },
                                    )
                                }
                            }
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    val rows = state.breakdowns[state.selectedDimension].orEmpty()
                                    rows.forEach { row ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(row.label, style = MaterialTheme.typography.bodyMedium)
                                                Text(
                                                    text = "${row.trades} trade(s) · ${row.wins} win(s)",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            PnlValueText(
                                                amount = row.netPnl,
                                                style = MaterialTheme.typography.labelLarge,
                                                iconSize = 14.dp,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Missed trades — hypothetical only, isolated from real stats
                    state.missedInsights?.let { missed ->
                        item {
                            MissedInsightsCard(missed)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.tabular(),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/**
 * Missed-trade insights: counts by reason/setup/hour and hypothetical R of
 * winners missed vs losers avoided, side by side. Always labelled
 * hypothetical / before costs, and never mixed into real-trade stats.
 */
@Composable
private fun MissedInsightsCard(insights: MissedInsights) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Missed trades", style = MaterialTheme.typography.titleSmall)
            Text(
                text = "${insights.totalMissed} missed setup(s). Hypothetical only — never " +
                    "counted in real P&L, win rate, equity, drawdown, or rule streaks.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            val totals = insights.totals
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(
                    label = "Winners missed",
                    value = if (totals == null || totals.winnersMissedCount == 0) {
                        "—"
                    } else {
                        "${MissedTradeCalculator.formatR(totals.winnersMissedTotalR)} · ${totals.winnersMissedCount}"
                    },
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    label = "Losers avoided",
                    value = if (totals == null || totals.losersAvoidedCount == 0) {
                        "—"
                    } else {
                        "${MissedTradeCalculator.formatR(totals.losersAvoidedTotalR)} · ${totals.losersAvoidedCount}"
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = "Hypothetical R, before costs.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            MissedBreakdownColumn("By reason", insights.byReason)
            MissedBreakdownColumn("By setup", insights.bySetup)
            MissedBreakdownColumn("By hour", insights.byHour)
        }
    }
}

@Composable
private fun MissedBreakdownColumn(title: String, rows: List<Pair<String, Int>>) {
    if (rows.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        rows.forEach { (label, count) ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/** Entry point to the full P&L calendar screen (daily P&L by exit day). */
@Composable
private fun PnlCalendarEntryCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = "P&L calendar. Daily profit and loss by exit day."
            },
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.CalendarMonth,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text("P&L calendar", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Daily P&L by exit day · $ / R / % of balance",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
