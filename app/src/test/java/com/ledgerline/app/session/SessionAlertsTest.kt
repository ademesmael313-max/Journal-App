package com.ledgerline.app.session

import com.ledgerline.app.domain.session.SessionDefaults
import com.ledgerline.app.domain.session.SessionId
import com.ledgerline.app.domain.session.TransitionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class SessionAlertsTest {

    private fun t(iso: String): Instant = Instant.parse(iso)

    private fun trigger(id: SessionId, kind: TransitionKind, lead: Int, nowIso: String): Instant? =
        SessionAlerts.nextTrigger(SessionDefaults.schedule(id), kind, lead, t(nowIso))!!

    @Test
    fun `open alert fires lead minutes before the open`() {
        // London winter open 08:00Z; 15m lead -> 07:45Z same day.
        assertEquals(
            t("2026-01-05T07:45:00Z"),
            trigger(SessionId.LONDON, TransitionKind.OPEN, 15, "2026-01-05T07:00:00Z"),
        )
    }

    @Test
    fun `trigger already passed rolls to the next day`() {
        // At 07:50Z today's 07:45Z trigger has passed -> Tuesday 07:45Z.
        assertEquals(
            t("2026-01-06T07:45:00Z"),
            trigger(SessionId.LONDON, TransitionKind.OPEN, 15, "2026-01-05T07:50:00Z"),
        )
    }

    @Test
    fun `trigger exactly now rolls to the next occurrence`() {
        assertEquals(
            t("2026-01-06T07:45:00Z"),
            trigger(SessionId.LONDON, TransitionKind.OPEN, 15, "2026-01-05T07:45:00Z"),
        )
    }

    @Test
    fun `close alert fires before the close`() {
        // London close 17:00Z; 30m lead -> 16:30Z.
        assertEquals(
            t("2026-01-05T16:30:00Z"),
            trigger(SessionId.LONDON, TransitionKind.CLOSE, 30, "2026-01-05T16:00:00Z"),
        )
    }

    @Test
    fun `weekend rolls to monday`() {
        // Saturday: next London open is Monday 12 Jan 08:00Z -> 07:45Z trigger.
        assertEquals(
            t("2026-01-12T07:45:00Z"),
            trigger(SessionId.LONDON, TransitionKind.OPEN, 15, "2026-01-10T10:00:00Z"),
        )
    }

    @Test
    fun `sydney monday trigger respects the forex-week clip`() {
        // Sydney's Monday session effectively opens Sun 17:00 NY = 22:00Z,
        // so a 15m lead on Saturday triggers Sun 21:45Z, not 19:45Z.
        assertEquals(
            t("2026-01-11T21:45:00Z"),
            trigger(SessionId.SYDNEY, TransitionKind.OPEN, 15, "2026-01-10T10:00:00Z"),
        )
    }

    @Test
    fun `request codes are unique per session and kind`() {
        val codes = SessionId.values().flatMap { id ->
            TransitionKind.values().map { kind -> SessionAlerts.requestCode(id, kind) }
        }
        assertEquals(codes.size, codes.toSet().size)
    }

    @Test
    fun `dst week trigger follows the shifted open`() {
        // Monday 9 Mar 2026 New York is EDT: open 12:00Z, 60m lead -> 11:00Z.
        // Evaluated the Friday before (EST week): next Monday trigger must be 11:00Z.
        assertEquals(
            t("2026-03-09T11:00:00Z"),
            trigger(SessionId.NEW_YORK, TransitionKind.OPEN, 60, "2026-03-06T20:00:00Z"),
        )
    }

    @Test
    fun `null when nothing found in window`() {
        // Defensive: an absurd lead pushing the search off the calendar
        // still returns the next real trigger rather than crashing; null is
        // only expected when no instance exists. Use a schedule with an
        // invalid range (close <= open) which yields no instances at all.
        val broken = SessionDefaults.schedule(SessionId.LONDON).copy(
            openTime = java.time.LocalTime.of(17, 0),
            closeTime = java.time.LocalTime.of(8, 0),
        )
        assertNull(SessionAlerts.nextTrigger(broken, TransitionKind.OPEN, 15, t("2026-01-05T07:00:00Z")))
    }
}
