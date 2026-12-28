package com.ledgerline.app.domain.session

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

enum class SessionId { SYDNEY, TOKYO, LONDON, NEW_YORK }

/**
 * One market session in its own city's civil time. [openTime]/[closeTime] are
 * wall-clock times in [zone]; user edits change the times, never the zone,
 * so daylight saving stays automatic via java.time zone rules.
 */
data class SessionSchedule(
    val id: SessionId,
    val displayName: String,
    val zone: ZoneId,
    val openTime: LocalTime,
    val closeTime: LocalTime,
)

/** Editable defaults from the feature spec (city-local times). */
object SessionDefaults {

    val schedules: List<SessionSchedule> = listOf(
        SessionSchedule(
            id = SessionId.SYDNEY,
            displayName = "Sydney",
            zone = ZoneId.of("Australia/Sydney"),
            openTime = LocalTime.of(7, 0),
            closeTime = LocalTime.of(16, 0),
        ),
        SessionSchedule(
            id = SessionId.TOKYO,
            displayName = "Tokyo",
            zone = ZoneId.of("Asia/Tokyo"),
            openTime = LocalTime.of(9, 0),
            closeTime = LocalTime.of(18, 0),
        ),
        SessionSchedule(
            id = SessionId.LONDON,
            displayName = "London",
            zone = ZoneId.of("Europe/London"),
            openTime = LocalTime.of(8, 0),
            closeTime = LocalTime.of(17, 0),
        ),
        SessionSchedule(
            id = SessionId.NEW_YORK,
            displayName = "New York",
            zone = ZoneId.of("America/New_York"),
            openTime = LocalTime.of(8, 0),
            closeTime = LocalTime.of(17, 0),
        ),
    )

    fun schedule(id: SessionId): SessionSchedule = schedules.first { it.id == id }
}

/** One concrete occurrence of a session (already clipped to the forex week). */
data class SessionInstance(
    val sessionId: SessionId,
    val open: Instant,
    val close: Instant,
)

enum class TransitionKind { OPEN, CLOSE }

data class SessionTransition(
    val sessionId: SessionId,
    val kind: TransitionKind,
    val at: Instant,
)

data class SessionStatus(
    val schedule: SessionSchedule,
    val isOpen: Boolean,
    val currentInstance: SessionInstance?,
    /** First instance opening strictly after the evaluated instant, if any. */
    val nextInstance: SessionInstance?,
    /** Close of the current instance when open, else of the next instance. */
    val nextClose: Instant?,
    /**
     * 0..1 progress: through the current session when open; through the
     * closed gap since the previous close when waiting for the next open.
     */
    val progress: Float,
)

/** A session's slice of a device-local day, as 0..1 day fractions (for the dial/timeline). */
data class DialSegment(
    val sessionId: SessionId,
    val startFraction: Float,
    val endFraction: Float,
) {
    /** Length of this slice as a fraction of the day (0..1). */
    fun sweepFraction(): Float = (endFraction - startFraction).coerceIn(0f, 1f)

    /** True when [fraction] falls inside this slice (end-exclusive). */
    fun contains(fraction: Float): Boolean =
        fraction >= startFraction && fraction < endFraction

    /** Overlap of the two slices as a fraction range, or null when they don't intersect. */
    fun overlapRange(other: DialSegment): Pair<Float, Float>? {
        val start = maxOf(startFraction, other.startFraction)
        val end = minOf(endFraction, other.endFraction)
        return if (end > start) start to end else null
    }
}

/** True when [segment] overlaps any slice of a *different* session in [all]. */
fun isOverlapSegment(segment: DialSegment, all: List<DialSegment>): Boolean =
    all.any { other ->
        other.sessionId != segment.sessionId && segment.overlapRange(other) != null
    }

/** All sub-ranges of [segment] that overlap a different session's slice. */
fun overlapRangesOf(segment: DialSegment, all: List<DialSegment>): List<Pair<Float, Float>> =
    all.filter { it.sessionId != segment.sessionId }
        .mapNotNull { segment.overlapRange(it) }
        .sortedBy { it.first }

/**
 * Pure session arithmetic. All inputs/outputs are [Instant]s; city-local
 * wall times are resolved per session zone so DST transitions are handled
 * by java.time (a session that opens at 08:00 London stays 08:00 local
 * across the March/October clock changes — only its UTC instant moves).
 *
 * The forex week runs Sunday 17:00 to Friday 17:00 New York time. Session
 * instances are generated for city-local Monday–Friday dates and then
 * clipped into that window (e.g. Sydney's Monday 07:00 AEDT starts two
 * hours before the Sunday 17:00 New York open in AEDT/EST season, so its
 * effective open is the forex open). Weekends have no sessions; holidays
 * are not tracked. Crypto trades are always in-market and have no session.
 */
object SessionCalculator {

    private val NEW_YORK_ZONE: ZoneId = ZoneId.of("America/New_York")
    private val WEEKDAY_OPEN = setOf(
        DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY, DayOfWeek.FRIDAY,
    )

    /** Sunday 17:00 New York of the forex week containing [instant] (or the most recent one). */
    fun forexWeekOpenZoned(instant: Instant): ZonedDateTime {
        val newYork = instant.atZone(NEW_YORK_ZONE)
        // Days since Sunday: Sunday=0, Monday=1, …, Saturday=6.
        val sunday = newYork.toLocalDate().minusDays((newYork.dayOfWeek.value % 7).toLong())
        var candidate = ZonedDateTime.of(sunday, LocalTime.of(17, 0), NEW_YORK_ZONE)
        if (candidate.toInstant() > instant) {
            candidate = ZonedDateTime.of(sunday.minusDays(7), LocalTime.of(17, 0), NEW_YORK_ZONE)
        }
        return candidate
    }

    /** [Sunday 17:00 NY, Friday 17:00 NY) window containing (or last containing) [instant]. */
    fun forexWeekWindowFor(instant: Instant): Pair<Instant, Instant> {
        val open = forexWeekOpenZoned(instant)
        // Zoned plusDays keeps the 17:00 wall time across any DST change mid-week.
        return open.toInstant() to open.plusDays(5).toInstant()
    }

    /**
     * The instance for one city-local [date], clipped into the forex week,
     * or null for weekend dates and empty/invalid ranges (close <= open,
     * fully outside the forex week).
     */
    fun instanceForDate(schedule: SessionSchedule, date: LocalDate): SessionInstance? {
        if (date.dayOfWeek !in WEEKDAY_OPEN) return null
        val openZoned = ZonedDateTime.of(date, schedule.openTime, schedule.zone)
        val closeZoned = ZonedDateTime.of(date, schedule.closeTime, schedule.zone)
        var open = openZoned.toInstant()
        var close = closeZoned.toInstant()
        if (close <= open) return null

        val (weekOpen, weekClose) = forexWeekWindowFor(open)
        if (open < weekOpen) open = weekOpen
        if (close > weekClose) close = weekClose
        if (close <= open) return null
        return SessionInstance(schedule.id, open, close)
    }

    /** Instances for city-local dates around [center] (inclusive offsets). */
    fun instancesAround(
        schedule: SessionSchedule,
        center: Instant,
        daysBefore: Long = 4,
        daysAfter: Long = 9,
    ): List<SessionInstance> {
        val centerDate = center.atZone(schedule.zone).toLocalDate()
        return (-daysBefore..daysAfter).mapNotNull { offset ->
            instanceForDate(schedule, centerDate.plusDays(offset))
        }.sortedBy { it.open }
    }

    fun statusAt(schedule: SessionSchedule, now: Instant): SessionStatus {
        val instances = instancesAround(schedule, now, daysBefore = 5, daysAfter = 9)
        val current = instances.firstOrNull { now >= it.open && now < it.close }
        val next = instances.firstOrNull { it.open > now }
        val previousClose = instances.lastOrNull { it.close <= now }?.close

        val progress = when {
            current != null -> fractionBetween(current.open, current.close, now)
            previousClose != null && next != null ->
                fractionBetween(previousClose, next.open, now)
            else -> 0f
        }

        return SessionStatus(
            schedule = schedule,
            isOpen = current != null,
            currentInstance = current,
            nextInstance = next,
            nextClose = current?.close ?: next?.close,
            progress = progress,
        )
    }

    fun statusesAt(schedules: List<SessionSchedule>, now: Instant): List<SessionStatus> =
        schedules.map { statusAt(it, now) }

    /** Sessions open at [instant] — also the tag set for a trade entered then. */
    fun sessionsOpenAt(schedules: List<SessionSchedule>, instant: Instant): List<SessionId> =
        schedules.mapNotNull { schedule ->
            instancesAround(schedule, instant, daysBefore = 2, daysAfter = 1)
                .firstOrNull { instant >= it.open && instant < it.close }
                ?.sessionId
        }

    /** Earliest future boundary (any session opening or closing) after [now]. */
    fun nextTransition(schedules: List<SessionSchedule>, now: Instant): SessionTransition? {
        val candidates = schedules.flatMap { schedule ->
            instancesAround(schedule, now, daysBefore = 2, daysAfter = 9).flatMap { instance ->
                listOf(
                    SessionTransition(schedule.id, TransitionKind.OPEN, instance.open),
                    SessionTransition(schedule.id, TransitionKind.CLOSE, instance.close),
                )
            }
        }.filter { it.at > now }
        return candidates.minWithOrNull(
            compareBy<SessionTransition> { it.at }.thenBy { it.kind.ordinal },
        )
    }

    /**
     * Session slices of one device-local day as 0..1 fractions, clipped to
     * that day — feeds both the 24h dial and the timeline strip. Instances
     * crossing device midnight appear in both neighbouring days.
     */
    fun dialSegments(
        schedules: List<SessionSchedule>,
        deviceDay: LocalDate,
        deviceZone: ZoneId,
    ): List<DialSegment> {
        val dayStart = deviceDay.atStartOfDay(deviceZone)
        val dayEnd = dayStart.plusDays(1)
        val startMillis = dayStart.toInstant().toEpochMilli()
        val totalMillis = (ChronoUnit.MILLIS.between(dayStart.toInstant(), dayEnd.toInstant()))
            .coerceAtLeast(1L)

        fun fraction(instant: Instant): Float =
            ((instant.toEpochMilli() - startMillis).toDouble() / totalMillis.toDouble())
                .toFloat().coerceIn(0f, 1f)

        return schedules.flatMap { schedule ->
            instancesAround(schedule, dayStart.toInstant(), daysBefore = 2, daysAfter = 3)
                .filter { it.open < dayEnd.toInstant() && it.close > dayStart.toInstant() }
                .map { instance ->
                    DialSegment(
                        sessionId = schedule.id,
                        startFraction = fraction(instance.open),
                        endFraction = fraction(instance.close),
                    )
                }
        }.sortedBy { it.startFraction }
    }

    private fun fractionBetween(start: Instant, end: Instant, at: Instant): Float {
        val total = ChronoUnit.MILLIS.between(start, end)
        if (total <= 0L) return 0f
        val elapsed = ChronoUnit.MILLIS.between(start, at)
        return (elapsed.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
    }
}
