package com.ledgerline.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerline.app.data.local.entity.MissedTradeEntity
import com.ledgerline.app.data.local.entity.SetupEntity
import com.ledgerline.app.data.local.entity.TagCategory
import com.ledgerline.app.data.local.entity.TradeStatus
import com.ledgerline.app.data.repository.JournalRepository
import com.ledgerline.app.data.repository.TradeMetricsCache
import com.ledgerline.app.domain.calc.ClosedTradeSummary
import com.ledgerline.app.domain.calc.PortfolioStats
import com.ledgerline.app.domain.calc.StatsCalculator
import com.ledgerline.app.domain.missed.MissedTradeCalculator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

data class EquityPoint(
    val index: Int,
    val label: String,
    val equity: BigDecimal,
    val drawdown: BigDecimal,
)

data class CalendarDayCell(
    val date: LocalDate,
    val netPnl: BigDecimal,
    val tradeCount: Int,
)

data class BreakdownRow(
    val label: String,
    val trades: Int,
    val wins: Int,
    val netPnl: BigDecimal,
)

enum class BreakdownDimension(val label: String) {
    SETUP("Setup"),
    SYMBOL("Symbol"),
    WEEKDAY("Weekday"),
    HOUR("Hour"),
    EMOTION("Emotion"),
}

/**
 * Missed-trade aggregates. Deliberately separate from PortfolioStats: missed
 * trades never affect real P&L, win rate, equity, drawdown, or streaks.
 */
data class MissedInsights(
    val totalMissed: Int = 0,
    val byReason: List<Pair<String, Int>> = emptyList(),
    val bySetup: List<Pair<String, Int>> = emptyList(),
    val byHour: List<Pair<String, Int>> = emptyList(),
    val totals: MissedTradeCalculator.MissedOutcomeTotals? = null,
)

data class InsightsUiState(
    val isLoading: Boolean = true,
    val hasTrades: Boolean = false,
    val stats: PortfolioStats? = null,
    val equityCurve: List<EquityPoint> = emptyList(),
    val whatIfCurve: List<EquityPoint>? = null,
    val availableSymbolsToExclude: List<String> = emptyList(),
    val excludedSymbol: String? = null,
    val calendarDays: List<CalendarDayCell> = emptyList(),
    val selectedDimension: BreakdownDimension = BreakdownDimension.SYMBOL,
    val breakdowns: Map<BreakdownDimension, List<BreakdownRow>> = emptyMap(),
    val missedInsights: MissedInsights? = null,
)

@HiltViewModel
class InsightsViewModel @Inject constructor(
    repository: JournalRepository,
) : ViewModel() {

    private val excludedSymbolFlow = MutableStateFlow<String?>(null)
    private val dimensionFlow = MutableStateFlow(BreakdownDimension.SYMBOL)

    /** Dimension/exclusion toggles reuse cached metrics; only changed trades recompute. */
    private val metricsCache = TradeMetricsCache()

    private val missedInsightsFlow = combine(
        repository.observeMissedTrades(),
        repository.observeSetups(),
    ) { missedTrades, setups ->
        buildMissedInsights(missedTrades, setups)
    }

    val uiState: StateFlow<InsightsUiState> = combine(
        repository.observePrimaryAccount(),
        repository.observeAllTrades(),
        excludedSymbolFlow,
        dimensionFlow,
        missedInsightsFlow,
    ) { account, allTrades, excludedSymbol, dimension, missedHolder ->
        val zone = ZoneId.systemDefault()
        val startingBalance = account?.startingBalance ?: BigDecimal("10000.00")

        val closed = allTrades
            .filter { it.trade.status == TradeStatus.CLOSED }
            .sortedBy { it.trade.closeTime ?: it.trade.openTime }

        if (closed.isEmpty()) {
            return@combine InsightsUiState(
                isLoading = false,
                hasTrades = false,
                selectedDimension = dimension,
                missedInsights = missedHolder.takeIf { it.totalMissed > 0 },
            )
        }

        metricsCache.retainFor(allTrades)
        val withMetrics = closed.map { it to metricsCache.metricsFor(it) }
        val summaries = withMetrics.map { (_, m) -> ClosedTradeSummary(m.netPnl, m.rMultiple) }
        val stats = StatsCalculator.calculate(summaries, startingBalance)

        val equityCurve = buildEquityCurve(
            items = withMetrics.map { (d, m) ->
                val label = (d.trade.closeTime ?: d.trade.openTime)
                    ?.atZone(zone)?.toLocalDate()?.toString() ?: d.trade.symbol
                label to m.netPnl
            },
            startingBalance = startingBalance,
        )

        val whatIfCurve = if (excludedSymbol != null) {
            val filtered = withMetrics.filterNot { (d, _) -> d.trade.symbol == excludedSymbol }
            buildEquityCurve(
                items = filtered.map { (d, m) ->
                    val label = (d.trade.closeTime ?: d.trade.openTime)
                        ?.atZone(zone)?.toLocalDate()?.toString() ?: d.trade.symbol
                    label to m.netPnl
                },
                startingBalance = startingBalance,
            )
        } else {
            null
        }

        val today = LocalDate.now(zone)
        val byDate = withMetrics.groupBy { (d, _) ->
            (d.trade.closeTime ?: d.trade.openTime)?.atZone(zone)?.toLocalDate() ?: today
        }
        val calendarDays = (29 downTo 0).map { offset ->
            val date = today.minusDays(offset.toLong())
            val dayTrades = byDate[date].orEmpty()
            CalendarDayCell(
                date = date,
                netPnl = dayTrades.fold(BigDecimal.ZERO) { acc, (_, m) -> acc.add(m.netPnl) },
                tradeCount = dayTrades.size,
            )
        }

        val breakdowns = mapOf(
            BreakdownDimension.SETUP to buildBreakdown(withMetrics) { (d, _) -> listOf(d.setup?.name ?: "No setup") },
            BreakdownDimension.SYMBOL to buildBreakdown(withMetrics) { (d, _) -> listOf(d.trade.symbol) },
            BreakdownDimension.WEEKDAY to buildBreakdown(withMetrics) { (d, _) ->
                val dow: DayOfWeek = (d.trade.openTime ?: d.trade.closeTime)?.atZone(zone)?.dayOfWeek ?: DayOfWeek.MONDAY
                listOf(dow.getDisplayName(TextStyle.SHORT, Locale.getDefault()))
            },
            BreakdownDimension.HOUR to buildBreakdown(withMetrics) { (d, _) ->
                val hour = (d.trade.openTime ?: d.trade.closeTime)?.atZone(zone)?.hour ?: 0
                listOf("%02d:00".format(hour))
            },
            BreakdownDimension.EMOTION to buildBreakdown(withMetrics) { (d, _) ->
                val emotions = d.tags.filter { it.category == TagCategory.EMOTION }.map { it.name }
                emotions.ifEmpty { listOf("Untagged") }
            },
        )

        InsightsUiState(
            isLoading = false,
            hasTrades = true,
            stats = stats,
            equityCurve = equityCurve,
            whatIfCurve = whatIfCurve,
            availableSymbolsToExclude = withMetrics.map { (d, _) -> d.trade.symbol }.distinct().sorted(),
            excludedSymbol = excludedSymbol,
            calendarDays = calendarDays,
            selectedDimension = dimension,
            breakdowns = breakdowns,
            missedInsights = missedHolder.takeIf { it.totalMissed > 0 },
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = InsightsUiState(isLoading = true),
    )

    fun toggleExcludeSymbol(symbol: String) {
        excludedSymbolFlow.value = if (excludedSymbolFlow.value == symbol) null else symbol
    }

    fun selectDimension(dimension: BreakdownDimension) {
        dimensionFlow.value = dimension
    }

    private fun buildMissedInsights(
        missedTrades: List<MissedTradeEntity>,
        setups: List<SetupEntity>,
    ): MissedInsights {
        if (missedTrades.isEmpty()) return MissedInsights()
        val zone = ZoneId.systemDefault()
        val setupsById = setups.associateBy { it.id }

        val byReason = missedTrades
            .groupBy { missed ->
                if (missed.reason.isDiscipline) {
                    "${missed.reason.label} · discipline"
                } else {
                    missed.reason.label
                }
            }
            .map { (label, group) -> label to group.size }
            .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })

        val bySetup = missedTrades
            .groupBy { missed -> setupsById[missed.setupId]?.name ?: "No setup" }
            .map { (label, group) -> label to group.size }
            .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })

        val byHour = missedTrades
            .groupBy { "%02d:00".format(it.missedAt.atZone(zone).hour) }
            .map { (label, group) -> label to group.size }
            .sortedBy { it.first }

        val totals = MissedTradeCalculator.summarize(
            missedTrades.map { missed ->
                missed.outcome to MissedTradeCalculator.hypotheticalR(
                    entry = missed.entryPrice,
                    stop = missed.stopPrice,
                    target = missed.targetPrice,
                    outcome = missed.outcome,
                )
            },
        )

        return MissedInsights(
            totalMissed = missedTrades.size,
            byReason = byReason,
            bySetup = bySetup,
            byHour = byHour,
            totals = totals,
        )
    }

    private fun buildEquityCurve(
        items: List<Pair<String, BigDecimal>>,
        startingBalance: BigDecimal,
    ): List<EquityPoint> {
        var equity = startingBalance
        var peak = startingBalance
        val result = mutableListOf(EquityPoint(0, "Start", startingBalance, BigDecimal.ZERO))
        items.forEachIndexed { idx, (label, pnl) ->
            equity = equity.add(pnl)
            if (equity > peak) peak = equity
            val drawdown = peak.subtract(equity)
            result.add(EquityPoint(idx + 1, label, equity, drawdown))
        }
        return result
    }

    private fun buildBreakdown(
        items: List<Pair<com.ledgerline.app.data.local.dao.TradeWithDetails, com.ledgerline.app.domain.calc.TradeMetrics>>,
        keysFor: (Pair<com.ledgerline.app.data.local.dao.TradeWithDetails, com.ledgerline.app.domain.calc.TradeMetrics>) -> List<String>,
    ): List<BreakdownRow> {
        val grouped = mutableMapOf<String, MutableList<BigDecimal>>()
        items.forEach { pair ->
            keysFor(pair).forEach { key ->
                grouped.getOrPut(key) { mutableListOf() }.add(pair.second.netPnl)
            }
        }
        return grouped.map { (label, pnls) ->
            BreakdownRow(
                label = label,
                trades = pnls.size,
                wins = pnls.count { it > BigDecimal.ZERO },
                netPnl = pnls.fold(BigDecimal.ZERO) { acc, v -> acc.add(v) },
            )
        }.sortedByDescending { it.netPnl }
    }
}
