package com.ledgerline.app.domain.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

class SessionCalculatorTest {

    private val schedules = SessionDefaults.schedules
    private val utc: ZoneId = ZoneId.of("UTC")

    private fun t(iso: String): Instant = Instant.parse(iso)

    private fun status(id: SessionId, iso: String): SessionStatus =
        SessionCalculator.statusAt(SessionDefaults.schedule(id), t(iso))

    // ---------- basic hours (winter, no DST anywhere) ----------

    @Test
    fun `london winter opens 0800 local`() {
        assertFalse(status(SessionId.LONDON, "2026-01-05T07:30:00Z").isOpen)
        assertTrue(status(SessionId.LONDON, "2026-01-05T08:30:00Z").isOpen)
        assertEquals(t("2026-01-05T17:00:00Z"), status(SessionId.LONDON, "2026-01-05T08:30:00Z").nextClose)
    }

    @Test
    fun `tokyo hours are jst`() {
        assertFalse(status(SessionId.TOKYO, "2026-01-04T23:30:00Z").isOpen) // 08:30 JST Mon
        assertTrue(status(SessionId.TOKYO, "2026-01-05T00:30:00Z").isOpen) // 09:30 JST Mon
        assertFalse(status(SessionId.TOKYO, "2026-01-05T09:30:00Z").isOpen) // 18:30 JST Mon
    }

    // ---------- daylight saving ----------

    @Test
    fun `new york spring forward shifts utc open by one hour`() {
        // Mon 2 Mar 2026 (EST, UTC-5): 08:00 local = 13:00Z.
        assertFalse(status(SessionId.NEW_YORK, "2026-03-02T12:30:00Z").isOpen)
        assertTrue(status(SessionId.NEW_YORK, "2026-03-02T13:30:00Z").isOpen)
        // Mon 9 Mar 2026 (EDT, UTC-4, DST began Sun 8 Mar): 08:00 local = 12:00Z.
        assertFalse(status(SessionId.NEW_YORK, "2026-03-09T11:30:00Z").isOpen)
        assertTrue(status(SessionId.NEW_YORK, "2026-03-09T12:30:00Z").isOpen)
    }

    @Test
    fun `london spring forward shifts utc open by one hour`() {
        // Fri 27 Mar 2026 (GMT): 08:00 local = 08:00Z.
        assertFalse(status(SessionId.LONDON, "2026-03-27T07:30:00Z").isOpen)
        assertTrue(status(SessionId.LONDON, "2026-03-27T08:30:00Z").isOpen)
        // Mon 30 Mar 2026 (BST, clocks went forward Sun 29 Mar): 08:00 local = 07:00Z.
        assertFalse(status(SessionId.LONDON, "2026-03-30T06:30:00Z").isOpen)
        assertTrue(status(SessionId.LONDON, "2026-03-30T07:30:00Z").isOpen)
    }

    @Test
    fun `london fall back shifts utc open back`() {
        // Fri 23 Oct 2026 (BST): 08:00 local = 07:00Z.
        assertTrue(status(SessionId.LONDON, "2026-10-23T07:30:00Z").isOpen)
        // Mon 26 Oct 2026 (GMT again): 08:00 local = 08:00Z.
        assertFalse(status(SessionId.LONDON, "2026-10-26T07:30:00Z").isOpen)
        assertTrue(status(SessionId.LONDON, "2026-10-26T08:30:00Z").isOpen)
    }

    @Test
    fun `sydney daylight saving ends in april`() {
        // Fri 3 Apr 2026 (AEDT, UTC+11): 07:00 local = Thu 20:00Z.
        assertTrue(status(SessionId.SYDNEY, "2026-04-02T21:00:00Z").isOpen) // Fri 08:00 AEDT
        // Mon 6 Apr 2026 (AEST, UTC+10): 07:00 local = Sun 21:00Z (clipped to forex open 22:00Z that week? EDT week)
        // Sat 4 Apr 11:00Z check instead via offsets:
        val friBefore = SessionCalculator.instanceForDate(
            SessionDefaults.schedule(SessionId.SYDNEY), LocalDate.of(2026, 4, 3),
        )
        val monAfter = SessionCalculator.instanceForDate(
            SessionDefaults.schedule(SessionId.SYDNEY), LocalDate.of(2026, 4, 6),
        )
        assertNotNull(friBefore)
        assertNotNull(monAfter)
        // AEDT Friday opens 20:00Z previous day; AEST Monday opens 21:00Z (forex clip: Sun 17:00 EDT = 21:00Z coincidentally)
        assertEquals(t("2026-04-02T20:00:00Z"), friBefore!!.open)
        assertEquals(t("2026-04-05T21:00:00Z"), monAfter!!.open)
    }

    // ---------- forex week clipping ----------

    @Test
    fun `sydney monday is clipped to the sunday 1700 new york open`() {
        // Sydney Mon 12 Jan 07:00 AEDT = Sun 11 Jan 20:00Z, but the forex week
        // opens Sun 17:00 EST = 22:00Z. Before that, Sydney is still closed.
        assertFalse(status(SessionId.SYDNEY, "2026-01-11T21:00:00Z").isOpen)
        val open = status(SessionId.SYDNEY, "2026-01-11T22:30:00Z")
        assertTrue(open.isOpen)
        assertEquals(t("2026-01-11T22:00:00Z"), open.currentInstance?.open)
        assertEquals(t("2026-01-12T05:00:00Z"), open.currentInstance?.close) // 16:00 AEDT
    }

    @Test
    fun `forex week window is sunday 1700 to friday 1700 new york`() {
        val (open, close) = SessionCalculator.forexWeekWindowFor(t("2026-01-07T12:00:00Z"))
        assertEquals(t("2026-01-04T22:00:00Z"), open)
        assertEquals(t("2026-01-09T22:00:00Z"), close)

        // Week of the US spring-forward: Sunday 8 Mar 17:00 EDT = 21:00Z.
        val (dstOpen, dstClose) = SessionCalculator.forexWeekWindowFor(t("2026-03-11T12:00:00Z"))
        assertEquals(t("2026-03-08T21:00:00Z"), dstOpen)
        assertEquals(t("2026-03-13T21:00:00Z"), dstClose)
    }

    // ---------- weekends / next transition ----------

    @Test
    fun `weekend has no sessions and next opens with sydney monday`() {
        val saturday = t("2026-01-10T10:00:00Z")
        val statuses = SessionCalculator.statusesAt(schedules, saturday)
        assertTrue(statuses.none { it.isOpen })

        val next = SessionCalculator.nextTransition(schedules, saturday)
        assertNotNull(next)
        assertEquals(SessionId.SYDNEY, next!!.sessionId)
        assertEquals(TransitionKind.OPEN, next.kind)
        assertEquals(t("2026-01-11T22:00:00Z"), next.at)
    }

    @Test
    fun `next transition is the nearest boundary of any session`() {
        // Mon 07:00Z: Tokyo (09:00-18:00 JST) is open and closes 09:00Z;
        // London opens 08:00Z — sooner.
        val next = SessionCalculator.nextTransition(schedules, t("2026-01-05T07:00:00Z"))
        assertEquals(SessionId.LONDON, next!!.sessionId)
        assertEquals(TransitionKind.OPEN, next.kind)
        assertEquals(t("2026-01-05T08:00:00Z"), next.at)
    }

    // ---------- overlaps & tagging ----------

    @Test
    fun `sessions open at an instant include all overlaps`() {
        // Mon 13:30Z: London afternoon + New York morning.
        assertEquals(
            setOf(SessionId.LONDON, SessionId.NEW_YORK),
            SessionCalculator.sessionsOpenAt(schedules, t("2026-01-05T13:30:00Z")).toSet(),
        )
        // Mon 08:30Z: Tokyo late afternoon + London morning.
        assertEquals(
            setOf(SessionId.TOKYO, SessionId.LONDON),
            SessionCalculator.sessionsOpenAt(schedules, t("2026-01-05T08:30:00Z")).toSet(),
        )
        // Mon 21:30Z: Sydney Tuesday morning + New York Monday afternoon.
        assertEquals(
            setOf(SessionId.SYDNEY, SessionId.NEW_YORK),
            SessionCalculator.sessionsOpenAt(schedules, t("2026-01-05T21:30:00Z")).toSet(),
        )
        // Tue 00:30Z: Sydney + Tokyo Tuesday (London/NY still Monday night).
        assertEquals(
            setOf(SessionId.SYDNEY, SessionId.TOKYO),
            SessionCalculator.sessionsOpenAt(schedules, t("2026-01-06T00:30:00Z")).toSet(),
        )
    }

    @Test
    fun `instance crossing utc midnight still counts`() {
        // Sydney's Tuesday session starts Mon 20:00Z; at Tue 00:30Z it is the
        // same instance (started the previous UTC day).
        val st = status(SessionId.SYDNEY, "2026-01-06T00:30:00Z")
        assertTrue(st.isOpen)
        assertEquals(t("2026-01-05T20:00:00Z"), st.currentInstance?.open)
    }

    // ---------- progress ----------

    @Test
    fun `progress tracks elapsed fraction of the session`() {
        // London 08:00-17:00Z winter; 12:30Z is halfway.
        val st = status(SessionId.LONDON, "2026-01-05T12:30:00Z")
        assertEquals(0.5f, st.progress, 0.001f)
    }

    @Test
    fun `progress before open counts the closed gap`() {
        // London previous close Fri 17:00Z, next open Mon 08:00Z; at Sat 10:00Z
        // the gap is 63h, elapsed 41h -> ~0.65.
        val st = status(SessionId.LONDON, "2026-01-10T10:00:00Z")
        assertFalse(st.isOpen)
        assertEquals(t("2026-01-12T08:00:00Z"), st.nextInstance?.open)
        assertTrue(st.progress > 0.6f && st.progress < 0.7f)
    }

    // ---------- edited times ----------

    @Test
    fun `custom open and close times are respected`() {
        val custom = SessionDefaults.schedule(SessionId.LONDON).copy(
            openTime = LocalTime.of(7, 30),
            closeTime = LocalTime.of(16, 30),
        )
        assertTrue(SessionCalculator.statusAt(custom, t("2026-01-05T07:45:00Z")).isOpen)
        assertFalse(SessionCalculator.statusAt(custom, t("2026-01-05T16:45:00Z")).isOpen)
        assertEquals(
            t("2026-01-05T16:30:00Z"),
            SessionCalculator.statusAt(custom, t("2026-01-05T07:45:00Z")).nextClose,
        )
    }

    @Test
    fun `invalid close-not-after-open yields no instance`() {
        val broken = SessionDefaults.schedule(SessionId.LONDON).copy(
            openTime = LocalTime.of(17, 0),
            closeTime = LocalTime.of(8, 0),
        )
        assertNull(SessionCalculator.instanceForDate(broken, LocalDate.of(2026, 1, 5)))
    }

    // ---------- dial segments ----------

    @Test
    fun `dial segments clip sessions to the device day`() {
        val segments = SessionCalculator.dialSegments(
            schedules = schedules,
            deviceDay = LocalDate.of(2026, 1, 5),
            deviceZone = utc,
        )

        fun segment(id: SessionId, dayOfMonthInstanceStart: Float, epsilon: Float = 0.002f): DialSegment =
            segments.first { it.sessionId == id && kotlin.math.abs(it.startFraction - dayOfMonthInstanceStart) < epsilon }

        // London 08:00-17:00 UTC winter.
        val london = segment(SessionId.LONDON, 8f / 24f)
        assertEquals(17f / 24f, london.endFraction, 0.002f)
        // New York 13:00-22:00Z.
        val newYork = segment(SessionId.NEW_YORK, 13f / 24f)
        assertEquals(22f / 24f, newYork.endFraction, 0.002f)
        // Sydney spills into the UTC day from both sides: Monday-session tail
        // 00:00-05:00 (started Sun 20:00Z) and Tuesday session 20:00-24:00.
        val sydneyTail = segment(SessionId.SYDNEY, 0f)
        assertEquals(5f / 24f, sydneyTail.endFraction, 0.002f)
        val sydneyHead = segment(SessionId.SYDNEY, 20f / 24f)
        assertEquals(1f, sydneyHead.endFraction, 0.002f)
    }

    @Test
    fun `dial segments are empty on a saturday device day`() {
        val segments = SessionCalculator.dialSegments(
            schedules = schedules,
            deviceDay = LocalDate.of(2026, 1, 10),
            deviceZone = utc,
        )
        assertTrue(segments.isEmpty())
    }

    // ---------- stats ----------

    private fun statTrade(id: Long, entryIso: String?, pnl: String, r: String?): SessionTradeInput =
        SessionTradeInput(
            tradeId = id,
            entryInstant = entryIso?.let { t(it) },
            netPnl = BigDecimal(pnl),
            rMultiple = r?.let { BigDecimal(it) },
        )

    @Test
    fun `stats tag overlaps into every containing session`() {
        val stats = SessionStatsCalculator.calculate(
            trades = listOf(
                statTrade(1, "2026-01-05T13:30:00Z", "100", "2"), // LON+NY
                statTrade(2, "2026-01-05T08:30:00Z", "-50", "-1"), // TYO+LON
                statTrade(3, "2026-01-05T13:45:00Z", "50", null), // LON+NY
                statTrade(4, "2026-01-05T21:30:00Z", "-30", "-0.5"), // SYD+NY
                statTrade(5, "2026-01-10T12:00:00Z", "10", "1"), // Saturday: outside
                statTrade(6, null, "5", "1"), // untagged
            ),
            schedules = schedules,
        )

        val london = stats.perSession.getValue(SessionId.LONDON)
        assertEquals(3, london.trades)
        assertEquals(2, london.wins)
        assertEquals(0, BigDecimal("66.7").compareTo(london.winRatePercent))
        assertEquals(0, BigDecimal("100.00").compareTo(london.netPnl))
        assertEquals(0, BigDecimal("0.5").compareTo(london.averageR)) // (2 + -1) / 2, null excluded

        val newYork = stats.perSession.getValue(SessionId.NEW_YORK)
        assertEquals(3, newYork.trades)
        assertEquals(0, BigDecimal("120.00").compareTo(newYork.netPnl))
        assertEquals(0, BigDecimal("0.75").compareTo(newYork.averageR)) // (2 + -0.5) / 2

        val tokyo = stats.perSession.getValue(SessionId.TOKYO)
        assertEquals(1, tokyo.trades)
        assertEquals(0, tokyo.wins)
        assertEquals(0, BigDecimal("0.0").compareTo(tokyo.winRatePercent))
        assertEquals(0, BigDecimal("-1").compareTo(tokyo.averageR))

        val sydney = stats.perSession.getValue(SessionId.SYDNEY)
        assertEquals(1, sydney.trades)
        assertEquals(0, BigDecimal("-30.00").compareTo(sydney.netPnl))

        // Overlaps: LON+NY has the most trades and sorts first.
        assertEquals(3, stats.overlaps.size)
        val lonNy = stats.overlaps.first()
        assertEquals(setOf(SessionId.LONDON, SessionId.NEW_YORK), lonNy.sessions)
        assertEquals(2, lonNy.trades)
        assertEquals(0, BigDecimal("150.00").compareTo(lonNy.netPnl))
        assertEquals(0, BigDecimal("2").compareTo(lonNy.averageR)) // only trade 1 defines R

        val outside = stats.outsideHours
        assertNotNull(outside)
        assertEquals(1, outside!!.trades)
        assertEquals(0, BigDecimal("10.00").compareTo(outside.netPnl))
        assertEquals(1, stats.untaggedTrades)
    }

    @Test
    fun `stats with no trades are zeroed rows`() {
        val stats = SessionStatsCalculator.calculate(trades = emptyList(), schedules = schedules)
        assertEquals(4, stats.perSession.size)
        assertTrue(stats.perSession.values.all { it.trades == 0 && it.winRatePercent == null && it.averageR == null })
        assertTrue(stats.overlaps.isEmpty())
        assertNull(stats.outsideHours)
        assertEquals(0, stats.untaggedTrades)
    }

    @Test
    fun `breakeven trade counts as trade but not win`() {
        val stats = SessionStatsCalculator.calculate(
            trades = listOf(statTrade(1, "2026-01-05T09:00:00Z", "0", null)),
            schedules = schedules,
        )
        val london = stats.perSession.getValue(SessionId.LONDON)
        assertEquals(1, london.trades)
        assertEquals(0, london.wins)
        assertNull(london.averageR)
        assertEquals(YearMonth.of(2026, 1), YearMonth.from(LocalDate.of(2026, 1, 5)))
    }

    // ---------- dial segment helpers ----------

    @Test
    fun `dial segment sweep and containment`() {
        val seg = DialSegment(SessionId.LONDON, 0.25f, 0.75f)
        assertEquals(0.5f, seg.sweepFraction(), 0.0001f)
        assertTrue(seg.contains(0.25f))
        assertTrue(seg.contains(0.5f))
        assertFalse(seg.contains(0.75f))
        assertFalse(seg.contains(0.1f))
    }

    @Test
    fun `overlap ranges intersect only across sessions`() {
        val london = DialSegment(SessionId.LONDON, 8f / 24f, 17f / 24f)
        val newYork = DialSegment(SessionId.NEW_YORK, 13f / 24f, 22f / 24f)
        val tokyoMorning = DialSegment(SessionId.TOKYO, 0f, 3f / 24f)

        val range = london.overlapRange(newYork)
        assertNotNull(range)
        assertEquals(13f / 24f, range!!.first, 0.0001f)
        assertEquals(17f / 24f, range.second, 0.0001f)
        assertNull(london.overlapRange(tokyoMorning))

        assertTrue(isOverlapSegment(london, listOf(london, newYork)))
        assertFalse(isOverlapSegment(london, listOf(london, tokyoMorning)))
        // Same-session slices never count as overlaps.
        val londonOther = DialSegment(SessionId.LONDON, 12f / 24f, 20f / 24f)
        assertFalse(isOverlapSegment(london, listOf(london, londonOther)))

        val ranges = overlapRangesOf(london, listOf(london, newYork, tokyoMorning))
        assertEquals(1, ranges.size)
        assertEquals(13f / 24f, ranges[0].first, 0.0001f)
    }
}
