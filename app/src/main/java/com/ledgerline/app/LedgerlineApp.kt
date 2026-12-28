package com.ledgerline.app

import android.app.Application
import com.ledgerline.app.data.repository.JournalRepository
import com.ledgerline.app.data.repository.SettingsRepository
import androidx.glance.appwidget.updateAll
import com.ledgerline.app.session.SessionAlerts
import com.ledgerline.app.widget.LedgerlineWidget
import com.ledgerline.app.widget.WidgetScheduler
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class LedgerlineApp : Application() {

    @Inject
    lateinit var journalRepository: JournalRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // Ensure the midnight rollover alarm exists (also after restores,
        // which restart the process, and after app updates).
        WidgetScheduler.scheduleMidnightRefresh(applicationContext)
        // (Re)arm session alerts from the stored settings (no-op when off).
        appScope.launch {
            runCatching { SessionAlerts.schedule(applicationContext) }
        }
        observeStateForWidgets()
    }

    /**
     * Push updates when trades, accounts, the daily loss limit, or the
     * widget hide-amounts setting change. Event-driven only — the widget
     * never polls; midnight/time-zone changes come from [WidgetScheduler]
     * alarms and broadcasts instead.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeStateForWidgets() {
        appScope.launch {
            combine(
                journalRepository.observeAllTrades(),
                journalRepository.observeAccounts(),
                settingsRepository.dailyLossLimitPercent,
                settingsRepository.widgetHideAmounts,
            ) { _, _, _, _ -> Unit }
                .debounce(400)
                .catch { /* widget refresh must never crash the app */ }
                .collect {
                    runCatching {
                        LedgerlineWidget().updateAll(applicationContext)
                    }
                }
        }
    }
}
