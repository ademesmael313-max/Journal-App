package com.ledgerline.app.domain.calendar

import com.ledgerline.app.data.local.entity.ExecutionType
import com.ledgerline.app.data.local.entity.TradeDirection
import com.ledgerline.app.data.local.entity.TradeStatus
import com.ledgerline.app.domain.calc.ExecutionInput
import com.ledgerline.app.domain.calc.TradeCalcInput
import com.ledgerline.app.domain.calc.TradeCalculator
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Plain inputs mirroring JournalRepository's calendar mapper (same pattern as the widget inputs). */
data class CalendarExecutionInput(
    val type: ExecutionType,
    val price: BigDecimal,
    val quantity: BigDecimal,
    val fee: BigDecimal = BigDecimal.ZERO,
    val executedAt: Instant,
)

data class CalendarTradeInput(
    val tradeId: Long,
    val accountId: Long,
    val symbol: String,
    val direction: TradeDirection,
    val status: TradeStatus,
    val executions: List<CalendarExecutionInput> = emptyList(),
    val initialStop: BigDecimal? = null,
    val contractMultiplier: BigDecimal = BigDecimal.ONE,
    val conversionRate: BigDecimal = BigDecimal.ONE,
    val tradeFees: BigDecimal = BigDecimal.ZERO,
)

data class CalendarAccountInput(
    val id: Long,
    val name: String,
    val currency: String,
    val startingBalance: BigDecimal,
)

/** One EXIT execution valued on its own: the P&L slice realized by that fill. */
data class CalendarExitSlice(
    val tradeId: Long,
    val symbol: String,
    val direction: TradeDirection,
    val status: TradeStatus,
    val executedAt: Instant,
    val exitPrice: BigDecimal,
    val exitQuantity: BigDecimal,
    /** Net P&L of this fill in account currency (converted, fees prorated). */
    val netPnl: BigDecimal,
    /** Slice net over the trade's initial risk; null when no stop/risk defined. */
    val rMultiple: BigDecimal?,
)

data class CalendarDayResult(
    val date: LocalDate,
    /** Sum of the day's exit slices, scale 2. */
    val netPnl: BigDecimal,
    /** Sum of slice R values; null when no slice that day has a defined risk. */
    val netR: BigDecimal?,
    /** True when at least one slice lacked a stop, so [netR] is partial. */
    val hasUndefinedR: Boolean,
    val exitCount: Int,
    /** Distinct trades with an exit this day. */
    val tradeCount: Int,
    /** Per-trade day portions: wins/losses/breakevens by sign (sum to [tradeCount]). */
    val wins: Int,
    val losses: Int,
    val breakevens: Int,
    /** Account balance at 00:00 that day (starting + everything realized before). */
    val dayStartBalance: BigDecimal,
    /** [netPnl] as % of [dayStartBalance]; null when the start balance is not positive. */
    val percentOfDayStartBalance: BigDecimal?,
    /** The day's exit slices, oldest first — drives the intraday cumulative line. */
    val slices: List<CalendarExitSlice>,
)

data class CalendarWeek(
    val index: Int,
    /** Seven dates Monday..Sunday; null outside the month. */
    val dates: List<LocalDate?>,
    val netPnl: BigDecimal,
    val netR: BigDecimal?,
    /** Week net as % of the balance at the week's Monday 00:00; null when not positive. */
    val percentOfWeekStartBalance: BigDecimal?,
    val tradeCount: Int,
)

data class PnlCalendarMonth(
    val month: YearMonth,
    val weeks: List<CalendarWeek>,
    /** Only days with at least one exit. */
    val days: Map<LocalDate, CalendarDayResult>,
    val monthNetPnl: BigDecimal,
    /** Sum of defined day R values; null when no exit in the month has a defined risk. */
    val monthNetR: BigDecimal?,
    /** Balance at the 1st 00:00 (starting + everything realized before the month). */
    val balanceAtMonthStart: BigDecimal,
    /** [monthNetPnl] as % of [balanceAtMonthStart]; null when not positive. */
    val monthPercent: BigDecimal?,
    /** Distinct trades with an exit in the month (a partial spanning days counts once). */
    val tradeCount: Int,
    val exitCount: Int,
    /** Days with at least one exit. */
    val activeDays: Int,
    /** Winning days (net > 0) as % of active days, scale 1; null when no active days. */
    val dayWinRatePercent: BigDecimal?,
    val bestDay: CalendarDayResult?,
    val worstDay: CalendarDayResult?,
    /** Largest |day P&L| in the month (0 when none) — drives tint intensity. */
    val maxAbsDayPnl: BigDecimal,
)

/**
 * P&L calendar engine. Pure BigDecimal math, no Android dependencies.
 *
 * Attribution rule: every EXIT execution is valued as its own slice and
 * bucketed to the device-time-zone date of its timestamp, so partial exits
 * land on the day they closed — exactly like the home-screen widget engine.
 * Slice valuation reuses [TradeCalculator] gross P&L over all entries vs
 * that single exit; the exit's own fee counts in full and entry + trade-level
 * fees are prorated by the closed-quantity share, so slices across days sum
 * to the whole-trade net P&L.
 *
 * Callers must only pass trades whose amounts are already in one currency
 * (per-account, or all accounts sharing a currency): amounts are converted
 * per trade by its stored conversion rate, never blended raw.
 */
object PnlCalendarCalculator {

    private val MC = MathContext.DECIMAL128

    fun calculateMonth(
        trades: List<CalendarTradeInput>,
        startingBalance: BigDecimal,
        month: YearMonth,
        zone: ZoneId,
    ): PnlCalendarMonth {
        val slicesByDate = trades
            .flatMap { trade -> exitSlices(trade).map { slice -> slice.executedAt.atZone(zone).toLocalDate() to slice } }
            .groupBy({ it.first }, { it.second })

        // Running balance per date: realized-before-date prefix sums.
        fun realizedBefore(date: LocalDate): BigDecimal =
            slicesByDate.entries
                .filter { it.key < date }
                .fold(BigDecimal.ZERO) { acc, entry ->
                    entry.value.fold(acc) { total, slice -> total.add(slice.netPnl, MC) }
                }

        fun percentOf(pnl: BigDecimal, balanceAtStart: BigDecimal): BigDecimal? =
            if (balanceAtStart > BigDecimal.ZERO) {
                pnl.multiply(BigDecimal.valueOf(100), MC)
                    .divide(balanceAtStart, MC)
                    .setScale(2, RoundingMode.HALF_UP)
            } else {
                null
            }

        fun dayResult(date: LocalDate): CalendarDayResult {
            val slices = slicesByDate[date].orEmpty().sortedBy { it.executedAt }
            val netPnl = slices.fold(BigDecimal.ZERO) { total, slice -> total.add(slice.netPnl, MC) }
                .setScale(2, RoundingMode.HALF_UP)
            val definedR = slices.mapNotNull { it.rMultiple }
            val portionsByTrade = slices.groupBy { it.tradeId }
                .values
                .map { portions -> portions.fold(BigDecimal.ZERO) { total, slice -> total.add(slice.netPnl, MC) } }
            val startBalance = startingBalance.add(realizedBefore(date), MC)
            return CalendarDayResult(
                date = date,
                netPnl = netPnl,
                netR = if (definedR.isEmpty()) null else definedR.fold(BigDecimal.ZERO, BigDecimal::add),
                hasUndefinedR = slices.any { it.rMultiple == null },
                exitCount = slices.size,
                tradeCount = portionsByTrade.size,
                wins = portionsByTrade.count { it > BigDecimal.ZERO },
                losses = portionsByTrade.count { it < BigDecimal.ZERO },
                breakevens = portionsByTrade.count { it.compareTo(BigDecimal.ZERO) == 0 },
                dayStartBalance = startBalance,
                percentOfDayStartBalance = percentOf(netPnl, startBalance),
                slices = slices,
            )
        }

        val monthDays = slicesByDate.keys
            .filter { YearMonth.from(it) == month }
            .sorted()
            .associateWith { date -> dayResult(date) }

        val monthNetPnl = monthDays.values.fold(BigDecimal.ZERO) { acc, day -> acc.add(day.netPnl, MC) }
            .setScale(2, RoundingMode.HALF_UP)
        val definedMonthR = monthDays.values.mapNotNull { it.netR }
        val balanceAtMonthStart = startingBalance.add(realizedBefore(month.atDay(1)), MC)

        val firstOfMonth = month.atDay(1)
        val lastOfMonth = month.atEndOfMonth()
        val gridStart = firstOfMonth.minusDays((firstOfMonth.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong())
        val gridEnd = lastOfMonth.plusDays((DayOfWeek.SUNDAY.value - lastOfMonth.dayOfWeek.value).toLong())
        val allGridDates = generateSequence(gridStart) { it.plusDays(1) }
            .takeWhile { !it.isAfter(gridEnd) }
            .toList()

        val weeks = allGridDates.chunked(7).mapIndexed { index, weekDates ->
            val inMonth = weekDates.filter { YearMonth.from(it) == month }
            val weekDays = inMonth.mapNotNull { monthDays[it] }
            val weekNet = weekDays.fold(BigDecimal.ZERO) { acc, day -> acc.add(day.netPnl, MC) }
                .setScale(2, RoundingMode.HALF_UP)
            val definedWeekR = weekDays.mapNotNull { it.netR }
            val weekMonday = weekDates.first()
            val weekStartBalance = startingBalance.add(realizedBefore(weekMonday), MC)
            CalendarWeek(
                index = index,
                dates = weekDates.map { if (YearMonth.from(it) == month) it else null },
                netPnl = weekNet,
                netR = if (definedWeekR.isEmpty()) null else definedWeekR.fold(BigDecimal.ZERO, BigDecimal::add),
                percentOfWeekStartBalance = percentOf(weekNet, weekStartBalance),
                tradeCount = weekDays.flatMap { day -> day.slices.map { it.tradeId } }.toSet().size,
            )
        }

        val activeDays = monthDays.size
        val winningDays = monthDays.values.count { it.netPnl > BigDecimal.ZERO }
        return PnlCalendarMonth(
            month = month,
            weeks = weeks,
            days = monthDays,
            monthNetPnl = monthNetPnl,
            monthNetR = if (definedMonthR.isEmpty()) null else definedMonthR.fold(BigDecimal.ZERO, BigDecimal::add),
            balanceAtMonthStart = balanceAtMonthStart,
            monthPercent = percentOf(monthNetPnl, balanceAtMonthStart),
            tradeCount = monthDays.values.flatMap { day -> day.slices.map { it.tradeId } }.toSet().size,
            exitCount = monthDays.values.sumOf { it.exitCount },
            activeDays = activeDays,
            dayWinRatePercent = if (activeDays == 0) {
                null
            } else {
                BigDecimal.valueOf(winningDays.toLong())
                    .multiply(BigDecimal.valueOf(100), MC)
                    .divide(BigDecimal.valueOf(activeDays.toLong()), MC)
                    .setScale(1, RoundingMode.HALF_UP)
            },
            bestDay = monthDays.values.maxByOrNull { it.netPnl },
            worstDay = monthDays.values.minByOrNull { it.netPnl },
            maxAbsDayPnl = monthDays.values.fold(BigDecimal.ZERO) { acc, day ->
                acc.max(day.netPnl.abs(MC))
            },
        )
    }

    /** Values every EXIT execution of [trade] as its own slice (see class docs). */
    private fun exitSlices(trade: CalendarTradeInput): List<CalendarExitSlice> {
        val exits = trade.executions.filter { it.type == ExecutionType.EXIT }
        if (exits.isEmpty()) return emptyList()

        val entries = trade.executions.filter { it.type == ExecutionType.ENTRY }
        val entryQty = entries.fold(BigDecimal.ZERO) { acc, e -> acc.add(e.quantity, MC) }
        val entryFees = entries.fold(BigDecimal.ZERO) { acc, e -> acc.add(e.fee, MC) }
        val initialRisk = initialRisk(trade)

        return exits.map { exit ->
            val gross = TradeCalculator.calculate(
                TradeCalcInput(
                    direction = trade.direction,
                    executions = (entries + exit).map { execution ->
                        ExecutionInput(
                            type = execution.type,
                            price = execution.price,
                            quantity = execution.quantity,
                            fee = BigDecimal.ZERO,
                        )
                    },
                    initialStop = null,
                    contractMultiplier = trade.contractMultiplier,
                    conversionRate = trade.conversionRate,
                    tradeFees = BigDecimal.ZERO,
                ),
            ).grossPnl

            val ratio = if (entryQty > BigDecimal.ZERO) {
                exit.quantity.divide(entryQty, MC).coerceIn(BigDecimal.ZERO, BigDecimal.ONE)
            } else {
                BigDecimal.ZERO
            }
            val proratedFees = entryFees.add(trade.tradeFees, MC).multiply(ratio, MC)
            val net = gross.subtract(exit.fee.add(proratedFees, MC), MC)

            CalendarExitSlice(
                tradeId = trade.tradeId,
                symbol = trade.symbol,
                direction = trade.direction,
                status = trade.status,
                executedAt = exit.executedAt,
                exitPrice = exit.price,
                exitQuantity = exit.quantity,
                netPnl = net,
                rMultiple = if (initialRisk != null && initialRisk > BigDecimal.ZERO) {
                    net.divide(initialRisk, MC).setScale(4, RoundingMode.HALF_UP)
                } else {
                    null
                },
            )
        }
    }

    private fun initialRisk(trade: CalendarTradeInput): BigDecimal? {
        if (trade.initialStop == null) return null
        return TradeCalculator.calculate(
            TradeCalcInput(
                direction = trade.direction,
                executions = trade.executions.map { execution ->
                    ExecutionInput(
                        type = execution.type,
                        price = execution.price,
                        quantity = execution.quantity,
                        fee = BigDecimal.ZERO,
                    )
                },
                initialStop = trade.initialStop,
                contractMultiplier = trade.contractMultiplier,
                conversionRate = trade.conversionRate,
                tradeFees = BigDecimal.ZERO,
            ),
        ).initialRisk
    }
}
