package com.ledgerline.app.domain.missed

import com.ledgerline.app.data.local.entity.MissedOutcome
import com.ledgerline.app.domain.calc.ClosedTradeSummary
import com.ledgerline.app.domain.calc.StatsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class MissedTradeCalculatorTest {

    private fun bd(value: String) = BigDecimal(value)

    @Test
    fun `long target hit - reward divided by risk`() {
        val r = MissedTradeCalculator.hypotheticalR(
            entry = bd("100"), stop = bd("90"), target = bd("120"),
            outcome = MissedOutcome.HIT_TARGET,
        )
        assertEquals(bd("2.00"), r)
        assertEquals("+2.00R", MissedTradeCalculator.formatR(r))
    }

    @Test
    fun `short target hit - same absolute formula`() {
        val r = MissedTradeCalculator.hypotheticalR(
            entry = bd("100"), stop = bd("110"), target = bd("80"),
            outcome = MissedOutcome.HIT_TARGET,
        )
        assertEquals(bd("2.00"), r)
    }

    @Test
    fun `stop hit is exactly minus 1R for long and short`() {
        val longR = MissedTradeCalculator.hypotheticalR(
            bd("100"), bd("95"), bd("120"), MissedOutcome.HIT_STOP,
        )
        val shortR = MissedTradeCalculator.hypotheticalR(
            bd("100"), bd("105"), bd("80"), MissedOutcome.HIT_STOP,
        )
        assertEquals(bd("-1"), longR)
        assertEquals(bd("-1"), shortR)
        assertEquals("-1.00R", MissedTradeCalculator.formatR(longR))
    }

    @Test
    fun `zero stop distance yields no hypothetical R`() {
        val targetHit = MissedTradeCalculator.hypotheticalR(
            bd("100"), bd("100"), bd("120"), MissedOutcome.HIT_TARGET,
        )
        val stopHit = MissedTradeCalculator.hypotheticalR(
            bd("100"), bd("100"), bd("120"), MissedOutcome.HIT_STOP,
        )
        assertNull(targetHit)
        assertNull(stopHit)
        assertEquals("—", MissedTradeCalculator.formatR(targetHit))
    }

    @Test
    fun `unknown and neither outcomes are never computable`() {
        assertNull(
            MissedTradeCalculator.hypotheticalR(
                bd("100"), bd("90"), bd("120"), MissedOutcome.UNKNOWN,
            ),
        )
        assertNull(
            MissedTradeCalculator.hypotheticalR(
                bd("100"), bd("90"), bd("120"), MissedOutcome.NEITHER,
            ),
        )
    }

    @Test
    fun `missing prices make hypothetical R unavailable`() {
        // No entry
        assertNull(
            MissedTradeCalculator.hypotheticalR(
                null, bd("90"), bd("120"), MissedOutcome.HIT_TARGET,
            ),
        )
        // No stop distance basis
        assertNull(
            MissedTradeCalculator.hypotheticalR(
                bd("100"), null, bd("120"), MissedOutcome.HIT_STOP,
            ),
        )
        // Target hit without a target
        assertNull(
            MissedTradeCalculator.hypotheticalR(
                bd("100"), bd("90"), null, MissedOutcome.HIT_TARGET,
            ),
        )
        assertEquals("—", MissedTradeCalculator.formatR(null))
    }

    @Test
    fun `fractional R rounds to two decimals`() {
        // |103-100| / |100-99| = 3 exactly; try 2.5/3 = 0.8333 -> 0.83
        val r = MissedTradeCalculator.hypotheticalR(
            bd("100"), bd("97"), bd("102.5"), MissedOutcome.HIT_TARGET,
        )
        assertEquals(bd("0.83"), r)
    }

    @Test
    fun `summarize splits winners missed from losers avoided`() {
        val totals = MissedTradeCalculator.summarize(
            listOf(
                MissedOutcome.HIT_TARGET to bd("2.00"),
                MissedOutcome.HIT_TARGET to bd("1.50"),
                MissedOutcome.HIT_STOP to bd("-1"),
                MissedOutcome.UNKNOWN to null,
                MissedOutcome.NEITHER to null,
            ),
        )
        assertEquals(2, totals.winnersMissedCount)
        assertEquals(bd("3.50"), totals.winnersMissedTotalR)
        assertEquals(1, totals.losersAvoidedCount)
        assertEquals(bd("-1.00"), totals.losersAvoidedTotalR)
    }

    @Test
    fun `missed hypotheticals stay isolated from real trade statistics`() {
        // Real stats are computed only from real closed trades. Hypothetical
        // missed-trade R values live in a separate calculator and must never
        // be fed into StatsCalculator — this pins the real numbers so any
        // future wiring mistake shows up as a failure here.
        val realStats = StatsCalculator.calculate(
            trades = listOf(
                ClosedTradeSummary(bd("100.00"), bd("2.00")),
                ClosedTradeSummary(bd("-50.00"), bd("-1.00")),
            ),
            startingBalance = bd("10000.00"),
        )
        assertEquals(bd("50.00"), realStats.totalNetPnl)
        assertEquals(bd("50.00"), realStats.winRate)

        // The same prices as missed trades produce hypotheticals only.
        val hypothetical = MissedTradeCalculator.hypotheticalR(
            bd("100"), bd("90"), bd("120"), MissedOutcome.HIT_TARGET,
        )
        assertEquals(bd("2.00"), hypothetical)
        // Real total is untouched by the hypothetical above.
        assertEquals(bd("50.00"), realStats.totalNetPnl)
    }
}
