package com.ledgerline.app.domain.calc

import com.ledgerline.app.data.local.entity.ExecutionType
import com.ledgerline.app.data.local.entity.TradeDirection
import java.math.BigDecimal

data class ExecutionInput(
    val type: ExecutionType,
    val price: BigDecimal,
    val quantity: BigDecimal,
    val fee: BigDecimal = BigDecimal.ZERO,
)

data class TradeCalcInput(
    val direction: TradeDirection,
    val executions: List<ExecutionInput>,
    val initialStop: BigDecimal? = null,
    val contractMultiplier: BigDecimal = BigDecimal.ONE,
    val conversionRate: BigDecimal = BigDecimal.ONE,
    val tradeFees: BigDecimal = BigDecimal.ZERO,
)

data class TradeMetrics(
    val avgEntry: BigDecimal?,
    val avgExit: BigDecimal?,
    val totalEntryQty: BigDecimal,
    val totalExitQty: BigDecimal,
    val closedQty: BigDecimal,
    val totalFees: BigDecimal,
    val grossPnl: BigDecimal,
    val netPnl: BigDecimal,
    val initialRisk: BigDecimal?,
    val rMultiple: BigDecimal?,
) {
    /** Formatted R multiple string; displays "—" when there is no stop / initial risk. */
    fun formatRMultiple(): String {
        val r = rMultiple ?: return "—"
        val scaled = r.setScale(2, java.math.RoundingMode.HALF_UP)
        val sign = if (scaled > BigDecimal.ZERO) "+" else ""
        return "${sign}${scaled.toPlainString()}R"
    }
}

data class ClosedTradeSummary(
    val netPnl: BigDecimal,
    val rMultiple: BigDecimal?,
)

data class PortfolioStats(
    val totalTrades: Int,
    val wins: Int,
    val losses: Int,
    val breakevens: Int,
    val winRate: BigDecimal,
    val profitFactor: BigDecimal?,
    val expectancyR: BigDecimal?,
    val totalNetPnl: BigDecimal,
    val grossProfit: BigDecimal,
    val grossLoss: BigDecimal,
    val averageWin: BigDecimal?,
    val averageLoss: BigDecimal?,
    val maxDrawdown: BigDecimal,
    val maxDrawdownPercent: BigDecimal?,
    val longestWinStreak: Int,
    val longestLossStreak: Int,
    val currentWinStreak: Int,
    val currentLossStreak: Int,
)
