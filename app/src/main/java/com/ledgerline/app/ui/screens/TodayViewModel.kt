package com.ledgerline.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerline.app.data.local.dao.TradeWithDetails
import com.ledgerline.app.data.local.entity.DailyMood
import com.ledgerline.app.data.local.entity.DailyReviewEntity
import com.ledgerline.app.data.local.entity.TradeStatus
import com.ledgerline.app.data.repository.JournalRepository
import com.ledgerline.app.data.repository.toMetrics
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class ChecklistItemDraft(
    val localId: Int,
    val text: String,
    val done: Boolean,
)

data class TodayUiState(
    val isLoading: Boolean = true,
    val todayNetPnl: BigDecimal = BigDecimal.ZERO,
    val todayTradeCount: Int = 0,
    val todayWins: Int = 0,
    val todayLosses: Int = 0,
    val openTrades: List<TradeWithDetails> = emptyList(),
    val mood: DailyMood = DailyMood.CALM,
    val disciplineScore: Int = 3,
    val lesson: String = "",
    val checklist: List<ChecklistItemDraft> = emptyList(),
    /** True once the stored review for today has been read into local state. */
    val reviewLoaded: Boolean = false,
)

/**
 * Encodes checklist done-state inside the plain string list column
 * (DailyReviewEntity.preMarketChecklist) without a schema change:
 * done items are saved as "[x] text", open items as "[ ] text".
 */
private const val DONE_PREFIX = "[x] "
private const val OPEN_PREFIX = "[ ] "

@HiltViewModel
class TodayViewModel @Inject constructor(
    private val repository: JournalRepository,
) : ViewModel() {

    private val today: LocalDate = LocalDate.now(ZoneId.systemDefault())
    private val _uiState = MutableStateFlow(TodayUiState())
    val uiState: StateFlow<TodayUiState> = _uiState.asStateFlow()
    private var nextChecklistId = 1
    private var lessonSaveJob: Job? = null

    init {
        viewModelScope.launch {
            combine(
                repository.observeAllTrades(),
                repository.observeDailyReview(today),
            ) { trades, review ->
                val zone = ZoneId.systemDefault()
                val previous = _uiState.value

                val todaysClosed = trades.filter { details ->
                    val trade = details.trade
                    if (trade.status != TradeStatus.CLOSED) return@filter false
                    val day = (trade.closeTime ?: trade.openTime)?.atZone(zone)?.toLocalDate()
                    day == today
                }
                var net = BigDecimal.ZERO
                var wins = 0
                var losses = 0
                todaysClosed.forEach { details ->
                    val pnl = details.toMetrics().netPnl
                    net = net.add(pnl)
                    when {
                        pnl > BigDecimal.ZERO -> wins++
                        pnl < BigDecimal.ZERO -> losses++
                    }
                }

                val reviewState = if (!previous.reviewLoaded) {
                    val restored = review?.preMarketChecklist.orEmpty().map { raw ->
                        val done = raw.startsWith(DONE_PREFIX)
                        val text = raw.removePrefix(DONE_PREFIX).removePrefix(OPEN_PREFIX)
                        ChecklistItemDraft(localId = nextChecklistId++, text = text, done = done)
                    }
                    _uiState.update {
                        it.copy(
                            mood = review?.mood ?: DailyMood.CALM,
                            disciplineScore = review?.disciplineScore ?: 3,
                            lesson = review?.lesson.orEmpty(),
                            checklist = restored,
                            reviewLoaded = true,
                        )
                    }
                    _uiState.value
                } else {
                    previous
                }

                reviewState.copy(
                    isLoading = false,
                    todayNetPnl = net,
                    todayTradeCount = todaysClosed.size,
                    todayWins = wins,
                    todayLosses = losses,
                    openTrades = trades.filter { it.trade.status == TradeStatus.OPEN },
                )
            }.collect { merged ->
                _uiState.value = merged
            }
        }
    }

    fun setMood(mood: DailyMood) {
        _uiState.update { it.copy(mood = mood) }
        persistReview()
    }

    fun setDisciplineScore(score: Int) {
        _uiState.update { it.copy(disciplineScore = score.coerceIn(1, 5)) }
        persistReview()
    }

    fun updateLesson(value: String) {
        _uiState.update { it.copy(lesson = value) }
        // Debounce lesson autosave so typing doesn't write to Room per keystroke.
        lessonSaveJob?.cancel()
        lessonSaveJob = viewModelScope.launch {
            delay(700)
            persistReview()
        }
    }

    fun addChecklistItem(text: String) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        _uiState.update {
            it.copy(checklist = it.checklist + ChecklistItemDraft(nextChecklistId++, cleaned, done = false))
        }
        persistReview()
    }

    fun toggleChecklistItem(localId: Int) {
        _uiState.update { state ->
            state.copy(
                checklist = state.checklist.map { item ->
                    if (item.localId == localId) item.copy(done = !item.done) else item
                },
            )
        }
        persistReview()
    }

    fun removeChecklistItem(localId: Int) {
        _uiState.update { state ->
            state.copy(checklist = state.checklist.filterNot { it.localId == localId })
        }
        persistReview()
    }

    private fun persistReview() {
        val state = _uiState.value
        val entity = DailyReviewEntity(
            date = today,
            mood = state.mood,
            disciplineScore = state.disciplineScore,
            lesson = state.lesson,
            preMarketChecklist = state.checklist.map { item ->
                (if (item.done) DONE_PREFIX else OPEN_PREFIX) + item.text
            },
        )
        viewModelScope.launch {
            repository.saveDailyReview(entity)
        }
    }
}
