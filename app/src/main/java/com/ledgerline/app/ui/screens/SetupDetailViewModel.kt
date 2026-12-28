package com.ledgerline.app.ui.screens

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerline.app.data.local.dao.TradeWithDetails
import com.ledgerline.app.data.local.entity.ScreenshotEntity
import com.ledgerline.app.data.local.entity.ScreenshotStage
import com.ledgerline.app.data.local.entity.SetupEntity
import com.ledgerline.app.data.local.entity.TradeStatus
import com.ledgerline.app.data.repository.JournalRepository
import com.ledgerline.app.data.repository.ScreenshotStore
import com.ledgerline.app.data.repository.toMetrics
import com.ledgerline.app.domain.calc.ClosedTradeSummary
import com.ledgerline.app.domain.calc.PortfolioStats
import com.ledgerline.app.domain.calc.StatsCalculator
import com.ledgerline.app.domain.calc.TradeMetrics
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

data class SetupDetailUiState(
    val setup: SetupEntity? = null,
    val stats: PortfolioStats? = null,
    val trades: List<Pair<TradeWithDetails, TradeMetrics>> = emptyList(),
    val screenshots: List<ScreenshotEntity> = emptyList(),
    val isLoading: Boolean = true,
    val deleted: Boolean = false,
)

@HiltViewModel
class SetupDetailViewModel @Inject constructor(
    private val repository: JournalRepository,
    private val screenshotStore: ScreenshotStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SetupDetailUiState())
    val uiState: StateFlow<SetupDetailUiState> = _uiState.asStateFlow()
    private var observingId: Long? = null

    fun observe(setupId: Long) {
        if (observingId == setupId) return
        observingId = setupId
        viewModelScope.launch {
            val setup = repository.getSetup(setupId)
            _uiState.value = _uiState.value.copy(setup = setup, isLoading = false)
            if (setup == null) return@launch

            launch {
                repository.observeAllTrades().collect { all ->
                    val mine = all.filter { it.trade.setupId == setupId }
                    val withMetrics = mine.map { it to it.toMetrics() }
                    val closed = withMetrics.filter { (d, _) -> d.trade.status == TradeStatus.CLOSED }
                    val stats = StatsCalculator.calculate(
                        closed.map { (_, m) -> ClosedTradeSummary(m.netPnl, m.rMultiple) },
                        java.math.BigDecimal.ZERO,
                    )
                    _uiState.value = _uiState.value.copy(
                        setup = setup,
                        stats = if (closed.isEmpty()) null else stats,
                        trades = withMetrics,
                        isLoading = false,
                    )
                }
            }
            launch {
                repository.observeScreenshotsForSetup(setupId).collect { shots ->
                    _uiState.value = _uiState.value.copy(screenshots = shots)
                }
            }
        }
    }

    fun saveSetup(name: String, description: String, rules: List<String>) {
        val current = _uiState.value.setup ?: return
        viewModelScope.launch {
            repository.saveSetup(
                current.copy(name = name, description = description, rules = rules),
            )
            val refreshed = repository.getSetup(current.id)
            if (refreshed != null) {
                _uiState.value = _uiState.value.copy(setup = refreshed)
            }
        }
    }

    fun deleteSetup() {
        val current = _uiState.value.setup ?: return
        // Remove stored example files first; row deletion cascades in Room.
        _uiState.value.screenshots.forEach { screenshotStore.deleteFile(it.filePath) }
        viewModelScope.launch {
            repository.deleteSetup(current)
            _uiState.value = _uiState.value.copy(deleted = true)
        }
    }

    fun addScreenshot(uri: Uri, stage: ScreenshotStage, caption: String) {
        val setupId = _uiState.value.setup?.id ?: return
        viewModelScope.launch {
            val path = screenshotStore.copyFromUri(uri) ?: return@launch
            repository.addScreenshot(
                ScreenshotEntity(
                    setupId = setupId,
                    stage = stage,
                    filePath = path,
                    caption = caption,
                    createdAt = Instant.now(),
                ),
            )
        }
    }

    fun deleteScreenshot(screenshot: ScreenshotEntity) {
        screenshotStore.deleteFile(screenshot.filePath)
        viewModelScope.launch {
            repository.deleteScreenshot(screenshot)
        }
    }

}
