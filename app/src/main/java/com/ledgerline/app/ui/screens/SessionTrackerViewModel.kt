package com.ledgerline.app.ui.screens

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerline.app.data.local.dao.TradeWithDetails
import com.ledgerline.app.data.local.entity.ExecutionType
import com.ledgerline.app.data.repository.JournalRepository
import com.ledgerline.app.data.repository.SettingsRepository
import com.ledgerline.app.data.repository.TradeMetricsCache
import com.ledgerline.app.domain.calendar.PnlCalendarFormat
import com.ledgerline.app.domain.session.SessionCalculator
import com.ledgerline.app.domain.session.SessionDefaults
import com.ledgerline.app.domain.session.SessionId
import com.ledgerline.app.domain.session.SessionSchedule
import com.ledgerline.app.domain.session.SessionStatRow
import com.ledgerline.app.domain.session.SessionStats
import com.ledgerline.app.domain.session.SessionStatsCalculator
import com.ledgerline.app.domain.session.SessionStatus
import com.ledgerline.app.domain.session.SessionTradeInput
import com.ledgerline.app.domain.session.TransitionKind
import com.ledgerline.app.session.QuietHoursConfig
import com.ledgerline.app.session.SessionAlertConfig
import com.ledgerline.app.session.SessionAlerts
import com.ledgerline.app.session.SessionConfig
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject

// ---------------------------------------------------------------------------
// Shared config snapshot (session times + alerts + quiet hours from DataStore)
// ---------------------------------------------------------------------------

private data class SessionConfigSnapshot(
    val schedules: List<SessionSchedule>,
    val alertConfigs: Map<SessionId, SessionAlertConfig>,
    val alertsEnabled: Boolean,
    val quietHours: QuietHoursConfig,
)

@Suppress("UNCHECKED_CAST")
private fun sessionConfigFlow(settings: SettingsRepository): Flow<SessionConfigSnapshot> {
    val flows: List<Flow<*>> = SessionId.values().map { settings.sessionTimesRaw(it.name) } +
        SessionId.values().map { settings.sessionAlertsRaw(it.name) } +
        listOf(
            settings.sessionAlertsEnabled,
            settings.quietHoursEnabled,
            settings.quietHoursStart,
            settings.quietHoursEnd,
        )
    return combine(flows) { values ->
        val timesById = SessionId.values().mapIndexed { index, id ->
            id to (values[index] as String?)
        }.toMap()
        val alertsById = SessionId.values().mapIndexed { index, id ->
            id to SessionConfig.decodeAlerts(values[SessionId.values().size + index] as String?)
        }.toMap()
        val offset = SessionId.values().size * 2
        SessionConfigSnapshot(
            schedules = SessionConfig.buildSchedules(timesById),
            alertConfigs = alertsById,
            alertsEnabled = values[offset] as Boolean,
            quietHours = QuietHoursConfig(
                enabled = values[offset + 1] as Boolean,
                start = SessionConfig.parseTime(values[offset + 2] as String?)
                    ?: QuietHoursConfig().start,
                end = SessionConfig.parseTime(values[offset + 3] as String?)
                    ?: QuietHoursConfig().end,
            ),
        )
    }
}

private suspend fun persistSessionTimes(
    settings: SettingsRepository,
    context: Context,
    sessionId: SessionId,
    open: LocalTime,
    close: LocalTime,
) {
    settings.setSessionTimesRaw(sessionId.name, SessionConfig.encodeTimes(open, close))
    SessionAlerts.schedule(context)
}

private suspend fun persistAlertLead(
    settings: SettingsRepository,
    context: Context,
    sessionId: SessionId,
    kind: TransitionKind,
    leadMinutes: Int?,
) {
    val current = SessionConfig.decodeAlerts(settings.sessionAlertsRaw(sessionId.name).firstOrNull())
    val updated = if (kind == TransitionKind.OPEN) {
        current.copy(openLeadMinutes = leadMinutes)
    } else {
        current.copy(closeLeadMinutes = leadMinutes)
    }
    settings.setSessionAlertsRaw(sessionId.name, SessionConfig.encodeAlerts(updated))
    SessionAlerts.schedule(context)
}

/** Entry instant used for session tagging: first ENTRY fill, else the trade's open time. */
private fun TradeWithDetails.sessionEntryInstant(): Instant? =
    executions.filter { it.type == ExecutionType.ENTRY }.minOfOrNull { it.executedAt }
        ?: trade.openTime

// ---------------------------------------------------------------------------
// Tracker screen
// ---------------------------------------------------------------------------

data class SessionTrackerUiState(
    val isLoading: Boolean = true,
    val schedules: List<SessionSchedule> = SessionDefaults.schedules,
    val statuses: List<SessionStatus> = emptyList(),
    val nextTransition: com.ledgerline.app.domain.session.SessionTransition? = null,
    val openNow: List<SessionId> = emptyList(),
    val stats: SessionStats? = null,
    /** Primary account the stats belong to (single currency by construction). */
    val accountName: String = "",
    val currencyCode: String = "USD",
    val currencySymbol: String = "$",
    val alertsEnabled: Boolean = false,
    val alertConfigs: Map<SessionId, SessionAlertConfig> = emptyMap(),
    val quietHours: QuietHoursConfig = QuietHoursConfig(),
    val notificationsGranted: Boolean = false,
    val exactAlarmsGranted: Boolean = true,
    val zone: ZoneId = ZoneId.systemDefault(),
    val now: Instant = Instant.now(),
)

@HiltViewModel
class SessionTrackerViewModel @Inject constructor(
    private val repository: JournalRepository,
    private val settings: SettingsRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val metricsCache = TradeMetricsCache()

    val uiState: StateFlow<SessionTrackerUiState> = combine(
        sessionConfigFlow(settings),
        repository.observeAllTrades(),
        repository.observePrimaryAccount(),
        SessionConfig.tickerFlow(30_000L),
    ) { config, trades, primary, now ->
        val primaryTrades = if (primary == null) {
            emptyList()
        } else {
            trades.filter { it.trade.accountId == primary.id }
        }
        metricsCache.retainFor(primaryTrades)
        val statInputs = primaryTrades.map { details ->
            val metrics = metricsCache.metricsFor(details)
            SessionTradeInput(
                tradeId = details.trade.id,
                entryInstant = details.sessionEntryInstant(),
                netPnl = metrics.netPnl,
                rMultiple = metrics.rMultiple,
            )
        }
        val currencyCode = primary?.currency ?: "USD"
        SessionTrackerUiState(
            isLoading = false,
            schedules = config.schedules,
            statuses = SessionCalculator.statusesAt(config.schedules, now),
            nextTransition = SessionCalculator.nextTransition(config.schedules, now),
            openNow = SessionCalculator.sessionsOpenAt(config.schedules, now),
            stats = SessionStatsCalculator.calculate(statInputs, config.schedules),
            accountName = primary?.name.orEmpty(),
            currencyCode = currencyCode,
            currencySymbol = PnlCalendarFormat.currencySymbol(currencyCode),
            alertsEnabled = config.alertsEnabled,
            alertConfigs = config.alertConfigs,
            quietHours = config.quietHours,
            notificationsGranted = SessionAlerts.notificationPermissionGranted(context),
            exactAlarmsGranted = SessionAlerts.canScheduleExactAlarms(context),
            zone = ZoneId.systemDefault(),
            now = now,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SessionTrackerUiState(),
    )

    fun setSessionTimes(sessionId: SessionId, open: LocalTime, close: LocalTime) {
        viewModelScope.launch { persistSessionTimes(settings, context, sessionId, open, close) }
    }

    fun setAlertLead(sessionId: SessionId, kind: TransitionKind, leadMinutes: Int?) {
        viewModelScope.launch { persistAlertLead(settings, context, sessionId, kind, leadMinutes) }
    }

    fun setAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settings.setSessionAlertsEnabled(enabled)
            if (enabled) {
                SessionAlerts.schedule(context)
            } else {
                SessionAlerts.cancelAll(context)
            }
        }
    }

    fun setQuietHours(config: QuietHoursConfig) {
        viewModelScope.launch {
            settings.setQuietHoursEnabled(config.enabled)
            settings.setQuietHoursStart(SessionConfig.formatTime(config.start))
            settings.setQuietHoursEnd(SessionConfig.formatTime(config.end))
        }
    }
}

// ---------------------------------------------------------------------------
// Session detail screen
// ---------------------------------------------------------------------------

data class SessionDetailUiState(
    val isLoading: Boolean = true,
    val schedule: SessionSchedule = SessionDefaults.schedule(SessionId.SYDNEY),
    val status: SessionStatus? = null,
    val stat: SessionStatRow? = null,
    val alertConfig: SessionAlertConfig = SessionAlertConfig.Off,
    val accountName: String = "",
    val currencySymbol: String = "$",
    val now: Instant = Instant.now(),
    val zone: ZoneId = ZoneId.systemDefault(),
)

@HiltViewModel
class SessionDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: JournalRepository,
    private val settings: SettingsRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val metricsCache = TradeMetricsCache()

    val sessionId: SessionId =
        runCatching { SessionId.valueOf(savedStateHandle.get<String>("sessionId").orEmpty()) }
            .getOrDefault(SessionId.SYDNEY)

    val uiState: StateFlow<SessionDetailUiState> = combine(
        sessionConfigFlow(settings),
        repository.observeAllTrades(),
        repository.observePrimaryAccount(),
        SessionConfig.tickerFlow(30_000L),
    ) { config, trades, primary, now ->
        val schedule = config.schedules.first { it.id == sessionId }
        val primaryTrades = if (primary == null) {
            emptyList()
        } else {
            trades.filter { it.trade.accountId == primary.id }
        }
        metricsCache.retainFor(primaryTrades)
        val statInputs = primaryTrades.map { details ->
            val metrics = metricsCache.metricsFor(details)
            SessionTradeInput(
                tradeId = details.trade.id,
                entryInstant = details.sessionEntryInstant(),
                netPnl = metrics.netPnl,
                rMultiple = metrics.rMultiple,
            )
        }
        val stats = SessionStatsCalculator.calculate(statInputs, config.schedules)
        SessionDetailUiState(
            isLoading = false,
            schedule = schedule,
            status = SessionCalculator.statusAt(schedule, now),
            stat = stats.perSession[sessionId],
            alertConfig = config.alertConfigs[sessionId] ?: SessionAlertConfig.Off,
            accountName = primary?.name.orEmpty(),
            currencySymbol = PnlCalendarFormat.currencySymbol(primary?.currency ?: "USD"),
            now = now,
            zone = ZoneId.systemDefault(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SessionDetailUiState(
            schedule = SessionDefaults.schedule(sessionId),
            zone = ZoneId.systemDefault(),
        ),
    )

    fun setSessionTimes(open: LocalTime, close: LocalTime) {
        viewModelScope.launch { persistSessionTimes(settings, context, sessionId, open, close) }
    }

    fun setAlertLead(kind: TransitionKind, leadMinutes: Int?) {
        viewModelScope.launch { persistAlertLead(settings, context, sessionId, kind, leadMinutes) }
    }
}

// ---------------------------------------------------------------------------
// Today strip (mini live status; full drill-down is the tracker screen)
// ---------------------------------------------------------------------------

data class SessionStripUiState(
    val isLoading: Boolean = true,
    val statuses: List<SessionStatus> = emptyList(),
    val zone: ZoneId = ZoneId.systemDefault(),
)

@HiltViewModel
class SessionStripViewModel @Inject constructor(
    settings: SettingsRepository,
) : ViewModel() {

    val uiState: StateFlow<SessionStripUiState> = combine(
        sessionConfigFlow(settings),
        SessionConfig.tickerFlow(30_000L),
    ) { config, now ->
        SessionStripUiState(
            isLoading = false,
            statuses = SessionCalculator.statusesAt(config.schedules, now),
            zone = ZoneId.systemDefault(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SessionStripUiState(),
    )
}
