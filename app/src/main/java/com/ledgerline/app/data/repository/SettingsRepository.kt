package com.ledgerline.app.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ledgerline_settings",
)

/**
 * Persists small user settings in a Preferences DataStore.
 * Money-adjacent values (daily loss limit percent) are stored as plain
 * strings and parsed back into [BigDecimal] — never Float/Double.
 */
@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val dataStore = context.settingsDataStore

    /** Whether the biometric app lock gate is enabled. Default: disabled. */
    val appLockEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_APP_LOCK_ENABLED] ?: false
    }

    /**
     * Whether home-screen widget amounts are hidden (percentages only).
     * Null in storage means "follow the app lock": the effective value is
     * ON whenever the app lock is enabled, until the user toggles it
     * explicitly in Settings (an explicit choice always wins).
     */
    val widgetHideAmounts: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_WIDGET_HIDE_AMOUNTS]
            ?: (prefs[KEY_APP_LOCK_ENABLED] ?: false)
    }

    suspend fun setWidgetHideAmounts(hideAmounts: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_WIDGET_HIDE_AMOUNTS] = hideAmounts }
    }

    /** Whether P&L calendar amounts are hidden (eye toggle on that screen). Default: visible. */
    val calendarHideAmounts: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_CALENDAR_HIDE_AMOUNTS] ?: false
    }

    suspend fun setCalendarHideAmounts(hideAmounts: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_CALENDAR_HIDE_AMOUNTS] = hideAmounts }
    }

    // ---- Session tracker settings (encoded in SessionConfig) ----

    /** Raw "HH:mm-HH:mm" open-close for a session id (e.g. "SYDNEY"); null = defaults. */
    fun sessionTimesRaw(sessionId: String): Flow<String?> = dataStore.data.map { prefs ->
        prefs[sessionTimesKey(sessionId)]
    }

    suspend fun setSessionTimesRaw(sessionId: String, value: String) {
        dataStore.edit { prefs -> prefs[sessionTimesKey(sessionId)] = value }
    }

    /** Raw alert leads "open,close" minutes (e.g. "15,"); null = no alerts for the session. */
    fun sessionAlertsRaw(sessionId: String): Flow<String?> = dataStore.data.map { prefs ->
        prefs[sessionAlertsKey(sessionId)]
    }

    suspend fun setSessionAlertsRaw(sessionId: String, value: String) {
        dataStore.edit { prefs -> prefs[sessionAlertsKey(sessionId)] = value }
    }

    /** Master switch for session alerts (per-session leads still apply individually). */
    val sessionAlertsEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_SESSION_ALERTS_ENABLED] ?: false
    }

    suspend fun setSessionAlertsEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_SESSION_ALERTS_ENABLED] = enabled }
    }

    /** Quiet hours suppress alert notifications between start and end ("HH:mm", may wrap midnight). */
    val quietHoursEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_QUIET_HOURS_ENABLED] ?: false
    }

    suspend fun setQuietHoursEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_QUIET_HOURS_ENABLED] = enabled }
    }

    val quietHoursStart: Flow<String?> = dataStore.data.map { prefs -> prefs[KEY_QUIET_HOURS_START] }

    suspend fun setQuietHoursStart(value: String) {
        dataStore.edit { prefs -> prefs[KEY_QUIET_HOURS_START] = value }
    }

    val quietHoursEnd: Flow<String?> = dataStore.data.map { prefs -> prefs[KEY_QUIET_HOURS_END] }

    suspend fun setQuietHoursEnd(value: String) {
        dataStore.edit { prefs -> prefs[KEY_QUIET_HOURS_END] = value }
    }

    /**
     * Daily loss limit as a percent of the account starting balance
     * (e.g. "2" = 2%). Defaults to 2%; a stored "0" disables the meter.
     */
    val dailyLossLimitPercent: Flow<BigDecimal> = dataStore.data.map { prefs ->
        prefs[KEY_DAILY_LOSS_LIMIT_PERCENT]
            ?.let { runCatching { BigDecimal(it) }.getOrNull() }
            ?: DEFAULT_DAILY_LOSS_LIMIT_PERCENT
    }

    /** Use Material You dynamic color when available. Default: disabled. */
    val dynamicColorEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_DYNAMIC_COLOR_ENABLED] ?: false
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_APP_LOCK_ENABLED] = enabled }
    }

    suspend fun setDailyLossLimitPercent(percent: BigDecimal) {
        dataStore.edit { prefs ->
            prefs[KEY_DAILY_LOSS_LIMIT_PERCENT] = percent.toPlainString()
        }
    }

    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_DYNAMIC_COLOR_ENABLED] = enabled }
    }

    /** Rule Streak milestones already celebrated, so each shows only once. */
    val seenStreakMilestones: Flow<Set<Int>> = dataStore.data.map { prefs ->
        prefs[KEY_SEEN_STREAK_MILESTONES]
            ?.split(",")
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?.toSet()
            ?: emptySet()
    }

    suspend fun addSeenStreakMilestone(milestone: Int) {
        dataStore.edit { prefs ->
            val current = prefs[KEY_SEEN_STREAK_MILESTONES]
                ?.split(",")
                ?.mapNotNull { it.trim().toIntOrNull() }
                ?.toMutableSet()
                ?: mutableSetOf()
            current.add(milestone)
            prefs[KEY_SEEN_STREAK_MILESTONES] = current.joinToString(",")
        }
    }

    private companion object {
        val KEY_APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val KEY_WIDGET_HIDE_AMOUNTS = booleanPreferencesKey("widget_hide_amounts")
        val KEY_CALENDAR_HIDE_AMOUNTS = booleanPreferencesKey("calendar_hide_amounts")
        val KEY_SESSION_ALERTS_ENABLED = booleanPreferencesKey("session_alerts_enabled")
        val KEY_QUIET_HOURS_ENABLED = booleanPreferencesKey("quiet_hours_enabled")
        val KEY_QUIET_HOURS_START = stringPreferencesKey("quiet_hours_start")
        val KEY_QUIET_HOURS_END = stringPreferencesKey("quiet_hours_end")

        fun sessionTimesKey(sessionId: String) = stringPreferencesKey("session_times_$sessionId")
        fun sessionAlertsKey(sessionId: String) = stringPreferencesKey("session_alerts_$sessionId")
        val KEY_DAILY_LOSS_LIMIT_PERCENT = stringPreferencesKey("daily_loss_limit_percent")
        val KEY_DYNAMIC_COLOR_ENABLED = booleanPreferencesKey("dynamic_color_enabled")
        val KEY_SEEN_STREAK_MILESTONES = stringPreferencesKey("seen_streak_milestones")
        val DEFAULT_DAILY_LOSS_LIMIT_PERCENT = BigDecimal("2")
    }
}
