package com.ledgerline.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerline.app.data.local.dao.TradeWithDetails
import com.ledgerline.app.data.repository.JournalRepository
import com.ledgerline.app.data.repository.toMetrics
import com.ledgerline.app.domain.calc.TradeMetrics
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TradeDetailUiState(
    val details: TradeWithDetails? = null,
    val metrics: TradeMetrics? = null,
    val isLoading: Boolean = true,
    val deleted: Boolean = false,
)

@HiltViewModel
class TradeDetailViewModel @Inject constructor(
    private val repository: JournalRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TradeDetailUiState())
    val uiState: StateFlow<TradeDetailUiState> = _uiState.asStateFlow()
    private var observingId: Long? = null

    fun observe(tradeId: Long) {
        if (observingId == tradeId) return
        observingId = tradeId
        viewModelScope.launch {
            repository.observeTrade(tradeId).collect { details ->
                _uiState.value = TradeDetailUiState(
                    details = details,
                    metrics = details?.toMetrics(),
                    isLoading = false,
                )
            }
        }
    }

    fun delete() {
        val trade = _uiState.value.details?.trade ?: return
        viewModelScope.launch {
            repository.deleteTrade(trade)
            _uiState.value = _uiState.value.copy(deleted = true)
        }
    }
}
