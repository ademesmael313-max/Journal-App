package com.ledgerline.app.domain.calc

import com.ledgerline.app.data.local.entity.ExecutionType
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * Pure, exact BigDecimal trade calculation engine.
 * Never uses Float or Double.
 *
 * Formulas:
 * - Net P&L = (avgExit - avgEntry) * closedQty * direction(+1/-1) * multiplier * conversionRate - fees
 * - Initial Risk = |avgEntry - initialStop| * totalEntryQty * multiplier * conversionRate
 * - R multiple = netPnl / initialRisk (null if no stop or risk is zero)
 */
object TradeCalculator {
    private val MC = MathContext.DECIMAL128

    fun calculate(input: TradeCalcInput): TradeMetrics {
        val entries = input.executions.filter { it.type == ExecutionType.ENTRY }
        val exits = input.executions.filter { it.type == ExecutionType.EXIT }

        val totalEntryQty = entries.fold(BigDecimal.ZERO) { acc, e -> acc.add(e.quantity, MC) }
        val totalExitQty = exits.fold(BigDecimal.ZERO) { acc, e -> acc.add(e.quantity, MC) }

        val avgEntry = weightedAveragePrice(entries)
        val avgExit = weightedAveragePrice(exits)

        val closedQty = totalEntryQty.min(totalExitQty)
        val executionFees = input.executions.fold(BigDecimal.ZERO) { acc, e -> acc.add(e.fee, MC) }
        val totalFees = input.tradeFees.add(executionFees, MC)

        val directionFactor = BigDecimal.valueOf(input.direction.sign.toLong())

        val grossPnl = if (
            avgEntry != null &&
            avgExit != null &&
            closedQty.compareTo(BigDecimal.ZERO) > 0
        ) {
            avgExit
                .subtract(avgEntry, MC)
                .multiply(closedQty, MC)
                .multiply(directionFactor, MC)
                .multiply(input.contractMultiplier, MC)
                .multiply(input.conversionRate, MC)
        } else {
            BigDecimal.ZERO
        }

        val netPnl = grossPnl.subtract(totalFees, MC)

        val initialRisk = if (
            avgEntry != null &&
            input.initialStop != null &&
            totalEntryQty.compareTo(BigDecimal.ZERO) > 0
        ) {
            avgEntry
                .subtract(input.initialStop, MC)
                .abs(MC)
                .multiply(totalEntryQty, MC)
                .multiply(input.contractMultiplier, MC)
                .multiply(input.conversionRate, MC)
        } else {
            null
        }

        val rMultiple = if (
            initialRisk != null &&
            initialRisk.compareTo(BigDecimal.ZERO) > 0
        ) {
            netPnl.divide(initialRisk, MC).setScale(4, RoundingMode.HALF_UP)
        } else {
            null
        }

        return TradeMetrics(
            avgEntry = avgEntry,
            avgExit = avgExit,
            totalEntryQty = totalEntryQty,
            totalExitQty = totalExitQty,
            closedQty = closedQty,
            totalFees = totalFees.setScale(2, RoundingMode.HALF_UP),
            grossPnl = grossPnl.setScale(2, RoundingMode.HALF_UP),
            netPnl = netPnl.setScale(2, RoundingMode.HALF_UP),
            initialRisk = initialRisk?.setScale(2, RoundingMode.HALF_UP),
            rMultiple = rMultiple,
        )
    }

    /**
     * Position size calculator:
     * riskAmount = balance * (riskPercent / 100)
     * riskPerUnit = |entry - stop| * contractMultiplier * conversionRate
     * size = riskAmount / riskPerUnit
     */
    fun calculatePositionSize(
        balance: BigDecimal,
        riskPercent: BigDecimal,
        entryPrice: BigDecimal,
        stopPrice: BigDecimal,
        contractMultiplier: BigDecimal = BigDecimal.ONE,
        conversionRate: BigDecimal = BigDecimal.ONE,
        scale: Int = 2,
    ): BigDecimal? {
        if (balance <= BigDecimal.ZERO || riskPercent <= BigDecimal.ZERO) return null
        val priceRisk = entryPrice.subtract(stopPrice, MC).abs(MC)
        if (priceRisk.compareTo(BigDecimal.ZERO) == 0) return null

        val riskAmount = balance.multiply(riskPercent, MC).divide(BigDecimal.valueOf(100), MC)
        val riskPerUnit = priceRisk
            .multiply(contractMultiplier, MC)
            .multiply(conversionRate, MC)
        if (riskPerUnit.compareTo(BigDecimal.ZERO) == 0) return null

        return riskAmount.divide(riskPerUnit, scale, RoundingMode.DOWN)
    }

    private fun weightedAveragePrice(executions: List<ExecutionInput>): BigDecimal? {
        val totalQty = executions.fold(BigDecimal.ZERO) { acc, e -> acc.add(e.quantity, MC) }
        if (totalQty.compareTo(BigDecimal.ZERO) <= 0) return null

        val weightedSum = executions.fold(BigDecimal.ZERO) { acc, e ->
            acc.add(e.price.multiply(e.quantity, MC), MC)
        }
        return weightedSum.divide(totalQty, MC)
    }
}
