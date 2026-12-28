package com.ledgerline.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerline.app.data.repository.JournalRepository
import com.ledgerline.app.data.repository.SettingsRepository
import com.ledgerline.app.data.repository.toStreakInput
import com.ledgerline.app.domain.streak.BrokenRuleStat
import com.ledgerline.app.domain.streak.DayEvaluation
import com.ledgerline.app.domain.streak.RuleStreakCalculator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

data class StreakDetailUiState(
    val isLoading: Boolean = true,
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val daysByDate: Map<LocalDate, DayEvaluation> = emptyMap(),
    val mostBrokenRule: BrokenRuleStat? = null,
    val visibleMonth: YearMonth = YearMonth.now(ZoneId.systemDefault()),
    val today: LocalDate = LocalDate.now(ZoneId.systemDefault()),
)

@HiltViewModel
class StreakDetailViewModel @Inject constructor(
    repository: JournalRepository,
    settingsRepository: SettingsRepository,
) : ViewModel() {

    private val zone: ZoneId = ZoneId.systemDefault()
    private val today: LocalDate = LocalDate.now(zone)
    private val visibleMonthFlow = MutableStateFlow(YearMonth.from(today))

    val uiState: StateFlow<StreakDetailUiState> = combine(
        repository.observeAllTrades(),
        repository.observeAllDailyReviews(),
        repository.observePrimaryAccount(),
        settingsRepository.dailyLossLimitPercent,
        visibleMonthFlow,
    ) { trades, reviews, account, lossLimitPercent, visibleMonth ->
        val startingBalance = account?.startingBalance ?: BigDecimal("10000.00")
        val limitAmount = if (lossLimitPercent > BigDecimal.ZERO) {
            startingBalance
                .multiply(lossLimitPercent)
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
        } else {
            null
        }
        val result = RuleStreakCalculator.calculate(
            trades = trades.map { it.toStreakInput() },
            reviewDates = reviews.map { it.date }.toSet(),
            dailyLossLimitAmount = limitAmount,
            zone = zone,
            today = today,
            windowStart = visibleMonth.atDay(1),
        )
        StreakDetailUiState(
            isLoading = false,
            currentStreak = result.currentStreak,
            bestStreak = result.bestStreak,
            daysByDate = result.days.associateBy { it.date },
            mostBrokenRule = result.mostBrokenRule,
            visibleMonth = visibleMonth,
            today = today,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StreakDetailUiState(
            visibleMonth = YearMonth.from(today),
            today = today,
        ),
    )

    fun previousMonth() {
        visibleMonthFlow.update { month -> month.minusMonths(1) }
    }

    fun nextMonth() {
        visibleMonthFlow.update { month ->
            val next = month.plusMonths(1)
            if (next.isAfter(YearMonth.from(today))) month else next
        }
    }
}
