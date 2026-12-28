package com.ledgerline.app.ui.screens

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerline.app.data.local.entity.MissedOutcome
import com.ledgerline.app.data.local.entity.MissedReason
import com.ledgerline.app.data.local.entity.MissedTradeEntity
import com.ledgerline.app.data.local.entity.SetupEntity
import com.ledgerline.app.data.local.entity.TradeDirection
import com.ledgerline.app.data.repository.JournalRepository
import com.ledgerline.app.data.repository.ScreenshotStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.Instant
import javax.inject.Inject

data class MissedTradeUiState(
    val missedTradeId: Long? = null,
    val symbol: String = "",
    val direction: TradeDirection = TradeDirection.LONG,
    val reason: MissedReason = MissedReason.HESITATION,
    val setups: List<SetupEntity> = emptyList(),
    val selectedSetupId: Long? = null,
    val entryPrice: String = "",
    val stopPrice: String = "",
    val targetPrice: String = "",
    val outcome: MissedOutcome = MissedOutcome.UNKNOWN,
    val note: String = "",
    val screenshotPath: String? = null,
    val missedAtLabel: String? = null,
    val errorMessage: String? = null,
    val isSaving: Boolean = false,
    val savedSuccessfully: Boolean = false,
)

@HiltViewModel
class MissedTradeViewModel @Inject constructor(
    private val repository: JournalRepository,
    private val screenshotStore: ScreenshotStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MissedTradeUiState())
    val uiState: StateFlow<MissedTradeUiState> = _uiState.asStateFlow()
    private var loadedMissedTradeId: Long? = null
    private var loadedMissedAt: Instant? = null
    private var previousScreenshotPath: String? = null
    private var newlyAttachedPath: String? = null

    init {
        viewModelScope.launch {
            repository.observeSetups().collect { setups ->
                _uiState.update { it.copy(setups = setups) }
            }
        }
    }

    fun loadIfNeeded(missedTradeId: Long?) {
        if (missedTradeId == null || loadedMissedTradeId == missedTradeId) return
        loadedMissedTradeId = missedTradeId
        viewModelScope.launch {
            val missed = repository.getMissedTrade(missedTradeId) ?: return@launch
            loadedMissedAt = missed.missedAt
            previousScreenshotPath = missed.screenshotPath
            _uiState.update {
                it.copy(
                    missedTradeId = missed.id,
                    symbol = missed.symbol,
                    direction = missed.direction,
                    reason = missed.reason,
                    selectedSetupId = missed.setupId,
                    entryPrice = missed.entryPrice?.toPlainString().orEmpty(),
                    stopPrice = missed.stopPrice?.toPlainString().orEmpty(),
                    targetPrice = missed.targetPrice?.toPlainString().orEmpty(),
                    outcome = missed.outcome,
                    note = missed.note,
                    screenshotPath = missed.screenshotPath,
                    missedAtLabel = missed.missedAt.toString(),
                )
            }
        }
    }

    fun updateSymbol(value: String) {
        _uiState.update { it.copy(symbol = value.uppercase(), errorMessage = null) }
    }

    fun updateDirection(value: TradeDirection) {
        _uiState.update { it.copy(direction = value) }
    }

    fun updateReason(value: MissedReason) {
        _uiState.update { it.copy(reason = value) }
    }

    fun selectSetup(setupId: Long?) {
        _uiState.update { it.copy(selectedSetupId = setupId) }
    }

    fun updateEntryPrice(value: String) {
        _uiState.update { it.copy(entryPrice = value) }
    }

    fun updateStopPrice(value: String) {
        _uiState.update { it.copy(stopPrice = value) }
    }

    fun updateTargetPrice(value: String) {
        _uiState.update { it.copy(targetPrice = value) }
    }

    fun updateOutcome(value: MissedOutcome) {
        _uiState.update { it.copy(outcome = value) }
    }

    fun updateNote(value: String) {
        _uiState.update { it.copy(note = value) }
    }

    fun attachScreenshot(uri: Uri) {
        viewModelScope.launch {
            val path = screenshotStore.copyFromUri(uri) ?: return@launch
            // Replacing a just-attached (unsaved) file: clean it up right away.
            newlyAttachedPath?.let { screenshotStore.deleteFile(it) }
            newlyAttachedPath = path
            _uiState.update { it.copy(screenshotPath = path) }
        }
    }

    fun removeScreenshot() {
        val current = _uiState.value.screenshotPath
        if (current != null && current == newlyAttachedPath) {
            screenshotStore.deleteFile(current)
            newlyAttachedPath = null
        }
        _uiState.update { it.copy(screenshotPath = null) }
    }

    fun save() {
        val state = _uiState.value
        if (state.symbol.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Symbol is required") }
            return
        }
        _uiState.update { it.copy(isSaving = true, errorMessage = null) }
        viewModelScope.launch {
            val entity = MissedTradeEntity(
                id = state.missedTradeId ?: 0L,
                setupId = state.selectedSetupId,
                symbol = state.symbol.trim().uppercase(),
                direction = state.direction,
                reason = state.reason,
                entryPrice = state.entryPrice.toBigDecimalOrNullSafe(),
                stopPrice = state.stopPrice.toBigDecimalOrNullSafe(),
                targetPrice = state.targetPrice.toBigDecimalOrNullSafe(),
                outcome = state.outcome,
                note = state.note.trim(),
                screenshotPath = state.screenshotPath,
                missedAt = loadedMissedAt ?: Instant.now(),
            )
            repository.saveMissedTrade(entity)
            // Clean up the previously stored screenshot if it was replaced/removed.
            val oldPath = previousScreenshotPath
            if (oldPath != null && oldPath != state.screenshotPath) {
                screenshotStore.deleteFile(oldPath)
            }
            _uiState.update { it.copy(isSaving = false, savedSuccessfully = true) }
        }
    }

    private fun String.toBigDecimalOrNullSafe(): BigDecimal? {
        val cleaned = trim().replace(",", "")
        if (cleaned.isEmpty()) return null
        return runCatching { BigDecimal(cleaned) }.getOrNull()
    }
}
