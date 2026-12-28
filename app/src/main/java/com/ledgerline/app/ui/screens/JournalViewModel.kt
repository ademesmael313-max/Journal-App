package com.ledgerline.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerline.app.data.local.dao.TradeWithDetails
import com.ledgerline.app.data.local.entity.TradeDirection
import com.ledgerline.app.data.local.entity.TradeStatus
import com.ledgerline.app.data.repository.JournalRepository
import com.ledgerline.app.data.repository.toMetrics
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

data class JournalUiState(
    val query: String = "",
    val selectedFilter: JournalFilter = JournalFilter.ALL,
    val groups: List<JournalDayGroup> = emptyList(),
    val isLoading: Boolean = true,
)

@HiltViewModel
class JournalViewModel @Inject constructor(
    private val repository: JournalRepository,
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val filterFlow = MutableStateFlow(JournalFilter.ALL)
    private var lastDeleted: TradeWithDetails? = null

    val uiState: StateFlow<JournalUiState> = combine(
        repository.observeAllTrades(),
        queryFlow,
        filterFlow,
    ) { trades, query, filter ->
        val zone = ZoneId.systemDefault()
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
                metrics = details.toMetrics(),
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

        JournalUiState(
            query = query,
            selectedFilter = filter,
            groups = groups,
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
}
