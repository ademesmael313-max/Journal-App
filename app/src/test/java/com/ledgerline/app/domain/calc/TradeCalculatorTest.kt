package com.ledgerline.app.domain.calc

import com.ledgerline.app.data.local.entity.ExecutionType
import com.ledgerline.app.data.local.entity.TradeDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class TradeCalculatorTest {

    @Test
    fun longTrade_profitAndRMultiple() {
        val result = TradeCalculator.calculate(
            TradeCalcInput(
                direction = TradeDirection.LONG,
                executions = listOf(
                    ExecutionInput(ExecutionType.ENTRY, bd("100.00"), bd("10")),
                    ExecutionInput(ExecutionType.EXIT, bd("106.00"), bd("10")),
                ),
                initialStop = bd("98.00"),
                tradeFees = bd("2.00"),
            ),
        )

        assertEquals(bd("100.00"), result.avgEntry!!.setScale(2))
        assertEquals(bd("106.00"), result.avgExit!!.setScale(2))
        assertEquals(bd("60.00"), result.grossPnl)
        assertEquals(bd("58.00"), result.netPnl)
        assertEquals(bd("20.00"), result.initialRisk)
        assertEquals(bd("2.9000"), result.rMultiple)
        assertEquals("+2.90R", result.formatRMultiple())
    }

    @Test
    fun shortTrade_profitAndLoss() {
        val win = TradeCalculator.calculate(
            TradeCalcInput(
                direction = TradeDirection.SHORT,
                executions = listOf(
                    ExecutionInput(ExecutionType.ENTRY, bd("200.00"), bd("5")),
                    ExecutionInput(ExecutionType.EXIT, bd("190.00"), bd("5")),
                ),
                initialStop = bd("205.00"),
                tradeFees = bd("5.00"),
            ),
        )
        assertEquals(bd("50.00"), win.grossPnl)
        assertEquals(bd("45.00"), win.netPnl)
        assertEquals(bd("25.00"), win.initialRisk)
        assertEquals(bd("1.8000"), win.rMultiple)

        val loss = TradeCalculator.calculate(
            TradeCalcInput(
                direction = TradeDirection.SHORT,
                executions = listOf(
                    ExecutionInput(ExecutionType.ENTRY, bd("200.00"), bd("5")),
                    ExecutionInput(ExecutionType.EXIT, bd("205.00"), bd("5")),
                ),
                initialStop = bd("205.00"),
                tradeFees = bd("0.00"),
            ),
        )
        assertEquals(bd("-25.00"), loss.netPnl)
        assertEquals(bd("-1.0000"), loss.rMultiple)
        assertEquals("-1.00R", loss.formatRMultiple())
    }

    @Test
    fun partialExits_weightedAverageAndClosedQtyOnly() {
        val result = TradeCalculator.calculate(
            TradeCalcInput(
                direction = TradeDirection.LONG,
                executions = listOf(
                    ExecutionInput(ExecutionType.ENTRY, bd("50.00"), bd("10")),
                    ExecutionInput(ExecutionType.EXIT, bd("55.00"), bd("4")),
                    ExecutionInput(ExecutionType.EXIT, bd("60.00"), bd("2")),
                ),
                initialStop = bd("45.00"),
                tradeFees = bd("3.00"),
            ),
        )

        // Closed qty is 6 (4 + 2). Avg exit = (220 + 120) / 6 = 56.6666...
        // Gross P&L on 6 closed units = (56.6666... - 50) * 6 = 40.00
        assertEquals(bd("6"), result.closedQty)
        assertEquals(bd("40.00"), result.grossPnl)
        assertEquals(bd("37.00"), result.netPnl)
        // Initial risk uses full entry qty (10 * |50 - 45| = 50.00)
        assertEquals(bd("50.00"), result.initialRisk)
        assertEquals(bd("0.7400"), result.rMultiple)
    }

    @Test
    fun breakevenTrade_exactZeroNetPnl() {
        val result = TradeCalculator.calculate(
            TradeCalcInput(
                direction = TradeDirection.LONG,
                executions = listOf(
                    ExecutionInput(ExecutionType.ENTRY, bd("100.00"), bd("10")),
                    ExecutionInput(ExecutionType.EXIT, bd("100.50"), bd("10")),
                ),
                initialStop = bd("95.00"),
                tradeFees = bd("5.00"),
            ),
        )

        assertEquals(bd("5.00"), result.grossPnl)
        assertEquals(bd("0.00"), result.netPnl)
        assertEquals(bd("0.0000"), result.rMultiple)
        assertEquals("0.00R", result.formatRMultiple())
    }

    @Test
    fun noStopLoss_rMultipleIsNullAndFormatsAsDash() {
        val result = TradeCalculator.calculate(
            TradeCalcInput(
                direction = TradeDirection.LONG,
                executions = listOf(
                    ExecutionInput(ExecutionType.ENTRY, bd("1.1000"), bd("10000")),
                    ExecutionInput(ExecutionType.EXIT, bd("1.1050"), bd("10000")),
                ),
                initialStop = null,
            ),
        )

        assertNull(result.initialRisk)
        assertNull(result.rMultiple)
        assertEquals("—", result.formatRMultiple())
        assertEquals(bd("50.00"), result.netPnl)
    }

    @Test
    fun multiplierAndConversionRate_appliedCorrectly() {
        val result = TradeCalculator.calculate(
            TradeCalcInput(
                direction = TradeDirection.LONG,
                executions = listOf(
                    ExecutionInput(ExecutionType.ENTRY, bd("5000.00"), bd("2")),
                    ExecutionInput(ExecutionType.EXIT, bd("5010.00"), bd("2")),
                ),
                initialStop = bd("4995.00"),
                contractMultiplier = bd("5"),
                conversionRate = bd("1.25"),
                tradeFees = bd("10.00"),
            ),
        )

        // Gross = (10) * 2 * 1 * 5 * 1.25 = 125.00
        assertEquals(bd("125.00"), result.grossPnl)
        assertEquals(bd("115.00"), result.netPnl)
        // Initial risk = 5 * 2 * 5 * 1.25 = 62.50
        assertEquals(bd("62.50"), result.initialRisk)
        assertEquals(bd("1.8400"), result.rMultiple)
    }

    @Test
    fun positionSizeCalculator_returnsExactSize() {
        val size = TradeCalculator.calculatePositionSize(
            balance = bd("10000.00"),
            riskPercent = bd("1.0"),
            entryPrice = bd("100.00"),
            stopPrice = bd("95.00"),
        )
        // Risk $100 / $5 per unit = 20.00 units
        assertEquals(bd("20.00"), size)
    }

    private fun bd(value: String): BigDecimal = BigDecimal(value)
}
