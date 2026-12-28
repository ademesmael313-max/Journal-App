package com.ledgerline.app.ui.screens

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerline.app.data.local.entity.TradeStatus
import com.ledgerline.app.data.repository.JournalRepository
import com.ledgerline.app.data.repository.VoiceNoteRecorder
import com.ledgerline.app.data.repository.VoiceNoteStore
import com.ledgerline.app.data.repository.toMetrics
import com.ledgerline.app.data.repository.toReplayInput
import com.ledgerline.app.domain.replay.ReplayCard
import com.ledgerline.app.domain.replay.ReplayStory
import com.ledgerline.app.domain.replay.TradeReplayBuilder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

data class TradeReplayUiState(
    val stories: List<ReplayStory> = emptyList(),
    /** All cards flattened across stories, in pager order. */
    val pages: List<ReplayCard> = emptyList(),
    val isLoading: Boolean = true,
    val recordingTradeId: Long? = null,
    val recordingError: String? = null,
)

@HiltViewModel
class TradeReplayViewModel @Inject constructor(
    private val repository: JournalRepository,
    private val voiceNoteStore: VoiceNoteStore,
    private val voiceNoteRecorder: VoiceNoteRecorder,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TradeReplayUiState())
    val uiState: StateFlow<TradeReplayUiState> = _uiState.asStateFlow()

    private var loadKey: String? = null
    /** Frozen queue membership for this session (week queue is snapshotted once). */
    private var queueTradeIds: List<Long>? = null

    /** Page restored after rotation/process death (clamped by the pager). */
    val initialPage: Int get() = savedStateHandle[PAGED_KEY] ?: 0

    fun savePage(page: Int) {
        savedStateHandle[PAGED_KEY] = page
    }

    fun loadIfNeeded(tradeId: Long?, weekQueue: Boolean) {
        val key = if (weekQueue) "week" else "trade-$tradeId"
        if (loadKey == key) return
        loadKey = key
        queueTradeIds = if (weekQueue) null else listOfNotNull(tradeId)

        viewModelScope.launch {
            combine(
                repository.observeAllTrades(),
                repository.observeAccounts(),
                repository.observeAllScreenshots(),
            ) { trades, accounts, screenshots ->
                val zone = ZoneId.systemDefault()
                val currenciesByAccount = accounts.associate { it.id to it.currency }
                val screenshotsByTrade = screenshots
                    .filter { it.tradeId != null }
                    .groupBy { it.tradeId!! }

                val inputs = trades.map { details ->
                    details.toReplayInput(
                        metrics = details.toMetrics(),
                        screenshots = screenshotsByTrade[details.trade.id].orEmpty(),
                        currency = currenciesByAccount[details.trade.accountId].orEmpty(),
                    )
                }

                if (queueTradeIds == null) {
                    // Week mode: freeze membership on first emission so the
                    // queue doesn't mutate under the reader mid-session.
                    queueTradeIds = TradeReplayBuilder
                        .unreviewedThisWeek(inputs, Instant.now())
                        .map { it.tradeId }
                }

                val queuedInputs = inputs.filter { it.tradeId in queueTradeIds.orEmpty() }
                val stories = TradeReplayBuilder.buildStories(queuedInputs, zone)
                Triple(stories, stories.flatMap { it.cards }, queuedInputs)
            }.collect { (stories, pages, _) ->
                _uiState.update {
                    it.copy(stories = stories, pages = pages, isLoading = false)
                }
            }
        }
    }

    fun updateNextTimeLine(tradeId: Long, line: String) {
        viewModelScope.launch {
            repository.updateNextTimeLine(tradeId, line)
        }
    }

    fun markReviewed(tradeId: Long) {
        viewModelScope.launch {
            repository.markTradeReviewed(tradeId, Instant.now())
        }
    }

    fun startRecording(tradeId: Long) {
        if (voiceNoteRecorder.start()) {
            _uiState.update {
                it.copy(recordingTradeId = tradeId, recordingError = null)
            }
        } else {
            _uiState.update {
                it.copy(
                    recordingTradeId = null,
                    recordingError = "Couldn't start recording. Check the microphone permission.",
                )
            }
        }
    }

    fun stopRecording() {
        val tradeId = _uiState.value.recordingTradeId ?: return
        val path = voiceNoteRecorder.stop()
        _uiState.update { it.copy(recordingTradeId = null) }
        if (path == null) {
            _uiState.update {
                it.copy(recordingError = "Recording failed — nothing was saved.")
            }
            return
        }
        // Delete the note being replaced, if any.
        _uiState.value.stories
            .flatMap { it.cards }
            .firstOrNull { it.tradeId == tradeId }
            ?.voiceNotePath
            ?.let { oldPath -> if (oldPath != path) voiceNoteStore.deleteFile(oldPath) }

        viewModelScope.launch {
            repository.updateTradeVoiceNote(tradeId, path)
        }
    }

    fun cancelRecording() {
        voiceNoteRecorder.cancel()
        _uiState.update { it.copy(recordingTradeId = null) }
    }

    fun deleteVoiceNote(tradeId: Long, path: String) {
        voiceNoteStore.deleteFile(path)
        viewModelScope.launch {
            repository.updateTradeVoiceNote(tradeId, null)
        }
    }

    override fun onCleared() {
        voiceNoteRecorder.cancel()
        super.onCleared()
    }

    private companion object {
        const val PAGED_KEY = "replay_page"
    }
}
