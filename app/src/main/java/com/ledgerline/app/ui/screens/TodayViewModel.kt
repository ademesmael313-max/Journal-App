package com.ledgerline.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerline.app.data.local.dao.TradeWithDetails
import com.ledgerline.app.data.local.entity.AccountEntity
import com.ledgerline.app.data.local.entity.DailyMood
import com.ledgerline.app.data.local.entity.DailyReviewEntity
import com.ledgerline.app.data.local.entity.TradeStatus
import com.ledgerline.app.data.repository.JournalRepository
import com.ledgerline.app.data.repository.SettingsRepository
import com.ledgerline.app.data.repository.TradeMetricsCache
import com.ledgerline.app.data.repository.toStreakInput
import com.ledgerline.app.domain.streak.DayStatus
import com.ledgerline.app.domain.streak.RuleStreakCalculator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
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
    /** Daily loss limit percent of starting balance; null when the meter is disabled (0). */
    val lossLimitPercent: BigDecimal? = null,
    /** Derived currency amount = startingBalance * percent / 100; null when disabled. */
    val lossLimitAmount: BigDecimal? = null,
    /** Percent of the daily limit consumed by today's losses (0 when net >= 0). */
    val lossUsedPercent: BigDecimal = BigDecimal.ZERO,
    // ---- Rule Streaks ----
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val todayStreakStatus: DayStatus = DayStatus.IN_PROGRESS,
    /** A milestone (5/10/20/50) just reached and not yet celebrated. */
    val pendingMilestone: Int? = null,
    val mood: DailyMood = DailyMood.CALM,
    val disciplineScore: Int = 3,
    val lesson: String = "",
    val checklist: List<ChecklistItemDraft> = emptyList(),
    /** True once the stored review for the current day has been read into local state. */
    val reviewLoaded: Boolean = false,
)

/**
 * Encodes checklist done-state inside the plain string list column
 * (DailyReviewEntity.preMarketChecklist) without a schema change:
 * done items are saved as "[x] text", open items as "[ ] text".
 */
private const val DONE_PREFIX = "[x] "
private const val OPEN_PREFIX = "[ ] "

/**
 * Milliseconds from [now] until the next local midnight (plus a 1s buffer so
 * the emitted date is safely past the boundary), at least 1s. Drives the
 * ViewModel's day ticker so an app left open overnight rolls over cleanly.
 */
internal fun millisUntilNextMidnight(now: LocalDateTime): Long {
    val until = Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay()).toMillis()
    return (until + 1_000).coerceAtLeast(1_000)
}

private data class StreakInputs(
    val trades: List<TradeWithDetails>,
    val reviews: List<DailyReviewEntity>,
    val account: AccountEntity?,
    val lossLimitPercent: BigDecimal,
    val seenMilestones: Set<Int>,
)

@HiltViewModel
class TodayViewModel @Inject constructor(
    private val repository: JournalRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val zoneId: ZoneId = ZoneId.systemDefault()

    /**
     * Current device-zone date, refreshed at every local midnight. All
     * "today" logic keys off this flow instead of a date captured when the
     * ViewModel was created, so leaving the app open overnight can never
     * show (or save a review into) yesterday.
     */
    private val todayFlow: StateFlow<LocalDate> = flow {
        while (true) {
            val now = LocalDateTime.now(zoneId)
            emit(now.toLocalDate())
            delay(millisUntilNextMidnight(now))
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, LocalDate.now(zoneId))

    private val _uiState = MutableStateFlow(TodayUiState())
    val uiState: StateFlow<TodayUiState> = _uiState.asStateFlow()
    private var nextChecklistId = 1
    private var lessonSaveJob: Job? = null
    /** Date whose stored review has been restored into local state. */
    private var loadedReviewDate: LocalDate? = null
    private val metricsCache = TradeMetricsCache()

    init {
        viewModelScope.launch {
            combine(
                repository.observeAllTrades(),
                repository.observeAllDailyReviews(),
                repository.observePrimaryAccount(),
                settingsRepository.dailyLossLimitPercent,
                todayFlow,
            ) { trades, reviews, account, lossLimitPercent, todayNow ->
                val previous = _uiState.value
                metricsCache.retainFor(trades)

                // NOTE (deliberate definition, kept distinct from the widget
                // and P&L calendar): today's headline P&L and loss meter
                // count whole trades by their close date. Partial exits of
                // still-open trades realize into the widget/calendar on
                // their exit day instead — the screen labels this for users.
                val todaysClosed = trades.filter { details ->
                    val trade = details.trade
                    if (trade.status != TradeStatus.CLOSED) return@filter false
                    val day = (trade.closeTime ?: trade.openTime)?.atZone(zoneId)?.toLocalDate()
                    day == todayNow
                }
                var net = BigDecimal.ZERO
                var wins = 0
                var losses = 0
                todaysClosed.forEach { details ->
                    val pnl = metricsCache.metricsFor(details).netPnl
                    net = net.add(pnl)
                    when {
                        pnl > BigDecimal.ZERO -> wins++
                        pnl < BigDecimal.ZERO -> losses++
                    }
                }

                val review = reviews.firstOrNull { it.date == todayNow }
                val reviewState = if (loadedReviewDate != todayNow) {
                    // New day (first load or midnight rollover): drop any
                    // pending debounced save aimed at the previous day, then
                    // restore this date's stored review.
                    lessonSaveJob?.cancel()
                    val restored = review?.preMarketChecklist.orEmpty().map { raw ->
                        val done = raw.startsWith(DONE_PREFIX)
                        val text = raw.removePrefix(DONE_PREFIX).removePrefix(OPEN_PREFIX)
                        ChecklistItemDraft(localId = nextChecklistId++, text = text, done = done)
                    }
                    loadedReviewDate = todayNow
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

                val startingBalance = account?.startingBalance ?: BigDecimal("10000.00")
                val limitAmount = if (lossLimitPercent > BigDecimal.ZERO) {
                    startingBalance
                        .multiply(lossLimitPercent)
                        .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                } else {
                    null
                }
                val usedPercent = if (limitAmount != null &&
                    limitAmount > BigDecimal.ZERO && net < BigDecimal.ZERO
                ) {
                    net.abs()
                        .multiply(BigDecimal.valueOf(100))
                        .divide(limitAmount, 1, RoundingMode.HALF_UP)
                } else {
                    BigDecimal.ZERO
                }

                reviewState.copy(
                    isLoading = false,
                    todayNetPnl = net,
                    todayTradeCount = todaysClosed.size,
                    todayWins = wins,
                    todayLosses = losses,
                    openTrades = trades.filter { it.trade.status == TradeStatus.OPEN },
                    lossLimitPercent = if (limitAmount != null) lossLimitPercent else null,
                    lossLimitAmount = limitAmount,
                    lossUsedPercent = usedPercent,
                )
            }.collect { merged ->
                // Preserve streak fields owned by the streak collector below.
                _uiState.update { current ->
                    merged.copy(
                        currentStreak = current.currentStreak,
                        bestStreak = current.bestStreak,
                        todayStreakStatus = current.todayStreakStatus,
                        pendingMilestone = current.pendingMilestone,
                    )
                }
            }
        }

        // Rule Streaks: recompute whenever trades, reviews, account, the loss
        // limit, seen milestones, or the calendar day changes (covers
        // add/edit/delete recalc and midnight rollover).
        viewModelScope.launch {
            val streakInputs = combine(
                repository.observeAllTrades(),
                repository.observeAllDailyReviews(),
                repository.observePrimaryAccount(),
                settingsRepository.dailyLossLimitPercent,
                settingsRepository.seenStreakMilestones,
            ) { trades, reviews, account, lossLimitPercent, seenMilestones ->
                StreakInputs(trades, reviews, account, lossLimitPercent, seenMilestones)
            }
            combine(streakInputs, todayFlow) { inputs, todayNow ->
                val startingBalance = inputs.account?.startingBalance ?: BigDecimal("10000.00")
                val limitAmount = if (inputs.lossLimitPercent > BigDecimal.ZERO) {
                    startingBalance
                        .multiply(inputs.lossLimitPercent)
                        .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                } else {
                    null
                }
                val result = RuleStreakCalculator.calculate(
                    trades = inputs.trades.map { details ->
                        details.toStreakInput(metricsCache.metricsFor(details))
                    },
                    reviewDates = inputs.reviews.map { it.date }.toSet(),
                    dailyLossLimitAmount = limitAmount,
                    zone = zoneId,
                    today = todayNow,
                    windowStart = todayNow,
                )
                Triple(result, inputs.seenMilestones, todayNow)
            }.collect { (result, seenMilestones, _) ->
                val newMilestone = RuleStreakCalculator.MILESTONES.firstOrNull { milestone ->
                    milestone == result.currentStreak && milestone !in seenMilestones
                }
                _uiState.update { state ->
                    state.copy(
                        currentStreak = result.currentStreak,
                        bestStreak = result.bestStreak,
                        todayStreakStatus = result.todayStatus,
                        pendingMilestone = newMilestone ?: state.pendingMilestone,
                    )
                }
            }
        }
    }

    /** Marks a milestone as celebrated so its animation shows only once. */
    fun acknowledgeMilestone(milestone: Int) {
        _uiState.update { state ->
            if (state.pendingMilestone == milestone) state.copy(pendingMilestone = null) else state
        }
        viewModelScope.launch {
            settingsRepository.addSeenStreakMilestone(milestone)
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
        viewModelScope.launch {
            // Read state and the date again at save time: a debounced lesson
            // save must land on the day it fires, never the day typing began.
            val state = _uiState.value
            val dateNow = LocalDate.now(zoneId)
            val entity = DailyReviewEntity(
                date = dateNow,
                mood = state.mood,
                disciplineScore = state.disciplineScore,
                lesson = state.lesson,
                preMarketChecklist = state.checklist.map { item ->
                    (if (item.done) DONE_PREFIX else OPEN_PREFIX) + item.text
                },
            )
            // Preserve fields this screen does not edit (the P&L calendar's
            // high-impact-news flag) instead of resetting them to defaults.
            val preservedNewsFlag = repository.observeDailyReview(dateNow)
                .firstOrNull()?.highImpactNews ?: false
            repository.saveDailyReview(entity.copy(highImpactNews = preservedNewsFlag))
        }
    }
}
