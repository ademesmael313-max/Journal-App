package com.ledgerline.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerline.app.data.local.entity.MissedOutcome
import com.ledgerline.app.data.local.entity.MissedTradeEntity
import com.ledgerline.app.data.repository.JournalRepository
import com.ledgerline.app.data.repository.ScreenshotStore
import com.ledgerline.app.domain.missed.MissedTradeCalculator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

data class MissedTradeDetailUiState(
    val missed: MissedTradeEntity? = null,
    val setupName: String? = null,
    val hypotheticalR: BigDecimal? = null,
    val isLoading: Boolean = true,
    val deleted: Boolean = false,
)

@HiltViewModel
class MissedTradeDetailViewModel @Inject constructor(
    private val repository: JournalRepository,
    private val screenshotStore: ScreenshotStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MissedTradeDetailUiState())
    val uiState: StateFlow<MissedTradeDetailUiState> = _uiState.asStateFlow()
    private var observingId: Long? = null

    fun observe(missedTradeId: Long) {
        if (observingId == missedTradeId) return
        observingId = missedTradeId
        viewModelScope.launch {
            combine(
                repository.observeMissedTrade(missedTradeId),
                repository.observeSetups(),
            ) { missed, setups ->
                val setupName = setups.firstOrNull { it.id == missed?.setupId }?.name
                val hypotheticalR = missed?.let {
                    MissedTradeCalculator.hypotheticalR(
                        entry = it.entryPrice,
                        stop = it.stopPrice,
                        target = it.targetPrice,
                        outcome = it.outcome,
                    )
                }
                MissedTradeDetailUiState(
                    missed = missed,
                    setupName = setupName,
                    hypotheticalR = hypotheticalR,
                    isLoading = false,
                )
            }.collect { combined ->
                _uiState.update { current ->
                    combined.copy(deleted = current.deleted && combined.missed == null)
                }
            }
        }
    }

    /** Fills in (or changes) the outcome without leaving the detail screen. */
    fun setOutcome(outcome: MissedOutcome) {
        val current = _uiState.value.missed ?: return
        viewModelScope.launch {
            repository.saveMissedTrade(current.copy(outcome = outcome))
        }
    }

    fun delete() {
        val current = _uiState.value.missed ?: return
        current.screenshotPath?.let { screenshotStore.deleteFile(it) }
        viewModelScope.launch {
            repository.deleteMissedTrade(current)
            _uiState.update { it.copy(deleted = true) }
        }
    }
}
