package com.ledgerline.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerline.app.data.local.entity.AccountEntity
import com.ledgerline.app.data.local.entity.DailyReviewEntity
import com.ledgerline.app.data.local.entity.TradeWithDetails
import com.ledgerline.app.data.repository.JournalRepository
import com.ledgerline.app.data.repository.SettingsRepository
import com.ledgerline.app.data.repository.toCalendarInput
import com.ledgerline.app.domain.calendar.CalendarAccountInput
import com.ledgerline.app.domain.calendar.CalendarTradeInput
import com.ledgerline.app.domain.calendar.PnlCalendarFormat
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

/** Value unit shown in calendar cells, summary and the day sheet. */
enum class PnlCalendarViewMode { MONEY, R, PERCENT }

/** Per-day markers decoded from the daily review row (checklist + note + news flag). */
data class CalendarDayMarkers(
    val checklistDone: Boolean = false,
    val checklistDoneCount: Int = 0,
    val checklistTotal: Int = 0,
    val highImpactNews: Boolean = false,
    val note: String = "",
    val checklistItems: List<Pair<String, Boolean>> = emptyList(),
)

data class PnlCalendarUiState(
    val isLoading: Boolean = true,
    val accounts: List<CalendarAccountInput> = emptyList(),
    /** Null = all accounts (only offered when they share one currency). */
    val selectedAccountId: Long? = null,
    val canSelectAllAccounts: Boolean = false,
    val currencyCode: String = "USD",
    val currencySymbol: String = "$",
    /** Sum of the selected accounts' starting balances (single currency). */
    val startingBalance: BigDecimal = BigDecimal.ZERO,
    /** Trades of the selected accounts only, as pure calendar inputs. */
    val trades: List<CalendarTradeInput> = emptyList(),
    val month: YearMonth = YearMonth.now(),
    val viewMode: PnlCalendarViewMode = PnlCalendarViewMode.MONEY,
    val hideAmounts: Boolean = false,
    val markersByDate: Map<LocalDate, CalendarDayMarkers> = emptyMap(),
    val today: LocalDate = LocalDate.now(),
    /** Device zone the calculator buckets exit days in. */
    val zone: ZoneId = ZoneId.systemDefault(),
) {
    val selectedAccountName: String
        get() = accounts.firstOrNull { it.id == selectedAccountId }?.name
            ?: if (canSelectAllAccounts) "All accounts" else ""
}

private const val CAL_CHECKLIST_DONE_PREFIX = "[x] "
private const val CAL_CHECKLIST_OPEN_PREFIX = "[ ] "

@HiltViewModel
class PnlCalendarViewModel @Inject constructor(
    private val repository: JournalRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val zone: ZoneId = ZoneId.systemDefault()
    private val accountSelectionFlow = MutableStateFlow<Long?>(null)
    private val monthFlow = MutableStateFlow(YearMonth.now(zone))
    private val viewModeFlow = MutableStateFlow(PnlCalendarViewMode.MONEY)

    private data class DataSnapshot(
        val accounts: List<AccountEntity>,
        val trades: List<TradeWithDetails>,
        val reviews: List<DailyReviewEntity>,
        val hideAmounts: Boolean,
    )

    private val dataFlow = combine(
        repository.observeAccounts(),
        repository.observeAllTrades(),
        repository.observeAllDailyReviews(),
        settingsRepository.calendarHideAmounts,
    ) { accounts, trades, reviews, hideAmounts ->
        DataSnapshot(accounts, trades, reviews, hideAmounts)
    }

    val uiState: StateFlow<PnlCalendarUiState> = combine(
        dataFlow,
        accountSelectionFlow,
        monthFlow,
        viewModeFlow,
    ) { data, requestedAccountId, month, viewMode ->
        val accounts = data.accounts.map { it.toCalendarInput() }
        val allSameCurrency = accounts.isNotEmpty() &&
            accounts.map { it.currency.uppercase() }.distinct().size == 1

        // Resolve the effective selection: an explicit existing account wins;
        // otherwise "all" when every account shares one currency (amounts may
        // never blend currencies), else the first account.
        val effectiveAccountId: Long? = when {
            requestedAccountId != null && accounts.any { it.id == requestedAccountId } ->
                requestedAccountId
            allSameCurrency -> null
            else -> accounts.firstOrNull()?.id
        }
        val selectedAccounts = if (effectiveAccountId == null) {
            accounts
        } else {
            accounts.filter { it.id == effectiveAccountId }
        }
        val selectedIds = selectedAccounts.map { it.id }.toSet()
        val currencyCode = selectedAccounts.firstOrNull()?.currency ?: "USD"

        PnlCalendarUiState(
            isLoading = false,
            accounts = accounts,
            selectedAccountId = effectiveAccountId,
            canSelectAllAccounts = allSameCurrency,
            currencyCode = currencyCode,
            currencySymbol = PnlCalendarFormat.currencySymbol(currencyCode),
            startingBalance = selectedAccounts.fold(BigDecimal.ZERO) { acc, account ->
                acc.add(account.startingBalance)
            },
            trades = data.trades
                .map { it.toCalendarInput() }
                .filter { it.accountId in selectedIds },
            month = month,
            viewMode = viewMode,
            hideAmounts = data.hideAmounts,
            markersByDate = data.reviews.associate { it.date to it.toMarkers() },
            today = LocalDate.now(zone),
            zone = zone,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PnlCalendarUiState(
            month = YearMonth.now(zone),
            today = LocalDate.now(zone),
            zone = zone,
        ),
    )

    fun goToMonth(month: YearMonth) {
        if (monthFlow.value != month) monthFlow.value = month
    }

    /** Null selects "all accounts" (only reachable when they share a currency). */
    fun selectAccount(accountId: Long?) {
        accountSelectionFlow.value = accountId
    }

    fun setViewMode(mode: PnlCalendarViewMode) {
        viewModeFlow.value = mode
    }

    fun setHideAmounts(hideAmounts: Boolean) {
        viewModelScope.launch { settingsRepository.setCalendarHideAmounts(hideAmounts) }
    }

    fun setHighImpactNews(date: LocalDate, flagged: Boolean) {
        viewModelScope.launch { repository.setDailyReviewHighImpactNews(date, flagged) }
    }

    private fun DailyReviewEntity.toMarkers(): CalendarDayMarkers {
        val items = preMarketChecklist.map { raw ->
            val done = raw.startsWith(CAL_CHECKLIST_DONE_PREFIX)
            val text = raw.removePrefix(CAL_CHECKLIST_DONE_PREFIX).removePrefix(CAL_CHECKLIST_OPEN_PREFIX)
            text to done
        }
        return CalendarDayMarkers(
            checklistDone = items.isNotEmpty() && items.all { it.second },
            checklistDoneCount = items.count { it.second },
            checklistTotal = items.size,
            highImpactNews = highImpactNews,
            note = lesson,
            checklistItems = items,
        )
    }
}
