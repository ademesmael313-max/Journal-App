package com.ledgerline.app.ui.screens

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerline.app.data.local.dao.TradeWithDetails
import com.ledgerline.app.data.local.entity.ScreenshotEntity
import com.ledgerline.app.data.local.entity.ScreenshotStage
import com.ledgerline.app.data.repository.JournalRepository
import com.ledgerline.app.data.repository.ScreenshotStore
import com.ledgerline.app.data.repository.VoiceNoteStore
import com.ledgerline.app.data.repository.toMetrics
import com.ledgerline.app.domain.calc.TradeMetrics
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

data class TradeDetailUiState(
    val details: TradeWithDetails? = null,
    val metrics: TradeMetrics? = null,
    val screenshots: List<ScreenshotEntity> = emptyList(),
    val isLoading: Boolean = true,
    val deleted: Boolean = false,
)

@HiltViewModel
class TradeDetailViewModel @Inject constructor(
    private val repository: JournalRepository,
    private val screenshotStore: ScreenshotStore,
    private val voiceNoteStore: VoiceNoteStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TradeDetailUiState())
    val uiState: StateFlow<TradeDetailUiState> = _uiState.asStateFlow()
    private var observingId: Long? = null

    fun observe(tradeId: Long) {
        if (observingId == tradeId) return
        observingId = tradeId
        viewModelScope.launch {
            repository.observeTrade(tradeId).collect { details ->
                _uiState.update {
                    it.copy(
                        details = details,
                        metrics = details?.toMetrics(),
                        isLoading = false,
                    )
                }
            }
        }
        viewModelScope.launch {
            repository.observeScreenshotsForTrade(tradeId).collect { shots ->
                _uiState.update { it.copy(screenshots = shots) }
            }
        }
    }

    fun delete() {
        val trade = _uiState.value.details?.trade ?: return
        // Stored chart images would orphan otherwise; trades cascade-delete
        // their screenshot rows, so remove the files first.
        _uiState.value.screenshots.forEach { screenshotStore.deleteFile(it.filePath) }
        trade.voiceNotePath?.let { voiceNoteStore.deleteFile(it) }
        viewModelScope.launch {
            repository.deleteTrade(trade)
            _uiState.update { it.copy(deleted = true) }
        }
    }

    fun addScreenshot(uri: Uri, stage: ScreenshotStage, caption: String) {
        val tradeId = _uiState.value.details?.trade?.id ?: observingId ?: return
        viewModelScope.launch {
            val path = screenshotStore.copyFromUri(uri) ?: return@launch
            repository.addScreenshot(
                ScreenshotEntity(
                    tradeId = tradeId,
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
