package com.ledgerline.app.domain.calendar

import com.ledgerline.app.data.local.entity.ExecutionType
import com.ledgerline.app.data.local.entity.TradeDirection
import com.ledgerline.app.data.local.entity.TradeStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class PnlCalendarCalculatorTest {

    private val utc: ZoneId = ZoneId.of("UTC")

    private fun bd(value: String): BigDecimal = BigDecimal(value)

    private fun entry(price: String, qty: String, fee: String = "0", at: String) =
        CalendarExecutionInput(ExecutionType.ENTRY, bd(price), bd(qty), bd(fee), Instant.parse(at))

    private fun exit(price: String, qty: String, fee: String = "0", at: String) =
        CalendarExecutionInput(ExecutionType.EXIT, bd(price), bd(qty), bd(fee), Instant.parse(at))

    private fun trade(
        id: Long = 1,
        direction: TradeDirection = TradeDirection.LONG,
        executions: List<CalendarExecutionInput>,
        stop: String? = null,
        fees: String = "0",
        status: TradeStatus = TradeStatus.CLOSED,
    ) = CalendarTradeInput(
        tradeId = id,
        accountId = 1,
        symbol = "AAPL",
        direction = direction,
        status = status,
        executions = executions,
        initialStop = stop?.let { bd(it) },
        tradeFees = bd(fees),
    )

    private fun dayMoney(month: PnlCalendarMonth, date: LocalDate): BigDecimal =
        month.days.getValue(date).netPnl

    private fun assertMoney(expected: String, actual: BigDecimal?) {
        assertNotNull("expected money $expected but was null", actual)
        assertEquals(0, bd(expected).compareTo(actual), "expected $expected but was $actual")
    }

    // ---------- basic attribution ----------

    @Test
    fun `fully closed trade lands on its exit day`() {
        val month = PnlCalendarCalculator.calculateMonth(
            trades = listOf(
                trade(
                    executions = listOf(
                        entry("100", "10", at = "2026-01-05T14:00:00Z"),
                        exit("110", "10", at = "2026-01-05T20:00:00Z"),
                    ),
                ),
            ),
            startingBalance = bd("10000"),
            month = YearMonth.of(2026, 1),
            zone = utc,
        )

        assertMoney("100", dayMoney(month, LocalDate.of(2026, 1, 5)))
        assertMoney("100", month.monthNetPnl)
        assertEquals(1, month.tradeCount)
        assertEquals(1, month.exitCount)
        assertEquals(1, month.activeDays)
        assertEquals(1, month.days.getValue(LocalDate.of(2026, 1, 5)).wins)
        assertEquals(LocalDate.of(2026, 1, 5), month.bestDay?.date)
        assertEquals(0, bd("100.0").compareTo(month.dayWinRatePercent))
    }

    @Test
    fun `short trade profit is positive when price falls`() {
        val month = PnlCalendarCalculator.calculateMonth(
            trades = listOf(
                trade(
                    direction = TradeDirection.SHORT,
                    executions = listOf(
                        entry("100", "10", at = "2026-01-05T14:00:00Z"),
                        exit("90", "10", at = "2026-01-05T20:00:00Z"),
                    ),
                ),
            ),
            startingBalance = bd("10000"),
            month = YearMonth.of(2026, 1),
            zone = utc,
        )
        assertMoney("100", dayMoney(month, LocalDate.of(2026, 1, 5)))
    }

    @Test
    fun `exit fee counts in full on the slice`() {
        val month = PnlCalendarCalculator.calculateMonth(
            trades = listOf(
                trade(
                    executions = listOf(
                        entry("100", "10", at = "2026-01-05T14:00:00Z"),
                        exit("110", "10", fee = "5", at = "2026-01-05T20:00:00Z"),
                    ),
                ),
            ),
            startingBalance = bd("10000"),
            month = YearMonth.of(2026, 1),
            zone = utc,
        )
        assertMoney("95", dayMoney(month, LocalDate.of(2026, 1, 5)))
    }

    @Test
    fun `breakeven day has no win or loss`() {
        val month = PnlCalendarCalculator.calculateMonth(
            trades = listOf(
                trade(
                    executions = listOf(
                        entry("100", "10", at = "2026-01-05T14:00:00Z"),
                        exit("100", "10", at = "2026-01-05T20:00:00Z"),
                    ),
                ),
            ),
            startingBalance = bd("10000"),
            month = YearMonth.of(2026, 1),
            zone = utc,
        )
        val day = month.days.getValue(LocalDate.of(2026, 1, 5))
        assertMoney("0", day.netPnl)
        assertEquals(0, day.wins)
        assertEquals(0, day.losses)
        assertEquals(1, day.breakevens)
        assertEquals(0, bd("0.0").compareTo(month.dayWinRatePercent))
    }

    // ---------- partial exits across midnight ----------

    @Test
    fun `partial exits are split by exit day with fees prorated by quantity`() {
        // Entry fee 10 prorated 40/60 by closed quantity: day1 20-4=16, day2 90-6=84.
        val month = PnlCalendarCalculator.calculateMonth(
            trades = listOf(
                trade(
                    executions = listOf(
                        entry("100", "10", fee = "10", at = "2026-01-05T14:00:00Z"),
                        exit("105", "4", at = "2026-01-05T23:30:00Z"),
                        exit("115", "6", at = "2026-01-06T00:30:00Z"),
                    ),
                ),
            ),
            startingBalance = bd("10000"),
            month = YearMonth.of(2026, 1),
            zone = utc,
        )

        assertMoney("16", dayMoney(month, LocalDate.of(2026, 1, 5)))
        assertMoney("84", dayMoney(month, LocalDate.of(2026, 1, 6)))
        // Slices sum to the whole-trade net (gross 100 - fees 10).
        assertMoney("100", month.monthNetPnl)
        // One distinct trade for the month even though it spans two days.
        assertEquals(1, month.tradeCount)
        assertEquals(2, month.exitCount)
        assertEquals(2, month.activeDays)
        // Week of Mon 5 Jan totals both slices.
        val week = month.weeks.first { it.dates.contains(LocalDate.of(2026, 1, 5)) }
        assertMoney("100", week.netPnl)
        assertEquals(1, week.tradeCount)
    }

    @Test
    fun `still-open trade contributes its closed slices`() {
        val month = PnlCalendarCalculator.calculateMonth(
            trades = listOf(
                trade(
                    status = TradeStatus.OPEN,
                    executions = listOf(
                        entry("100", "10", at = "2026-01-05T14:00:00Z"),
                        exit("110", "4", at = "2026-01-05T20:00:00Z"),
                    ),
                ),
            ),
            startingBalance = bd("10000"),
            month = YearMonth.of(2026, 1),
            zone = utc,
        )
        assertMoney("40", dayMoney(month, LocalDate.of(2026, 1, 5)))
        assertEquals(1, month.tradeCount)
    }

    @Test
    fun `day slices are ordered by exit time for the intraday line`() {
        val month = PnlCalendarCalculator.calculateMonth(
            trades = listOf(
                trade(
                    executions = listOf(
                        entry("100", "10", at = "2026-01-05T09:00:00Z"),
                        exit("112", "5", at = "2026-01-05T15:00:00Z"),
                        exit("108", "5", at = "2026-01-05T11:00:00Z"),
                    ),
                ),
            ),
            startingBalance = bd("10000"),
            month = YearMonth.of(2026, 1),
            zone = utc,
        )
        val slices = month.days.getValue(LocalDate.of(2026, 1, 5)).slices
        assertEquals(2, slices.size)
        assertTrue(slices[0].executedAt.isBefore(slices[1].executedAt))
        assertMoney("40", slices[0].netPnl) // (108-100)*5, earlier exit first
        assertMoney("60", slices[1].netPnl) // (112-100)*5
    }

    // ---------- midnight / time-zone boundaries ----------

    @Test
    fun `exit at exactly midnight belongs to the new day in UTC`() {
        val trades = listOf(
            trade(
                executions = listOf(
                    entry("100", "10", at = "2026-01-05T14:00:00Z"),
                    exit("110", "10", at = "2026-01-06T00:00:00Z"),
                ),
            ),
        )
        val month = PnlCalendarCalculator.calculateMonth(
            trades = trades,
            startingBalance = bd("10000"),
            month = YearMonth.of(2026, 1),
            zone = utc,
        )
        assertTrue(month.days.containsKey(LocalDate.of(2026, 1, 6)))
        assertTrue(!month.days.containsKey(LocalDate.of(2026, 1, 5)))
    }

    @Test
    fun `same instant falls on different days in different zones`() {
        val trades = listOf(
            trade(
                executions = listOf(
                    entry("100", "10", at = "2026-01-05T14:00:00Z"),
                    exit("110", "10", at = "2026-01-06T00:00:00Z"),
                ),
            ),
        )
        // 00:00 UTC = 19:00 previous day in New York -> attributed to Jan 5 there.
        val newYork = PnlCalendarCalculator.calculateMonth(
            trades = trades,
            startingBalance = bd("10000"),
            month = YearMonth.of(2026, 1),
            zone = ZoneId.of("America/New_York"),
        )
        assertTrue(newYork.days.containsKey(LocalDate.of(2026, 1, 5)))
        assertTrue(!newYork.days.containsKey(LocalDate.of(2026, 1, 6)))

        // 23:59:59 UTC is already Jan 6 in Auckland (UTC+13 in January).
        val auckland = PnlCalendarCalculator.calculateMonth(
            trades = listOf(
                trade(
                    executions = listOf(
                        entry("100", "10", at = "2026-01-05T14:00:00Z"),
                        exit("110", "10", at = "2026-01-05T23:59:59Z"),
                    ),
                ),
            ),
            startingBalance = bd("10000"),
            month = YearMonth.of(2026, 1),
            zone = ZoneId.of("Pacific/Auckland"),
        )
        assertTrue(auckland.days.containsKey(LocalDate.of(2026, 1, 6)))
    }

    // ---------- R and percent views ----------

    @Test
    fun `slice R is slice net over initial risk`() {
        // Risk = |100 - 95| * 10 = 50; net 100 -> +2R.
        val month = PnlCalendarCalculator.calculateMonth(
            trades = listOf(
                trade(
                    stop = "95",
                    executions = listOf(
                        entry("100", "10", at = "2026-01-05T14:00:00Z"),
                        exit("110", "10", at = "2026-01-05T20:00:00Z"),
                    ),
                ),
            ),
            startingBalance = bd("10000"),
            month = YearMonth.of(2026, 1),
            zone = utc,
        )
        val day = month.days.getValue(LocalDate.of(2026, 1, 5))
        assertEquals(0, bd("2").compareTo(day.netR))
        assertEquals(0, bd("2").compareTo(month.monthNetR))
        assertTrue(!day.hasUndefinedR)
    }

    @Test
    fun `trade without stop has null R but real money`() {
        val month = PnlCalendarCalculator.calculateMonth(
            trades = listOf(
                trade(
                    executions = listOf(
                        entry("100", "10", at = "2026-01-05T14:00:00Z"),
                        exit("110", "10", at = "2026-01-05T20:00:00Z"),
                    ),
                ),
            ),
            startingBalance = bd("10000"),
            month = YearMonth.of(2026, 1),
            zone = utc,
        )
        val day = month.days.getValue(LocalDate.of(2026, 1, 5))
        assertMoney("100", day.netPnl)
        assertNull(day.netR)
        assertTrue(day.hasUndefinedR)
        assertNull(month.monthNetR)
    }

    @Test
    fun `percent is relative to balance at start of day`() {
        val trades = listOf(
            trade(
                id = 1,
                executions = listOf(
                    entry("100", "10", at = "2025-12-30T14:00:00Z"),
                    exit("200", "10", at = "2025-12-30T20:00:00Z"), // +1000 in December
                ),
            ),
            trade(
                id = 2,
                executions = listOf(
                    entry("100", "10", at = "2026-01-05T14:00:00Z"),
                    exit("111", "10", at = "2026-01-05T20:00:00Z"), // +110 on Jan 5
                ),
            ),
        )
        val january = PnlCalendarCalculator.calculateMonth(
            trades = trades,
            startingBalance = bd("10000"),
            month = YearMonth.of(2026, 1),
            zone = utc,
        )
        val day = january.days.getValue(LocalDate.of(2026, 1, 5))
        // Day-start balance = 10000 + 1000 (December) = 11000; 110 / 11000 = 1.00%.
        assertMoney("11000", day.dayStartBalance)
        assertEquals(0, bd("1.00").compareTo(day.percentOfDayStartBalance))
        assertMoney("11000", january.balanceAtMonthStart)
        assertEquals(0, bd("1.00").compareTo(january.monthPercent))

        val december = PnlCalendarCalculator.calculateMonth(
            trades = trades,
            startingBalance = bd("10000"),
            month = YearMonth.of(2025, 12),
            zone = utc,
        )
        assertEquals(0, bd("10.00").compareTo(december.monthPercent))
    }

    @Test
    fun `percent is null when start balance is not positive`() {
        val month = PnlCalendarCalculator.calculateMonth(
            trades = listOf(
                trade(
                    executions = listOf(
                        entry("100", "10", at = "2026-01-05T14:00:00Z"),
                        exit("110", "10", at = "2026-01-05T20:00:00Z"),
                    ),
                ),
            ),
            startingBalance = bd("0"),
            month = YearMonth.of(2026, 1),
            zone = utc,
        )
        assertNull(month.days.getValue(LocalDate.of(2026, 1, 5)).percentOfDayStartBalance)
        assertNull(month.monthPercent)
    }

    // ---------- summary stats ----------

    @Test
    fun `best worst and day win rate across the month`() {
        fun winner(id: Long, day: String, exitPrice: String) = trade(
            id = id,
            executions = listOf(
                entry("100", "10", at = "${day}T14:00:00Z"),
                exit(exitPrice, "10", at = "${day}T20:00:00Z"),
            ),
        )
        val month = PnlCalendarCalculator.calculateMonth(
            trades = listOf(
                winner(1, "2026-01-05", "130"), // +300
                winner(2, "2026-01-06", "90"), // -100
                winner(3, "2026-01-07", "120"), // +200
            ),
            startingBalance = bd("10000"),
            month = YearMonth.of(2026, 1),
            zone = utc,
        )
        assertEquals(LocalDate.of(2026, 1, 5), month.bestDay?.date)
        assertMoney("300", month.bestDay?.netPnl)
        assertEquals(LocalDate.of(2026, 1, 6), month.worstDay?.date)
        assertMoney("-100", month.worstDay?.netPnl)
        assertEquals(0, bd("66.7").compareTo(month.dayWinRatePercent))
        assertMoney("400", month.monthNetPnl)
        assertMoney("300", month.maxAbsDayPnl)
        assertEquals(3, month.tradeCount)
    }

    // ---------- grid shapes: 4, 5, 6 week months and empty months ----------

    @Test
    fun `february 2021 spans exactly four Monday-start weeks`() {
        val month = PnlCalendarCalculator.calculateMonth(
            trades = emptyList(),
            startingBalance = bd("10000"),
            month = YearMonth.of(2021, 2),
            zone = utc,
        )
        assertEquals(4, month.weeks.size)
        assertEquals(LocalDate.of(2021, 2, 1), month.weeks.first().dates.first())
        assertEquals(LocalDate.of(2021, 2, 28), month.weeks.last().dates.last())
        assertTrue(month.weeks.all { week -> week.dates.size == 7 })
    }

    @Test
    fun `january 2022 spans six Monday-start weeks with leading blanks`() {
        val month = PnlCalendarCalculator.calculateMonth(
            trades = emptyList(),
            startingBalance = bd("10000"),
            month = YearMonth.of(2022, 1),
            zone = utc,
        )
        assertEquals(6, month.weeks.size)
        // Jan 1 2022 is a Saturday: Mon-Fri blanks, then Sat 1st, Sun 2nd.
        assertEquals(
            listOf(null, null, null, null, null, LocalDate.of(2022, 1, 1), LocalDate.of(2022, 1, 2)),
            month.weeks.first().dates,
        )
        assertEquals(LocalDate.of(2022, 1, 31), month.weeks.last().dates.first())
        assertNull(month.weeks.last().dates.last())
    }

    @Test
    fun `empty month is all zeros with a valid grid`() {
        val month = PnlCalendarCalculator.calculateMonth(
            trades = emptyList(),
            startingBalance = bd("10000"),
            month = YearMonth.of(2026, 2),
            zone = utc,
        )
        assertMoney("0", month.monthNetPnl)
        assertTrue(month.days.isEmpty())
        assertEquals(0, month.tradeCount)
        assertEquals(0, month.exitCount)
        assertEquals(0, month.activeDays)
        assertNull(month.dayWinRatePercent)
        assertNull(month.bestDay)
        assertNull(month.worstDay)
        assertNull(month.monthNetR)
        assertMoney("0", month.maxAbsDayPnl)
        // Feb 2026 starts on a Sunday and ends on a Saturday -> 5 rows.
        assertEquals(5, month.weeks.size)
        assertMoney("10000", month.balanceAtMonthStart)
        assertEquals(0, bd("0.00").compareTo(month.monthPercent))
    }

    @Test
    fun `exits in other months do not leak into this month`() {
        val month = PnlCalendarCalculator.calculateMonth(
            trades = listOf(
                trade(
                    executions = listOf(
                        entry("100", "10", at = "2026-01-31T14:00:00Z"),
                        exit("120", "10", at = "2026-02-01T01:00:00Z"),
                    ),
                ),
            ),
            startingBalance = bd("10000"),
            month = YearMonth.of(2026, 1),
            zone = utc,
        )
        assertTrue(month.days.isEmpty())
        assertMoney("0", month.monthNetPnl)
        // But the February slice still counts toward later start balances.
        val february = PnlCalendarCalculator.calculateMonth(
            trades = listOf(
                trade(
                    executions = listOf(
                        entry("100", "10", at = "2026-01-31T14:00:00Z"),
                        exit("120", "10", at = "2026-02-01T01:00:00Z"),
                    ),
                ),
            ),
            startingBalance = bd("10000"),
            month = YearMonth.of(2026, 2),
            zone = utc,
        )
        assertMoney("200", dayMoney(february, LocalDate.of(2026, 2, 1)))
        assertMoney("10000", february.days.getValue(LocalDate.of(2026, 2, 1)).dayStartBalance)
    }

    // ---------- formatters ----------

    @Test
    fun `compact money signs and abbreviates`() {
        assertEquals("+\$362", PnlCalendarFormat.compactMoney(bd("362"), "$"))
        assertEquals("−\$22", PnlCalendarFormat.compactMoney(bd("-22"), "$"))
        assertEquals("−\$1.3k", PnlCalendarFormat.compactMoney(bd("-1300"), "$"))
        assertEquals("+\$12.5k", PnlCalendarFormat.compactMoney(bd("12500"), "$"))
        assertEquals("+\$1k", PnlCalendarFormat.compactMoney(bd("1000"), "$"))
        assertEquals("+\$999", PnlCalendarFormat.compactMoney(bd("999"), "$"))
        assertEquals("+\$1k", PnlCalendarFormat.compactMoney(bd("999.6"), "$"))
        assertEquals("\$0", PnlCalendarFormat.compactMoney(bd("0"), "$"))
        assertEquals("+\$2.5M", PnlCalendarFormat.compactMoney(bd("2500000"), "$"))
    }

    @Test
    fun `full money groups thousands`() {
        assertEquals("+\$1,359.50", PnlCalendarFormat.fullMoney(bd("1359.5"), "$"))
        assertEquals("−\$1,300.00", PnlCalendarFormat.fullMoney(bd("-1300"), "$"))
        assertEquals("\$0.00", PnlCalendarFormat.fullMoney(bd("0"), "$"))
        assertEquals("+\$42.00", PnlCalendarFormat.fullMoney(bd("42"), "$"))
    }

    @Test
    fun `percent and R formatting`() {
        assertEquals("+2.4%", PnlCalendarFormat.percent(bd("2.44")))
        assertEquals("−0.8%", PnlCalendarFormat.percent(bd("-0.84")))
        assertEquals("+12%", PnlCalendarFormat.percent(bd("12.0")))
        assertEquals("0%", PnlCalendarFormat.percent(bd("0")))
        assertEquals("—", PnlCalendarFormat.percent(null))

        assertEquals("+1.25R", PnlCalendarFormat.rMultiple(bd("1.25")))
        assertEquals("−0.8R", PnlCalendarFormat.rMultiple(bd("-0.8")))
        assertEquals("+2R", PnlCalendarFormat.rMultiple(bd("2")))
        assertEquals("0R", PnlCalendarFormat.rMultiple(bd("0")))
        assertEquals("—", PnlCalendarFormat.rMultiple(null))
    }

    @Test
    fun `currency symbols resolve from codes`() {
        assertEquals("$", PnlCalendarFormat.currencySymbol("USD"))
        assertEquals("£", PnlCalendarFormat.currencySymbol("GBP"))
        assertTrue(PnlCalendarFormat.currencySymbol("XXX").startsWith("XXX"))
    }
}
