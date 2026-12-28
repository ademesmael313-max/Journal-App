package com.ledgerline.app.session

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.ledgerline.app.MainActivity
import com.ledgerline.app.data.repository.SettingsRepository
import com.ledgerline.app.domain.session.SessionCalculator
import com.ledgerline.app.domain.session.SessionId
import com.ledgerline.app.domain.session.SessionSchedule
import com.ledgerline.app.domain.session.TransitionKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * Optional "session opens/closes soon" alerts.
 *
 * Scheduling model: for every (session, kind) pair with a lead time we keep
 * exactly one alarm armed — the trigger for the next occurrence — and each
 * delivery re-arms the following one. [schedule] is idempotent and is called
 * on app start, after every settings change, on reboot/time-zone change
 * (via the existing widget refresh receiver) and after each firing, so
 * alarms self-heal.
 *
 * Exact alarms are used only when the system allows them
 * (`canScheduleExactAlarms`); otherwise we fall back to
 * `setAndAllowWhileIdle`, which may deliver a few minutes late. The UI
 * explains that trade-off and links to the system exact-alarm settings.
 * Notifications are never posted when notifications are disabled or the
 * moment falls inside the user's quiet hours.
 */
object SessionAlerts {

    private const val CHANNEL_ID = "session_alerts"
    private const val ACTION_ALERT = "com.ledgerline.app.session.ALERT"
    internal const val EXTRA_SESSION = "sessionId"
    internal const val EXTRA_KIND = "kind"
    internal const val EXTRA_LEAD_MINUTES = "leadMinutes"
    private const val REQUEST_CODE_BASE = 1000

    fun notificationPermissionGranted(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return false
        return alarmManager.canScheduleExactAlarms()
    }

    fun scheduleAsync(context: Context) {
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { schedule(context.applicationContext) }
        }
    }

    suspend fun schedule(context: Context) {
        val appContext = context.applicationContext
        val settings = SettingsRepository(appContext)
        val enabled = settings.sessionAlertsEnabled.firstOrNull() ?: false
        val notificationsOn = NotificationManagerCompat.from(appContext).areNotificationsEnabled()
        if (!enabled || !notificationsOn) {
            cancelAll(appContext)
            return
        }

        val timesById = SessionId.values().associateWith { id ->
            settings.sessionTimesRaw(id.name).firstOrNull()
        }
        val schedules = SessionConfig.buildSchedules(timesById)
        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
        val now = Instant.now()

        schedules.forEach { schedule ->
            val config = SessionConfig.decodeAlerts(
                settings.sessionAlertsRaw(schedule.id.name).firstOrNull(),
            )
            scheduleOne(appContext, alarmManager, schedule, TransitionKind.OPEN, config.openLeadMinutes, now)
            scheduleOne(appContext, alarmManager, schedule, TransitionKind.CLOSE, config.closeLeadMinutes, now)
        }
    }

    fun cancelAll(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
        SessionId.values().forEach { id ->
            TransitionKind.values().forEach { kind ->
                val pendingIntent = pendingIntent(appContext, id, kind, leadMinutes = null)
                alarmManager.cancel(pendingIntent)
                pendingIntent.cancel()
            }
        }
        NotificationManagerCompat.from(appContext).cancelAll()
    }

    private fun scheduleOne(
        context: Context,
        alarmManager: AlarmManager,
        schedule: SessionSchedule,
        kind: TransitionKind,
        leadMinutes: Int?,
        now: Instant,
    ) {
        val pendingIntent = pendingIntent(context, schedule.id, kind, leadMinutes)
        if (leadMinutes == null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
            return
        }
        val trigger = nextTrigger(schedule, kind, leadMinutes, now)
        if (trigger == null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
            return
        }
        val triggerMillis = trigger.toEpochMilli()
        try {
            if (canScheduleExactAlarms(context)) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent,
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent,
                )
            }
        } catch (_: SecurityException) {
            // Exact-alarm access revoked between check and set; inexact is fine.
            runCatching {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent,
                )
            }
        }
    }

    /**
     * Next trigger instant (event minus lead) strictly after [now], or null
     * when no occurrence exists in the search window.
     */
    internal fun nextTrigger(
        schedule: SessionSchedule,
        kind: TransitionKind,
        leadMinutes: Int,
        now: Instant,
    ): Instant? {
        val lead = Duration.ofMinutes(leadMinutes.toLong())
        val instances = SessionCalculator.instancesAround(
            schedule = schedule,
            center = now.plus(lead),
            daysBefore = 1,
            daysAfter = 10,
        )
        val events = instances.map { if (kind == TransitionKind.OPEN) it.open else it.close }
        val event = events.firstOrNull { it.minus(lead) > now } ?: return null
        return event.minus(lead)
    }

    internal fun requestCode(sessionId: SessionId, kind: TransitionKind): Int =
        REQUEST_CODE_BASE + sessionId.ordinal * 2 + kind.ordinal

    private fun pendingIntent(
        context: Context,
        sessionId: SessionId,
        kind: TransitionKind,
        leadMinutes: Int?,
    ): PendingIntent {
        val intent = Intent(context, SessionAlertReceiver::class.java).apply {
            action = ACTION_ALERT
            putExtra(EXTRA_SESSION, sessionId.name)
            putExtra(EXTRA_KIND, kind.name)
            putExtra(EXTRA_LEAD_MINUTES, leadMinutes ?: 0)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode(sessionId, kind),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun showNotification(context: Context, sessionId: SessionId, kind: TransitionKind, leadMinutes: Int) {
        val appContext = context.applicationContext
        ensureChannel(appContext)

        val schedule = com.ledgerline.app.domain.session.SessionDefaults.schedule(sessionId)
        val minutesText = if (leadMinutes == 1) "1 minute" else "$leadMinutes minutes"
        val title = if (kind == TransitionKind.OPEN) {
            "${schedule.displayName} opens in $minutesText"
        } else {
            "${schedule.displayName} closes in $minutesText"
        }
        val body = if (kind == TransitionKind.OPEN) {
            "The ${schedule.displayName} session is about to start."
        } else {
            "The ${schedule.displayName} session is about to end."
        }

        val openAppIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            appContext,
            requestCode(sessionId, kind),
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val smallIcon = appContext.applicationInfo.icon.takeIf { it != 0 }
            ?: android.R.drawable.ic_dialog_info
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(smallIcon)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(appContext)
                .notify(requestCode(sessionId, kind), notification)
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Session alerts",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Alerts shortly before a market session opens or closes"
        }
        manager.createNotificationChannel(channel)
    }

    internal suspend fun readQuietHours(settings: SettingsRepository): QuietHoursConfig =
        QuietHoursConfig(
            enabled = settings.quietHoursEnabled.firstOrNull() ?: false,
            start = SessionConfig.parseTime(settings.quietHoursStart.firstOrNull())
                ?: QuietHoursConfig().start,
            end = SessionConfig.parseTime(settings.quietHoursEnd.firstOrNull())
                ?: QuietHoursConfig().end,
        )
}

/** Delivery point for session alarms: notify (unless quiet hours), then re-arm. */
class SessionAlertReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val appContext = context.applicationContext
                val settings = SettingsRepository(appContext)
                val quiet = SessionAlerts.readQuietHours(settings)
                val inQuietHours = SessionConfig.isInQuietHours(
                    instant = Instant.now(),
                    zone = ZoneId.systemDefault(),
                    quiet = quiet,
                )
                if (!inQuietHours) {
                    val sessionId = intent?.getStringExtra(SessionAlerts.EXTRA_SESSION)
                        ?.let { runCatching { SessionId.valueOf(it) }.getOrNull() }
                    val kind = intent?.getStringExtra(SessionAlerts.EXTRA_KIND)
                        ?.let { runCatching { TransitionKind.valueOf(it) }.getOrNull() }
                    val lead = intent?.getIntExtra(SessionAlerts.EXTRA_LEAD_MINUTES, 0) ?: 0
                    if (sessionId != null && kind != null) {
                        SessionAlerts.showNotification(appContext, sessionId, kind, lead)
                    }
                }
                // Roll this (session, kind) to its next occurrence.
                SessionAlerts.schedule(appContext)
            } catch (_: Exception) {
                // A missed alert must never crash the app; the next schedule pass retries.
            } finally {
                pendingResult.finish()
            }
        }
    }
}
