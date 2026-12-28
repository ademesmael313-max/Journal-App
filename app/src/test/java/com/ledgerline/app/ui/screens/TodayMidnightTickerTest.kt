package com.ledgerline.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/**
 * The Today screen's day ticker must fire just after local midnight so an
 * app left open overnight rolls its "today" over without a restart.
 */
class TodayMidnightTickerTest {

    @Test
    fun `late evening waits until midnight plus buffer`() {
        val now = LocalDateTime.of(2026, 1, 5, 23, 59, 30)
        assertEquals(31_000L, millisUntilNextMidnight(now))
    }

    @Test
    fun `exactly midnight waits a full day`() {
        val now = LocalDateTime.of(2026, 1, 5, 0, 0, 0)
        assertEquals(86_401_000L, millisUntilNextMidnight(now))
    }

    @Test
    fun `midday waits half a day`() {
        val now = LocalDateTime.of(2026, 1, 5, 12, 0, 0)
        assertEquals(43_201_000L, millisUntilNextMidnight(now))
    }

    @Test
    fun `last half second still waits at least the buffer`() {
        val now = LocalDateTime.of(2026, 1, 5, 23, 59, 59, 500_000_000)
        assertEquals(1_500L, millisUntilNextMidnight(now))
    }

    @Test
    fun `result is always at least one second`() {
        val probes = listOf(
            LocalDateTime.of(2026, 1, 5, 23, 59, 59, 999_999_999),
            LocalDateTime.of(2026, 3, 29, 1, 30, 0),
            LocalDateTime.of(2026, 12, 31, 23, 59, 59),
        )
        probes.forEach { now ->
            assertTrue(millisUntilNextMidnight(now) >= 1_000L)
        }
    }
}
