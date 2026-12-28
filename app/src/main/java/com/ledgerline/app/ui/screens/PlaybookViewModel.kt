package com.ledgerline.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerline.app.data.local.entity.SetupEntity
import com.ledgerline.app.data.local.entity.TagCategory
import com.ledgerline.app.data.local.entity.TagEntity
import com.ledgerline.app.data.local.entity.TradeStatus
import com.ledgerline.app.data.repository.JournalRepository
import com.ledgerline.app.data.repository.toMetrics
import com.ledgerline.app.domain.calc.ClosedTradeSummary
import com.ledgerline.app.domain.calc.StatsCalculator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

data class SetupSummary(
    val setup: SetupEntity,
    val totalTrades: Int,
    val closedTrades: Int,
    val winRatePercent: BigDecimal?,
    val netPnl: BigDecimal,
    val avgR: BigDecimal?,
)

data class PlaybookUiState(
    val isLoading: Boolean = true,
    val setups: List<SetupSummary> = emptyList(),
    val tagsByCategory: Map<TagCategory, List<TagEntity>> = emptyMap(),
)

@HiltViewModel
class PlaybookViewModel @Inject constructor(
    private val repository: JournalRepository,
) : ViewModel() {

    val uiState: StateFlow<PlaybookUiState> = combine(
        repository.observeSetups(),
        repository.observeAllTrades(),
        repository.observeTags(),
    ) { setups, trades, tags ->
        val summaries = setups.map { setup ->
            val setupTrades = trades.filter { it.trade.setupId == setup.id }
            val closedMetrics = setupTrades
                .filter { it.trade.status == TradeStatus.CLOSED }
                .map { it.toMetrics() }
            val stats = StatsCalculator.calculate(
                closedMetrics.map { ClosedTradeSummary(it.netPnl, it.rMultiple) },
                BigDecimal.ZERO,
            )
            SetupSummary(
                setup = setup,
                totalTrades = setupTrades.size,
                closedTrades = closedMetrics.size,
                winRatePercent = if (closedMetrics.isEmpty()) null else stats.winRate,
                netPnl = stats.totalNetPnl,
                avgR = stats.expectancyR,
            )
        }.sortedByDescending { it.netPnl }

        PlaybookUiState(
            isLoading = false,
            setups = summaries,
            tagsByCategory = tags.groupBy { it.category },
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PlaybookUiState(isLoading = true),
    )

    init {
        viewModelScope.launch {
            repository.ensureSeedTags()
        }
    }

    fun saveSetup(id: Long?, name: String, description: String, rules: List<String>) {
        viewModelScope.launch {
            repository.saveSetup(
                SetupEntity(
                    id = id ?: 0L,
                    name = name,
                    description = description,
                    rules = rules,
                ),
            )
        }
    }

    fun deleteSetup(setup: SetupEntity) {
        viewModelScope.launch {
            repository.deleteSetup(setup)
        }
    }

    fun addTag(name: String, category: TagCategory) {
        viewModelScope.launch {
            repository.createTag(name, category)
        }
    }

    fun deleteTag(tag: TagEntity) {
        viewModelScope.launch {
            repository.deleteTag(tag)
        }
    }
}
