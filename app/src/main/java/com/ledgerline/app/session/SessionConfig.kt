package com.ledgerline.app.session

import com.ledgerline.app.domain.session.SessionDefaults
import com.ledgerline.app.domain.session.SessionId
import com.ledgerline.app.domain.session.SessionSchedule
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** Per-session alert leads in minutes; null = that alert is off. */
data class SessionAlertConfig(
    val openLeadMinutes: Int? = null,
    val closeLeadMinutes: Int? = null,
) {
    val isActive: Boolean get() = openLeadMinutes != null || closeLeadMinutes != null

    companion object {
        val Off = SessionAlertConfig()
    }
}

/** Quiet hours window ("HH:mm" both ends); may wrap past midnight. */
data class QuietHoursConfig(
    val enabled: Boolean = false,
    val start: LocalTime = LocalTime.of(22, 0),
    val end: LocalTime = LocalTime.of(7, 0),
)

/**
 * Encoding/decoding for the DataStore-backed session settings, shared by
 * the ViewModels (UI), the Today strip and the alarm scheduler so the wire
 * format lives in exactly one place. Malformed stored values fall back to
 * the spec defaults instead of crashing.
 */
object SessionConfig {

    /** Builds schedules from raw stored times, applying only valid edits. */
    fun buildSchedules(timesRawById: Map<SessionId, String?>): List<SessionSchedule> =
        SessionDefaults.schedules.map { defaults ->
            val parsed = parseTimes(timesRawById[defaults.id])
            if (parsed != null) {
                defaults.copy(openTime = parsed.first, closeTime = parsed.second)
            } else {
                defaults
            }
        }

    fun encodeTimes(open: LocalTime, close: LocalTime): String =
        "${formatTime(open)}-${formatTime(close)}"

    /** Parses "HH:mm-HH:mm"; null unless both ends parse and open < close. */
    fun parseTimes(raw: String?): Pair<LocalTime, LocalTime>? {
        if (raw.isNullOrBlank()) return null
        val parts = raw.split("-")
        if (parts.size != 2) return null
        val open = parseTime(parts[0]) ?: return null
        val close = parseTime(parts[1]) ?: return null
        return if (open < close) open to close else null
    }

    fun encodeAlerts(config: SessionAlertConfig): String =
        "${config.openLeadMinutes ?: ""},${config.closeLeadMinutes ?: ""}"

    fun decodeAlerts(raw: String?): SessionAlertConfig {
        if (raw.isNullOrBlank()) return SessionAlertConfig.Off
        val parts = raw.split(",")
        fun lead(index: Int): Int? =
            parts.getOrNull(index)?.trim()?.toIntOrNull()?.takeIf { it in 1..1440 }
        return SessionAlertConfig(
            openLeadMinutes = lead(0),
            closeLeadMinutes = lead(1),
        )
    }

    fun formatTime(time: LocalTime): String = "%02d:%02d".format(time.hour, time.minute)

    fun parseTime(raw: String?): LocalTime? =
        runCatching { raw?.trim()?.let { LocalTime.parse(it) } }.getOrNull()

    /**
     * True when [instant] (device zone [zone]) falls inside quiet hours.
     * A window with start == end is empty (never quiet); start > end wraps
     * past midnight (e.g. 22:00–07:00).
     */
    fun isInQuietHours(instant: Instant, zone: ZoneId, quiet: QuietHoursConfig): Boolean {
        if (!quiet.enabled || quiet.start == quiet.end) return false
        val t = instant.atZone(zone).toLocalTime()
        return if (quiet.start < quiet.end) {
            t >= quiet.start && t < quiet.end
        } else {
            t >= quiet.start || t < quiet.end
        }
    }

    /** Emits the current instant immediately, then every [periodMillis]. UI tick source. */
    fun tickerFlow(periodMillis: Long = 30_000L): Flow<Instant> = flow {
        while (true) {
            emit(Instant.now())
            delay(periodMillis)
        }
    }
}
