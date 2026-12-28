package com.ledgerline.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerline.app.data.local.dao.TradeWithDetails
import com.ledgerline.app.data.local.entity.MissedTradeEntity
import com.ledgerline.app.data.local.entity.TradeDirection
import com.ledgerline.app.data.local.entity.TradeStatus
import com.ledgerline.app.data.repository.JournalRepository
import com.ledgerline.app.data.repository.TradeMetricsCache
import com.ledgerline.app.domain.calc.TradeMetrics
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

enum class JournalFilter(val label: String) {
    ALL("All"),
    OPEN("Open"),
    CLOSED("Closed"),
    PLANNED("Planned"),
    LONG("Long"),
    SHORT("Short"),
}

enum class JournalSegment(val label: String) {
    TAKEN("Taken"),
    MISSED("Missed"),
}

data class JournalTradeItem(
    val details: TradeWithDetails,
    val metrics: TradeMetrics,
    val date: LocalDate,
)

data class JournalDayGroup(
    val date: LocalDate,
    val dayNetPnl: BigDecimal,
    val items: List<JournalTradeItem>,
)

data class MissedItem(
    val missed: MissedTradeEntity,
    val setupName: String?,
)

data class JournalUiState(
    val query: String = "",
    val selectedFilter: JournalFilter = JournalFilter.ALL,
    val segment: JournalSegment = JournalSegment.TAKEN,
    val groups: List<JournalDayGroup> = emptyList(),
    val missedItems: List<MissedItem> = emptyList(),
    val takenCount: Int = 0,
    val missedCount: Int = 0,
    /** Closed, unreviewed trades from the trailing week (Trade Replay queue). */
    val unreviewedWeekCount: Int = 0,
    val isLoading: Boolean = true,
)

private data class MissedHolder(
    val items: List<MissedItem>,
    val totalCount: Int,
    val segment: JournalSegment,
)

@HiltViewModel
class JournalViewModel @Inject constructor(
    private val repository: JournalRepository,
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val filterFlow = MutableStateFlow(JournalFilter.ALL)
    private val segmentFlow = MutableStateFlow(JournalSegment.TAKEN)

    /** Keystroke/filter emissions reuse cached metrics; only changed trades recompute. */
    private val metricsCache = TradeMetricsCache()
    private var lastDeleted: TradeWithDetails? = null
    private var lastDeletedMissed: MissedTradeEntity? = null

    private val missedHolderFlow = combine(
        repository.observeMissedTrades(),
        repository.observeSetups(),
        queryFlow,
        segmentFlow,
    ) { missedTrades, setups, query, segment ->
        val zone = ZoneId.systemDefault()
        val setupsById = setups.associateBy { it.id }
        val trimmedQuery = query.trim().lowercase()
        val items = missedTrades
            .filter { missed ->
                if (trimmedQuery.isEmpty()) {
                    true
                } else {
                    val setupName = setupsById[missed.setupId]?.name.orEmpty()
                    missed.symbol.lowercase().contains(trimmedQuery) ||
                        setupName.lowercase().contains(trimmedQuery) ||
                        missed.reason.label.lowercase().contains(trimmedQuery) ||
                        missed.note.lowercase().contains(trimmedQuery)
                }
            }
            .map { missed ->
                MissedItem(
                    missed = missed,
                    setupName = setupsById[missed.setupId]?.name,
                )
            }
        // Keep sort deterministic regardless of DAO ordering assumptions.
        val sorted = items.sortedByDescending { it.missed.missedAt }
        MissedHolder(items = sorted, totalCount = missedTrades.size, segment = segment)
    }

    val uiState: StateFlow<JournalUiState> = combine(
        repository.observeAllTrades(),
        missedHolderFlow,
        filterFlow,
    ) { trades, missedHolder, filter ->
        val zone = ZoneId.systemDefault()
        metricsCache.retainFor(trades)
        val query = queryFlow.value
        val trimmedQuery = query.trim().lowercase()

        val filtered = trades.filter { details ->
            val matchesFilter = when (filter) {
                JournalFilter.ALL -> true
                JournalFilter.OPEN -> details.trade.status == TradeStatus.OPEN
                JournalFilter.CLOSED -> details.trade.status == TradeStatus.CLOSED
                JournalFilter.PLANNED -> details.trade.status == TradeStatus.PLANNED
                JournalFilter.LONG -> details.trade.direction == TradeDirection.LONG
                JournalFilter.SHORT -> details.trade.direction == TradeDirection.SHORT
            }
            val matchesQuery = if (trimmedQuery.isEmpty()) {
                true
            } else {
                details.trade.symbol.lowercase().contains(trimmedQuery) ||
                    details.trade.notes.lowercase().contains(trimmedQuery) ||
                    (details.setup?.name?.lowercase()?.contains(trimmedQuery) == true) ||
                    details.tags.any { it.name.lowercase().contains(trimmedQuery) }
            }
            matchesFilter && matchesQuery
        }

        val items = filtered.map { details ->
            val timestamp = details.trade.closeTime ?: details.trade.openTime
            val date = timestamp?.atZone(zone)?.toLocalDate() ?: LocalDate.now(zone)
            JournalTradeItem(
                details = details,
                metrics = metricsCache.metricsFor(details),
                date = date,
            )
        }

        val groups = items
            .groupBy { it.date }
            .toSortedMap(compareByDescending { it })
            .map { (date, dayItems) ->
                val dayPnl = dayItems.fold(BigDecimal.ZERO) { acc, item -> acc.add(item.metrics.netPnl) }
                JournalDayGroup(date = date, dayNetPnl = dayPnl, items = dayItems)
            }

        val unreviewedWeekCount = run {
            val now = java.time.Instant.now()
            val weekStart = now.minus(java.time.Duration.ofDays(7))
            trades.count { details ->
                val trade = details.trade
                if (trade.status != TradeStatus.CLOSED || trade.reviewedAt != null) {
                    false
                } else {
                    val closeStamp = trade.closeTime
                        ?: details.executions.maxOfOrNull { it.executedAt }
                        ?: trade.openTime
                    closeStamp != null && !closeStamp.isBefore(weekStart) && !closeStamp.isAfter(now)
                }
            }
        }

        JournalUiState(
            query = query,
            selectedFilter = filter,
            segment = missedHolder.segment,
            groups = groups,
            missedItems = missedHolder.items,
            takenCount = trades.size,
            missedCount = missedHolder.totalCount,
            unreviewedWeekCount = unreviewedWeekCount,
            isLoading = false,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = JournalUiState(isLoading = true),
    )

    fun onQueryChange(value: String) {
        queryFlow.value = value
    }

    fun onFilterChange(filter: JournalFilter) {
        filterFlow.value = filter
    }

    fun onSegmentChange(segment: JournalSegment) {
        segmentFlow.value = segment
    }

    fun deleteTrade(details: TradeWithDetails) {
        lastDeleted = details
        viewModelScope.launch {
            repository.deleteTrade(details.trade)
        }
    }

    fun undoDelete() {
        val snapshot = lastDeleted ?: return
        lastDeleted = null
        viewModelScope.launch {
            repository.restoreTrade(snapshot)
        }
    }

    fun deleteMissedTrade(missed: MissedTradeEntity) {
        lastDeletedMissed = missed
        viewModelScope.launch {
            repository.deleteMissedTrade(missed)
        }
    }

    fun undoMissedDelete() {
        val snapshot = lastDeletedMissed ?: return
        lastDeletedMissed = null
        viewModelScope.launch {
            // Screenshot file is intentionally kept on swipe-delete so Undo
            // restores the exact card; permanent deletion happens from detail.
            repository.saveMissedTrade(snapshot.copy(id = 0L))
        }
    }
}
