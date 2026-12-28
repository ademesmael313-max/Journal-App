package com.ledgerline.app.domain.calc

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * Computes portfolio-level statistics using exact BigDecimal arithmetic.
 */
object StatsCalculator {
    private val MC = MathContext.DECIMAL128

    fun calculate(
        trades: List<ClosedTradeSummary>,
        startingBalance: BigDecimal = BigDecimal.ZERO,
    ): PortfolioStats {
        if (trades.isEmpty()) {
            return PortfolioStats(
                totalTrades = 0,
                wins = 0,
                losses = 0,
                breakevens = 0,
                winRate = BigDecimal.ZERO,
                profitFactor = null,
                expectancyR = null,
                totalNetPnl = BigDecimal.ZERO,
                grossProfit = BigDecimal.ZERO,
                grossLoss = BigDecimal.ZERO,
                averageWin = null,
                averageLoss = null,
                maxDrawdown = BigDecimal.ZERO,
                maxDrawdownPercent = null,
                longestWinStreak = 0,
                longestLossStreak = 0,
                currentWinStreak = 0,
                currentLossStreak = 0,
            )
        }

        var wins = 0
        var losses = 0
        var breakevens = 0
        var grossProfit = BigDecimal.ZERO
        var grossLoss = BigDecimal.ZERO
        var totalNetPnl = BigDecimal.ZERO

        var currentWinStreak = 0
        var currentLossStreak = 0
        var longestWinStreak = 0
        var longestLossStreak = 0

        var equity = startingBalance
        var peakEquity = startingBalance
        var maxDrawdown = BigDecimal.ZERO
        var maxDrawdownPercent: BigDecimal? = null

        val rValues = mutableListOf<BigDecimal>()

        for (trade in trades) {
            val pnl = trade.netPnl
            totalNetPnl = totalNetPnl.add(pnl, MC)
            trade.rMultiple?.let { rValues.add(it) }

            when {
                pnl.compareTo(BigDecimal.ZERO) > 0 -> {
                    wins++
                    grossProfit = grossProfit.add(pnl, MC)
                    currentWinStreak++
                    currentLossStreak = 0
                    if (currentWinStreak > longestWinStreak) longestWinStreak = currentWinStreak
                }
                pnl.compareTo(BigDecimal.ZERO) < 0 -> {
                    losses++
                    grossLoss = grossLoss.add(pnl.abs(MC), MC)
                    currentLossStreak++
                    currentWinStreak = 0
                    if (currentLossStreak > longestLossStreak) longestLossStreak = currentLossStreak
                }
                else -> {
                    breakevens++
                    currentWinStreak = 0
                    currentLossStreak = 0
                }
            }

            equity = equity.add(pnl, MC)
            if (equity > peakEquity) {
                peakEquity = equity
            }
            val drawdown = peakEquity.subtract(equity, MC)
            if (drawdown > maxDrawdown) {
                maxDrawdown = drawdown
                if (peakEquity.compareTo(BigDecimal.ZERO) > 0) {
                    maxDrawdownPercent = drawdown
                        .divide(peakEquity, MC)
                        .multiply(BigDecimal.valueOf(100), MC)
                        .setScale(2, RoundingMode.HALF_UP)
                }
            }
        }

        val winRate = BigDecimal.valueOf(wins.toLong())
            .divide(BigDecimal.valueOf(trades.size.toLong()), MC)
            .multiply(BigDecimal.valueOf(100), MC)
            .setScale(2, RoundingMode.HALF_UP)

        val profitFactor = if (grossLoss.compareTo(BigDecimal.ZERO) > 0) {
            grossProfit.divide(grossLoss, 2, RoundingMode.HALF_UP)
        } else {
            null
        }

        val expectancyR = if (rValues.isNotEmpty()) {
            val sumR = rValues.fold(BigDecimal.ZERO) { acc, r -> acc.add(r, MC) }
            sumR.divide(BigDecimal.valueOf(rValues.size.toLong()), 2, RoundingMode.HALF_UP)
        } else {
            null
        }

        val averageWin = if (wins > 0) {
            grossProfit.divide(BigDecimal.valueOf(wins.toLong()), 2, RoundingMode.HALF_UP)
        } else {
            null
        }

        val averageLoss = if (losses > 0) {
            grossLoss.negate().divide(BigDecimal.valueOf(losses.toLong()), 2, RoundingMode.HALF_UP)
        } else {
            null
        }

        return PortfolioStats(
            totalTrades = trades.size,
            wins = wins,
            losses = losses,
            breakevens = breakevens,
            winRate = winRate,
            profitFactor = profitFactor,
            expectancyR = expectancyR,
            totalNetPnl = totalNetPnl.setScale(2, RoundingMode.HALF_UP),
            grossProfit = grossProfit.setScale(2, RoundingMode.HALF_UP),
            grossLoss = grossLoss.setScale(2, RoundingMode.HALF_UP),
            averageWin = averageWin,
            averageLoss = averageLoss,
            maxDrawdown = maxDrawdown.setScale(2, RoundingMode.HALF_UP),
            maxDrawdownPercent = maxDrawdownPercent,
            longestWinStreak = longestWinStreak,
            longestLossStreak = longestLossStreak,
            currentWinStreak = currentWinStreak,
            currentLossStreak = currentLossStreak,
        )
    }
}
