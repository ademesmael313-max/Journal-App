package com.ledgerline.app.domain.widget

import com.ledgerline.app.data.local.entity.ExecutionType
import com.ledgerline.app.data.local.entity.TradeDirection
import com.ledgerline.app.data.local.entity.TradeStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId

class WidgetTodayCalculatorTest {

    private fun bd(value: String) = BigDecimal(value)
    private fun ts(value: String) = Instant.parse(value)

    private val account = WidgetAccountInput(
        id = 1L,
        name = "Main Account",
        currency = "USD",
        startingBalance = bd("10000.00"),
    )

    private fun entry(price: String, qty: String, at: String, fee: String = "0") =
        WidgetExecutionInput(ExecutionType.ENTRY, bd(price), bd(qty), bd(fee), ts(at))

    private fun exit(price: String, qty: String, at: String, fee: String = "0") =
        WidgetExecutionInput(ExecutionType.EXIT, bd(price), bd(qty), bd(fee), ts(at))

    private fun trade(
        status: TradeStatus,
        openTime: String?,
        executions: List<WidgetExecutionInput>,
        tradeFees: String = "0",
    ) = WidgetTradeInput(
        direction = TradeDirection.LONG,
        status = status,
        openTime = openTime?.let { ts(it) },
        executions = executions,
        tradeFees = bd(tradeFees),
    )

    private fun contentOf(state: WidgetTodayState): WidgetTodayState.Content =
        state as WidgetTodayState.Content

    @Test
    fun `midnight rollover - yesterday exits excluded, today exits counted in device zone`() {
        // Asia/Tokyo is UTC+9. now = 2026-03-01T17:00Z = 2026-03-02 02:00 JST.
        val zone = ZoneId.of("Asia/Tokyo")
        val now = ts("2026-03-01T17:00:00Z")
        val trades = listOf(
            trade(
                status = TradeStatus.CLOSED,
                openTime = "2026-03-01T10:00:00Z", // Mar 1 19:00 JST (yesterday)
                executions = listOf(
                    entry("100", "10", "2026-03-01T10:00:00Z"),
                    exit("90", "4", "2026-03-01T14:00:00Z"), // Mar 1 23:00 JST -> yesterday, -40
                    exit("110", "6", "2026-03-01T16:00:00Z"), // Mar 2 01:00 JST -> today, +60
                ),
            ),
        )

        val content = contentOf(
            WidgetTodayCalculator.calculate(account, trades, bd("0"), false, now, zone),
        )

        assertEquals(bd("60.00"), content.todayNetPnl)
        assertEquals(0, content.tradesToday) // opened yesterday in JST
        assertTrue(content.hasActivityToday)

        // Same data a day later (Mar 3 JST): nothing counts anymore.
        val nextDay = contentOf(
            WidgetTodayCalculator.calculate(
                account, trades, bd("0"), false, ts("2026-03-02T17:00:00Z"), zone,
            ),
        )
        assertEquals(bd("0.00"), nextDay.todayNetPnl)
        assertFalse(nextDay.hasActivityToday)
    }

    @Test
    fun `partial exit today of a still-open trade counts with prorated fees`() {
        val zone = ZoneId.of("UTC")
        val now = ts("2026-03-02T15:00:00Z")
        val trades = listOf(
            trade(
                status = TradeStatus.OPEN,
                openTime = "2026-03-01T10:00:00Z",
                executions = listOf(
                    entry("100", "10", "2026-03-01T10:00:00Z", fee = "2"),
                    exit("90", "4", "2026-03-01T11:00:00Z", fee = "1"), // yesterday
                    exit("110", "6", "2026-03-02T09:00:00Z", fee = "1"), // today, partial
                ),
            ),
        )

        val content = contentOf(
            WidgetTodayCalculator.calculate(account, trades, bd("0"), false, now, zone),
        )

        // gross today = (110-100)*6 = 60; fees = exit fee 1 + entry fees 2 * (6/10) = 1.20
        assertEquals(bd("57.80"), content.todayNetPnl)
        assertEquals(1, content.openTrades)
        assertEquals(0, content.tradesToday) // opened yesterday
        assertTrue(content.hasActivityToday)
    }

    @Test
    fun `trade opened and closed today matches whole-trade net Pnl including all fees`() {
        val zone = ZoneId.of("UTC")
        val now = ts("2026-03-02T15:00:00Z")
        val trades = listOf(
            trade(
                status = TradeStatus.CLOSED,
                openTime = "2026-03-02T10:00:00Z",
                executions = listOf(
                    entry("100", "10", "2026-03-02T10:00:00Z", fee = "2"),
                    exit("120", "10", "2026-03-02T11:00:00Z", fee = "1"),
                ),
                tradeFees = "3",
            ),
        )

        val content = contentOf(
            WidgetTodayCalculator.calculate(account, trades, bd("0"), false, now, zone),
        )

        // gross 200 - entry fee 2 - exit fee 1 - trade fees 3 = 194 (same as TradeCalculator)
        assertEquals(bd("194.00"), content.todayNetPnl)
        assertEquals(1, content.tradesToday)
        assertEquals(0, content.openTrades)
    }

    @Test
    fun `no limit set - bar data absent even with losses`() {
        val zone = ZoneId.of("UTC")
        val now = ts("2026-03-02T15:00:00Z")
        val trades = listOf(
            trade(
                status = TradeStatus.CLOSED,
                openTime = "2026-03-02T10:00:00Z",
                executions = listOf(
                    entry("100", "5", "2026-03-02T10:00:00Z"),
                    exit("90", "5", "2026-03-02T11:00:00Z"), // -50
                ),
            ),
        )

        val content = contentOf(
            WidgetTodayCalculator.calculate(account, trades, bd("0"), false, now, zone),
        )

        assertEquals(bd("-50.00"), content.todayNetPnl)
        assertNull(content.lossLimitAmount)
        assertNull(content.remainingLimitAmount)
        assertNull(content.remainingPercent)
        assertNull(content.usedPercent)
        assertFalse(content.limitReached)
    }

    @Test
    fun `limit exceeded - remaining clamps to zero and limit reached`() {
        val zone = ZoneId.of("UTC")
        val now = ts("2026-03-02T15:00:00Z")
        val trades = listOf(
            trade(
                status = TradeStatus.CLOSED,
                openTime = "2026-03-02T10:00:00Z",
                executions = listOf(
                    entry("100", "25", "2026-03-02T10:00:00Z"),
                    exit("90", "25", "2026-03-02T11:00:00Z"), // -250 vs limit 200 (2% of 10000)
                ),
            ),
        )

        val content = contentOf(
            WidgetTodayCalculator.calculate(account, trades, bd("2"), false, now, zone),
        )

        assertEquals(bd("200.00"), content.lossLimitAmount)
        assertEquals(bd("0.00"), content.remainingLimitAmount)
        assertEquals(bd("0.0"), content.remainingPercent)
        assertEquals(bd("125.0"), content.usedPercent)
        assertTrue(content.limitReached)
    }

    @Test
    fun `profits do not raise the remaining limit`() {
        val zone = ZoneId.of("UTC")
        val now = ts("2026-03-02T15:00:00Z")
        val trades = listOf(
            trade(
                status = TradeStatus.CLOSED,
                openTime = "2026-03-02T10:00:00Z",
                executions = listOf(
                    entry("100", "8", "2026-03-02T10:00:00Z"),
                    exit("110", "8", "2026-03-02T11:00:00Z"), // +80
                ),
            ),
        )

        val content = contentOf(
            WidgetTodayCalculator.calculate(account, trades, bd("2"), false, now, zone),
        )

        assertEquals(bd("200.00"), content.remainingLimitAmount)
        assertEquals(bd("0.0"), content.usedPercent)
        assertEquals(bd("100.0"), content.remainingPercent)
        assertFalse(content.limitReached)
    }

    @Test
    fun `partial loss consumes part of the limit`() {
        val zone = ZoneId.of("UTC")
        val now = ts("2026-03-02T15:00:00Z")
        val trades = listOf(
            trade(
                status = TradeStatus.CLOSED,
                openTime = "2026-03-02T10:00:00Z",
                executions = listOf(
                    entry("100", "5", "2026-03-02T10:00:00Z"),
                    exit("90", "5", "2026-03-02T11:00:00Z"), // -50 of 200 limit
                ),
            ),
        )

        val content = contentOf(
            WidgetTodayCalculator.calculate(account, trades, bd("2"), false, now, zone),
        )

        assertEquals(bd("150.00"), content.remainingLimitAmount)
        assertEquals(bd("25.0"), content.usedPercent)
        assertEquals(bd("75.0"), content.remainingPercent)
        assertFalse(content.limitReached)
    }

    @Test
    fun `deleted account yields the missing-account error state`() {
        val state = WidgetTodayCalculator.calculate(
            account = null,
            tradesOfAccount = emptyList(),
            dailyLossLimitPercent = bd("2"),
            hideAmounts = false,
            now = ts("2026-03-02T15:00:00Z"),
            zone = ZoneId.of("UTC"),
        )
        assertEquals(WidgetTodayState.AccountMissing, state)
    }

    @Test
    fun `hidden amounts null out money but keep limit percentages`() {
        val zone = ZoneId.of("UTC")
        val now = ts("2026-03-02T15:00:00Z")
        val trades = listOf(
            trade(
                status = TradeStatus.CLOSED,
                openTime = "2026-03-02T10:00:00Z",
                executions = listOf(
                    entry("100", "5", "2026-03-02T10:00:00Z"),
                    exit("90", "5", "2026-03-02T11:00:00Z"), // -50
                ),
            ),
        )

        val content = contentOf(
            WidgetTodayCalculator.calculate(account, trades, bd("2"), true, now, zone),
        )

        assertTrue(content.hideAmounts)
        assertNull(content.todayNetPnl)
        assertNull(content.lossLimitAmount)
        assertNull(content.remainingLimitAmount)
        assertEquals(bd("25.0"), content.usedPercent)
        assertEquals(bd("75.0"), content.remainingPercent)
        assertFalse(content.limitReached)
    }

    @Test
    fun `hidden amounts with no limit expose no percentages`() {
        val content = contentOf(
            WidgetTodayCalculator.calculate(
                account, emptyList(), bd("0"), true,
                ts("2026-03-02T15:00:00Z"), ZoneId.of("UTC"),
            ),
        )
        assertNull(content.todayNetPnl)
        assertNull(content.usedPercent)
        assertNull(content.remainingPercent)
        assertEquals(0, content.tradesToday)
        assertEquals(0, content.openTrades)
        assertFalse(content.hasActivityToday)
    }

    @Test
    fun `counts trades opened today and open trades`() {
        val zone = ZoneId.of("UTC")
        val now = ts("2026-03-02T15:00:00Z")
        val trades = listOf(
            // opened yesterday, closed today -> not counted as opened today
            trade(
                status = TradeStatus.CLOSED,
                openTime = "2026-03-01T10:00:00Z",
                executions = listOf(
                    entry("100", "1", "2026-03-01T10:00:00Z"),
                    exit("101", "1", "2026-03-02T10:00:00Z"),
                ),
            ),
            // opened today, still open -> both counts
            trade(
                status = TradeStatus.OPEN,
                openTime = "2026-03-02T09:00:00Z",
                executions = listOf(entry("100", "1", "2026-03-02T09:00:00Z")),
            ),
            // opened today (openTime null -> first execution), closed today
            trade(
                status = TradeStatus.CLOSED,
                openTime = null,
                executions = listOf(
                    entry("100", "1", "2026-03-02T08:00:00Z"),
                    exit("99", "1", "2026-03-02T08:30:00Z"),
                ),
            ),
        )

        val content = contentOf(
            WidgetTodayCalculator.calculate(account, trades, bd("0"), false, now, zone),
        )

        assertEquals(2, content.tradesToday)
        assertEquals(1, content.openTrades)
        // +1 from yesterday's trade exit today, -1 from third trade = 0 net
        assertEquals(bd("0.00"), content.todayNetPnl)
    }
}
