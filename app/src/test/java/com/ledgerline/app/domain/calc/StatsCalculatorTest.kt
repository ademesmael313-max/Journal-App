package com.ledgerline.app.domain.calc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class StatsCalculatorTest {

    @Test
    fun zeroLosses_profitFactorIsNull() {
        val stats = StatsCalculator.calculate(
            trades = listOf(
                ClosedTradeSummary(bd("100.00"), bd("2.0")),
                ClosedTradeSummary(bd("50.00"), bd("1.0")),
            ),
            startingBalance = bd("1000.00"),
        )

        assertEquals(2, stats.totalTrades)
        assertEquals(2, stats.wins)
        assertEquals(0, stats.losses)
        assertEquals(bd("100.00"), stats.winRate)
        assertNull(stats.profitFactor)
        assertEquals(bd("1.50"), stats.expectancyR)
        assertEquals(bd("75.00"), stats.averageWin)
        assertNull(stats.averageLoss)
        assertEquals(bd("0.00"), stats.maxDrawdown)
        assertEquals(2, stats.longestWinStreak)
        assertEquals(2, stats.currentWinStreak)
    }

    @Test
    fun mixedTrades_computesDrawdownStreaksAndExpectancy() {
        val stats = StatsCalculator.calculate(
            trades = listOf(
                ClosedTradeSummary(bd("200.00"), bd("2.0")),   // eq 1200, peak 1200
                ClosedTradeSummary(bd("-100.00"), bd("-1.0")), // eq 1100, dd 100
                ClosedTradeSummary(bd("-50.00"), bd("-0.5")),  // eq 1050, dd 150 (12.50%)
                ClosedTradeSummary(bd("0.00"), bd("0.0")),     // breakeven resets streak
                ClosedTradeSummary(bd("300.00"), bd("3.0")),   // eq 1350, peak 1350
            ),
            startingBalance = bd("1000.00"),
        )

        assertEquals(5, stats.totalTrades)
        assertEquals(2, stats.wins)
        assertEquals(2, stats.losses)
        assertEquals(1, stats.breakevens)
        assertEquals(bd("40.00"), stats.winRate)
        assertEquals(bd("3.33"), stats.profitFactor) // 500 / 150
        assertEquals(bd("0.70"), stats.expectancyR)  // (2 - 1 - 0.5 + 0 + 3) / 5
        assertEquals(bd("250.00"), stats.averageWin)
        assertEquals(bd("-75.00"), stats.averageLoss)
        assertEquals(bd("150.00"), stats.maxDrawdown)
        assertEquals(bd("12.50"), stats.maxDrawdownPercent)
        assertEquals(1, stats.longestWinStreak)
        assertEquals(2, stats.longestLossStreak)
        assertEquals(1, stats.currentWinStreak)
        assertEquals(0, stats.currentLossStreak)
    }

    @Test
    fun emptyList_returnsZeroedStats() {
        val stats = StatsCalculator.calculate(emptyList())
        assertEquals(0, stats.totalTrades)
        assertEquals(bd("0"), stats.winRate)
        assertNull(stats.profitFactor)
        assertNull(stats.expectancyR)
        assertEquals(bd("0"), stats.maxDrawdown)
    }

    private fun bd(value: String): BigDecimal = BigDecimal(value)
}
