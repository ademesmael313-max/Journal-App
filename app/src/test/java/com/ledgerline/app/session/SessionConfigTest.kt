package com.ledgerline.app.session

import com.ledgerline.app.domain.session.SessionDefaults
import com.ledgerline.app.domain.session.SessionId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

class SessionConfigTest {

    private val utc: ZoneId = ZoneId.of("UTC")

    // ---------- times encoding ----------

    @Test
    fun `times round trip`() {
        val encoded = SessionConfig.encodeTimes(LocalTime.of(7, 5), LocalTime.of(16, 30))
        assertEquals("07:05-16:30", encoded)
        assertEquals(
            LocalTime.of(7, 5) to LocalTime.of(16, 30),
            SessionConfig.parseTimes(encoded),
        )
    }

    @Test
    fun `malformed or inverted times parse to null`() {
        assertNull(SessionConfig.parseTimes(null))
        assertNull(SessionConfig.parseTimes(""))
        assertNull(SessionConfig.parseTimes("07:00"))
        assertNull(SessionConfig.parseTimes("16:00-07:00"))
        assertNull(SessionConfig.parseTimes("07:00-07:00"))
        assertNull(SessionConfig.parseTimes("garbage-times"))
        assertNull(SessionConfig.parseTimes("07:00-25:00"))
    }

    @Test
    fun `buildSchedules applies only valid edits`() {
        val schedules = SessionConfig.buildSchedules(
            mapOf(
                SessionId.LONDON to "07:30-16:30",
                SessionId.TOKYO to "bogus",
                SessionId.SYDNEY to null,
            ),
        )
        val london = schedules.first { it.id == SessionId.LONDON }
        assertEquals(LocalTime.of(7, 30), london.openTime)
        assertEquals(LocalTime.of(16, 30), london.closeTime)
        // Tokyo falls back to defaults; New York untouched.
        assertEquals(
            SessionDefaults.schedule(SessionId.TOKYO),
            schedules.first { it.id == SessionId.TOKYO },
        )
        assertEquals(
            SessionDefaults.schedule(SessionId.NEW_YORK),
            schedules.first { it.id == SessionId.NEW_YORK },
        )
    }

    // ---------- alerts encoding ----------

    @Test
    fun `alerts round trip`() {
        val config = SessionAlertConfig(openLeadMinutes = 15, closeLeadMinutes = 30)
        assertEquals("15,30", SessionConfig.encodeAlerts(config))
        assertEquals(config, SessionConfig.decodeAlerts("15,30"))
        assertEquals(SessionAlertConfig.Off, SessionConfig.decodeAlerts(SessionConfig.encodeAlerts(SessionAlertConfig.Off)))
    }

    @Test
    fun `partial and malformed alert leads decode defensively`() {
        assertEquals(SessionAlertConfig(15, null), SessionConfig.decodeAlerts("15,"))
        assertEquals(SessionAlertConfig(null, 30), SessionConfig.decodeAlerts(",30"))
        assertEquals(SessionAlertConfig.Off, SessionConfig.decodeAlerts(null))
        assertEquals(SessionAlertConfig.Off, SessionConfig.decodeAlerts(""))
        assertEquals(SessionAlertConfig.Off, SessionConfig.decodeAlerts("0,0"))
        assertEquals(SessionAlertConfig(null, 5), SessionConfig.decodeAlerts("abc,5"))
        assertEquals(SessionAlertConfig.Off, SessionConfig.decodeAlerts("99999,-3"))
    }

    // ---------- quiet hours ----------

    private fun quiet(start: String, end: String, enabled: Boolean = true) = QuietHoursConfig(
        enabled = enabled,
        start = LocalTime.parse(start),
        end = LocalTime.parse(end),
    )

    @Test
    fun `wrapping quiet hours cover late night and early morning`() {
        val q = quiet("22:00", "07:00")
        assertTrue(SessionConfig.isInQuietHours(Instant.parse("2026-01-05T23:00:00Z"), utc, q))
        assertTrue(SessionConfig.isInQuietHours(Instant.parse("2026-01-05T06:59:00Z"), utc, q))
        assertFalse(SessionConfig.isInQuietHours(Instant.parse("2026-01-05T07:00:00Z"), utc, q))
        assertFalse(SessionConfig.isInQuietHours(Instant.parse("2026-01-05T21:59:00Z"), utc, q))
        assertFalse(SessionConfig.isInQuietHours(Instant.parse("2026-01-05T12:00:00Z"), utc, q))
    }

    @Test
    fun `non wrapping quiet hours`() {
        val q = quiet("01:00", "05:00")
        assertTrue(SessionConfig.isInQuietHours(Instant.parse("2026-01-05T01:00:00Z"), utc, q))
        assertTrue(SessionConfig.isInQuietHours(Instant.parse("2026-01-05T04:59:00Z"), utc, q))
        assertFalse(SessionConfig.isInQuietHours(Instant.parse("2026-01-05T05:00:00Z"), utc, q))
        assertFalse(SessionConfig.isInQuietHours(Instant.parse("2026-01-05T23:00:00Z"), utc, q))
    }

    @Test
    fun `quiet hours disabled or empty never suppress`() {
        val disabled = quiet("22:00", "07:00", enabled = false)
        assertFalse(SessionConfig.isInQuietHours(Instant.parse("2026-01-05T23:00:00Z"), utc, disabled))
        val empty = quiet("07:00", "07:00")
        assertFalse(SessionConfig.isInQuietHours(Instant.parse("2026-01-05T07:00:00Z"), utc, empty))
    }

    @Test
    fun `quiet hours use the device zone`() {
        // 22:00 in Tokyo (UTC+9) is 13:00Z; 06:00 next day JST is 21:00Z.
        val tokyo = ZoneId.of("Asia/Tokyo")
        val q = quiet("22:00", "07:00")
        assertTrue(SessionConfig.isInQuietHours(Instant.parse("2026-01-05T13:30:00Z"), tokyo, q)) // 22:30 JST
        assertFalse(SessionConfig.isInQuietHours(Instant.parse("2026-01-05T13:30:00Z"), utc, q)) // 13:30 UTC
    }
}
