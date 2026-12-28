package com.ledgerline.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.updateAll
import com.ledgerline.app.session.SessionAlerts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/**
 * Refresh triggers that cannot come from Room flows: midnight rollover
 * (scheduled alarm), time-zone changes, manual time changes, and reboot
 * (alarms do not survive a reboot). Each refresh re-renders every widget
 * and reschedules the next midnight alarm — no periodic polling.
 */
class WidgetRefreshReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                LedgerlineWidget().updateAll(context.applicationContext)
                WidgetScheduler.scheduleMidnightRefresh(context.applicationContext)
            } catch (_: Exception) {
                // A missed widget refresh is never worth crashing over;
                // the next trade/account change or midnight alarm retries.
            }
            try {
                // Reboot / time-zone / clock changes invalidate session
                // alert times, so re-arm them on the same triggers.
                SessionAlerts.schedule(context.applicationContext)
            } catch (_: Exception) {
                // A missed alert re-arm is never worth crashing over; the
                // next app start or settings change re-arms again.
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.ledgerline.app.widget.REFRESH_MIDNIGHT"
        const val REQUEST_CODE = 42
    }
}

object WidgetScheduler {

    /** (Re)schedules an inexact wakeup at the next local midnight. */
    fun scheduleMidnightRefresh(context: Context) {
        val zone = ZoneId.systemDefault()
        val triggerMillis = LocalDate.now(zone)
            .plusDays(1)
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()
        val intent = Intent(context, WidgetRefreshReceiver::class.java).apply {
            action = WidgetRefreshReceiver.ACTION_REFRESH
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            WidgetRefreshReceiver.REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
    }
}
