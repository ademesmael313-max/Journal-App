package com.ledgerline.app.domain.missed

import com.ledgerline.app.data.local.entity.MissedOutcome
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * Hypothetical R for missed trades. Pure BigDecimal math, no Android deps.
 *
 * Only computed when entry, stop, and outcome allow it:
 * - HIT_TARGET: `|target − entry| / |entry − stop|` (works for long & short)
 * - HIT_STOP: exactly `−1R`
 * - NEITHER / UNKNOWN, missing prices, or a zero stop distance: `null`
 *   (callers display "—").
 *
 * Values are hypothetical and before costs — they must always be labelled
 * as such in the UI. Missed trades never feed real-trade statistics.
 */
object MissedTradeCalculator {

    private val MC = MathContext.DECIMAL128

    fun hypotheticalR(
        entry: BigDecimal?,
        stop: BigDecimal?,
        target: BigDecimal?,
        outcome: MissedOutcome,
    ): BigDecimal? {
        val entryPrice = entry ?: return null
        val stopPrice = stop ?: return null
        val riskDistance = entryPrice.subtract(stopPrice, MC).abs(MC)
        if (riskDistance.compareTo(BigDecimal.ZERO) == 0) return null

        return when (outcome) {
            MissedOutcome.HIT_TARGET -> {
                val targetPrice = target ?: return null
                targetPrice
                    .subtract(entryPrice, MC)
                    .abs(MC)
                    .divide(riskDistance, MC)
                    .setScale(2, RoundingMode.HALF_UP)
            }
            MissedOutcome.HIT_STOP -> BigDecimal.ONE.negate()
            MissedOutcome.NEITHER, MissedOutcome.UNKNOWN -> null
        }
    }

    /** "+2.00R" / "−1.00R" style label; "—" when hypothetical R is not computable. */
    fun formatR(rMultiple: BigDecimal?): String {
        val r = rMultiple ?: return "—"
        val scaled = r.setScale(2, RoundingMode.HALF_UP)
        val sign = if (scaled > BigDecimal.ZERO) "+" else ""
        return "${sign}${scaled.toPlainString()}R"
    }

    /** Totals side-by-side: winners the trader missed vs losers they avoided. */
    data class MissedOutcomeTotals(
        val winnersMissedCount: Int,
        val winnersMissedTotalR: BigDecimal,
        val losersAvoidedCount: Int,
        val losersAvoidedTotalR: BigDecimal,
    )

    fun summarize(rsByOutcome: List<Pair<MissedOutcome, BigDecimal?>>): MissedOutcomeTotals {
        var winnersCount = 0
        var winnersTotal = BigDecimal.ZERO
        var losersCount = 0
        var losersTotal = BigDecimal.ZERO
        rsByOutcome.forEach { (outcome, r) ->
            when (outcome) {
                MissedOutcome.HIT_TARGET -> {
                    winnersCount++
                    winnersTotal = winnersTotal.add(r ?: BigDecimal.ZERO, MC)
                }
                MissedOutcome.HIT_STOP -> {
                    losersCount++
                    losersTotal = losersTotal.add(r ?: BigDecimal.ZERO, MC)
                }
                else -> Unit
            }
        }
        return MissedOutcomeTotals(
            winnersMissedCount = winnersCount,
            winnersMissedTotalR = winnersTotal.setScale(2, RoundingMode.HALF_UP),
            losersAvoidedCount = losersCount,
            losersAvoidedTotalR = losersTotal.setScale(2, RoundingMode.HALF_UP),
        )
    }
}
