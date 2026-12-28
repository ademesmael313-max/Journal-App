package com.ledgerline.app.domain.widget

import com.ledgerline.app.data.local.entity.ExecutionType
import com.ledgerline.app.data.local.entity.TradeDirection
import com.ledgerline.app.data.local.entity.TradeStatus
import com.ledgerline.app.domain.calc.ExecutionInput
import com.ledgerline.app.domain.calc.TradeCalcInput
import com.ledgerline.app.domain.calc.TradeCalculator
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Plain inputs mirroring JournalRepository's widget mapper (same pattern as streak inputs). */
data class WidgetExecutionInput(
    val type: ExecutionType,
    val price: BigDecimal,
    val quantity: BigDecimal,
    val fee: BigDecimal = BigDecimal.ZERO,
    val executedAt: Instant,
)

data class WidgetTradeInput(
    val direction: TradeDirection,
    val status: TradeStatus,
    val openTime: Instant? = null,
    val executions: List<WidgetExecutionInput> = emptyList(),
    val contractMultiplier: BigDecimal = BigDecimal.ONE,
    val conversionRate: BigDecimal = BigDecimal.ONE,
    val tradeFees: BigDecimal = BigDecimal.ZERO,
)

data class WidgetAccountInput(
    val id: Long,
    val name: String,
    val currency: String,
    val startingBalance: BigDecimal,
)

sealed interface WidgetTodayState {
    /** The account chosen for this widget no longer exists (or was never chosen). */
    data object AccountMissing : WidgetTodayState

    data class Content(
        val accountName: String,
        val currency: String,
        /** Null when amounts are hidden (privacy mode). */
        val todayNetPnl: BigDecimal?,
        val tradesToday: Int,
        val openTrades: Int,
        /** True when anything was opened or closed today (drives the empty state). */
        val hasActivityToday: Boolean,
        /** Null when no daily limit is set, or amounts are hidden. */
        val lossLimitAmount: BigDecimal?,
        /** remaining = limit − today net loss, never below zero. Null like above. */
        val remainingLimitAmount: BigDecimal?,
        /** 0..100, present even when amounts are hidden; null when no limit. */
        val remainingPercent: BigDecimal?,
        /** 0.., present even when amounts are hidden; null when no limit. */
        val usedPercent: BigDecimal?,
        val limitReached: Boolean,
        val hideAmounts: Boolean,
    ) : WidgetTodayState
}

/**
 * Today's trading state for the home-screen widget. Pure BigDecimal math.
 *
 * "Today" is the device time zone date of [now]. Today's realized P&L counts
 * EXIT executions dated today (including partial exits of still-open trades),
 * valued through the app's existing [TradeCalculator] gross P&L engine —
 * entry/trade fees are prorated by closed quantity so daily slices sum to
 * the whole-trade net P&L. The daily limit mirrors the Today screen meter:
 * percent of starting balance, null (hidden bar) when the percent is 0.
 * Profits never raise the remaining limit; remaining never goes below zero.
 * When [hideAmounts] is set, amounts are nulled out and only the limit
 * percentages are exposed for display.
 */
object WidgetTodayCalculator {

    private val MC = MathContext.DECIMAL128

    fun calculate(
        account: WidgetAccountInput?,
        tradesOfAccount: List<WidgetTradeInput>,
        dailyLossLimitPercent: BigDecimal,
        hideAmounts: Boolean,
        now: Instant,
        zone: ZoneId,
    ): WidgetTodayState {
        if (account == null) return WidgetTodayState.AccountMissing

        val today = now.atZone(zone).toLocalDate()

        var realizedToday = BigDecimal.ZERO
        var hasExitsToday = false
        tradesOfAccount.forEach { trade ->
            val exitsToday = trade.executions.filter { execution ->
                execution.type == ExecutionType.EXIT &&
                    execution.executedAt.atZone(zone).toLocalDate() == today
            }
            if (exitsToday.isNotEmpty()) hasExitsToday = true
            realizedToday = realizedToday.add(realizedToday(trade, exitsToday), MC)
        }
        realizedToday = realizedToday.setScale(2, RoundingMode.HALF_UP)

        val tradesToday = tradesOfAccount.count { trade ->
            openedOn(trade, zone) == today
        }
        val openTrades = tradesOfAccount.count { it.status == TradeStatus.OPEN }

        val limitAmount = if (dailyLossLimitPercent > BigDecimal.ZERO) {
            account.startingBalance
                .multiply(dailyLossLimitPercent, MC)
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                .takeIf { it > BigDecimal.ZERO }
        } else {
            null
        }

        val netLossToday = if (realizedToday < BigDecimal.ZERO) {
            realizedToday.abs(MC)
        } else {
            BigDecimal.ZERO
        }

        val remainingAmount = limitAmount?.let { limit ->
            limit.subtract(netLossToday, MC)
                .coerceAtLeast(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP)
        }
        val usedPercent = if (limitAmount != null) {
            netLossToday
                .multiply(BigDecimal.valueOf(100), MC)
                .divide(limitAmount, 1, RoundingMode.HALF_UP)
        } else {
            null
        }
        val remainingPercent = if (limitAmount != null && remainingAmount != null) {
            remainingAmount
                .multiply(BigDecimal.valueOf(100), MC)
                .divide(limitAmount, 1, RoundingMode.HALF_UP)
                .coerceIn(BigDecimal.ZERO, BigDecimal("100.0"))
        } else {
            null
        }
        val limitReached = limitAmount != null && netLossToday >= limitAmount

        return WidgetTodayState.Content(
            accountName = account.name,
            currency = account.currency,
            todayNetPnl = if (hideAmounts) null else realizedToday,
            tradesToday = tradesToday,
            openTrades = openTrades,
            hasActivityToday = hasExitsToday || tradesToday > 0,
            lossLimitAmount = if (hideAmounts) null else limitAmount,
            remainingLimitAmount = if (hideAmounts) null else remainingAmount,
            remainingPercent = remainingPercent,
            usedPercent = usedPercent,
            limitReached = limitReached,
            hideAmounts = hideAmounts,
        )
    }

    private fun openedOn(trade: WidgetTradeInput, zone: ZoneId): LocalDate? {
        val open = trade.openTime
        if (open != null) return open.atZone(zone).toLocalDate()
        return trade.executions.minOfOrNull { it.executedAt }?.atZone(zone)?.toLocalDate()
    }

    /**
     * Realized P&L from exits dated today for one trade. Gross comes from the
     * shared TradeCalculator (all entries vs today's exits); today's exit fees
     * count in full, entry and trade-level fees are prorated by the share of
     * position closed today so slices across days sum to the whole-trade net.
     */
    private fun realizedToday(
        trade: WidgetTradeInput,
        exitsToday: List<WidgetExecutionInput>,
    ): BigDecimal {
        if (exitsToday.isEmpty()) return BigDecimal.ZERO

        val entries = trade.executions.filter { it.type == ExecutionType.ENTRY }
        val metrics = TradeCalculator.calculate(
            TradeCalcInput(
                direction = trade.direction,
                executions = (entries + exitsToday).map { execution ->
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
        )
        val gross = metrics.grossPnl

        val exitQtyToday = exitsToday.fold(BigDecimal.ZERO) { acc, e -> acc.add(e.quantity, MC) }
        val entryQty = entries.fold(BigDecimal.ZERO) { acc, e -> acc.add(e.quantity, MC) }
        val exitFeesToday = exitsToday.fold(BigDecimal.ZERO) { acc, e -> acc.add(e.fee, MC) }
        val entryFees = entries.fold(BigDecimal.ZERO) { acc, e -> acc.add(e.fee, MC) }

        val ratio = if (entryQty > BigDecimal.ZERO) {
            exitQtyToday.divide(entryQty, MC).coerceIn(BigDecimal.ZERO, BigDecimal.ONE)
        } else {
            BigDecimal.ZERO
        }
        val proratedFees = entryFees.add(trade.tradeFees, MC).multiply(ratio, MC)
        return gross.subtract(exitFeesToday.add(proratedFees, MC), MC)
    }
}
