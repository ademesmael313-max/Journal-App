package com.ledgerline.app.domain.streak

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Pure-Kotlin Rule Streaks engine. No Android/UI dependencies so it can be
 * unit-tested on the JVM with explicit zones and fixed "today" values.
 *
 * Rules (reward discipline, not profit):
 * - A trading day is CLEAN when every rated trade opened that day met all of
 *   its setup's rules, the daily loss limit was respected (no new trade opened
 *   after cumulative realized P&L first reached the limit), and the daily
 *   review was completed.
 * - A rated trade with no setup, or with any failed rule, breaks the day.
 * - No trades opened that day -> NEUTRAL (neither extends nor breaks).
 * - Trades logged before this feature are NOT_RATED and excluded entirely.
 * - Today without a saved review -> IN_PROGRESS (does not break the streak
 *   yet, even if a rule already failed; the day settles once reviewed).
 * - A past trading day without a review -> BROKEN (missing review).
 */

enum class DayStatus {
    CLEAN,
    BROKEN,
    NEUTRAL,
    NOT_RATED,
    IN_PROGRESS,
}

/** One trade flattened to exactly what streak evaluation needs. */
data class StreakTradeInput(
    val tradeId: Long,
    val symbol: String,
    /** Null instants cannot be attributed to a day and are ignored. */
    val openTime: Instant?,
    val closeTime: Instant?,
    val netPnl: BigDecimal,
    val isClosed: Boolean,
    /** False for trades logged before Rule Streaks existed (until re-saved). */
    val ruleRated: Boolean,
    /** Snapshot taken when the trade was saved — editing a setup later does not rewrite this. */
    val hasSetup: Boolean,
    /** Rule texts (as of save time) the trader did not confirm. */
    val failedRules: List<String>,
)

/** A concrete reason a day broke — drives the day-detail UI. */
sealed interface DayFailure {
    data class NoSetup(val tradeId: Long, val symbol: String) : DayFailure
    data class RuleFailed(val tradeId: Long, val symbol: String, val rule: String) : DayFailure
    data class OpenedAfterLossLimit(val tradeId: Long, val symbol: String) : DayFailure
    data object MissingReview : DayFailure
}

data class DayEvaluation(
    val date: LocalDate,
    val status: DayStatus,
    val failures: List<DayFailure> = emptyList(),
    val ratedTradeCount: Int = 0,
)

data class BrokenRuleStat(
    val rule: String,
    val occurrences: Int,
    val tradeCount: Int,
)

data class RuleStreakResult(
    val currentStreak: Int,
    val bestStreak: Int,
    /** Chronological evaluations covering the whole range up to (and incl.) today. */
    val days: List<DayEvaluation>,
    val todayStatus: DayStatus,
    val mostBrokenRule: BrokenRuleStat?,
)

object RuleStreakCalculator {

    /** Streak lengths worth a one-time celebration. */
    val MILESTONES: List<Int> = listOf(5, 10, 20, 50)

    /**
     * @param trades every trade (rated and legacy), any order.
     * @param reviewDates dates with a saved daily review.
     * @param dailyLossLimitAmount currency amount (e.g. $200), or null/<=0 when disabled.
     * @param zone zone used for day attribution (opening day / closing day).
     * @param today "today" in [zone] — injected so tests are deterministic.
     * @param windowStart earliest date the caller wants evaluated (usually the
     *   visible calendar month). Streaks always consider full history back to
     *   the earliest activity, so month navigation never changes them.
     */
    fun calculate(
        trades: List<StreakTradeInput>,
        reviewDates: Set<LocalDate>,
        dailyLossLimitAmount: BigDecimal?,
        zone: ZoneId,
        today: LocalDate,
        windowStart: LocalDate,
    ): RuleStreakResult {
        val byOpenDate: Map<LocalDate, List<StreakTradeInput>> =
            trades.filter { it.openTime != null }
                .groupBy { it.openTime!!.atZone(zone).toLocalDate() }

        // First instant each day's cumulative realized P&L reached the limit.
        val lossHitByDate: Map<LocalDate, Instant> =
            firstLossLimitHitByDate(trades, dailyLossLimitAmount, zone)

        val earliestActivity = listOfNotNull(
            byOpenDate.keys.minOrNull(),
            reviewDates.minOrNull(),
        ).minOrNull()
        val rangeStart = listOfNotNull(windowStart, earliestActivity).minOrNull() ?: today
        val rangeEnd = maxOf(today, rangeStart)

        val evaluations = mutableListOf<DayEvaluation>()
        var date = rangeStart
        while (!date.isAfter(rangeEnd)) {
            evaluations.add(evaluateDay(date, byOpenDate[date].orEmpty(), lossHitByDate[date], reviewDates, today))
            date = date.plusDays(1)
        }

        var current = 0
        var best = 0
        evaluations.forEach { day ->
            when (day.status) {
                DayStatus.CLEAN -> {
                    current++
                    if (current > best) best = current
                }
                DayStatus.BROKEN -> current = 0
                // NEUTRAL / NOT_RATED / IN_PROGRESS: neither extend nor break.
                else -> Unit
            }
        }

        val ruleFailures = evaluations.flatMap { it.failures }
            .filterIsInstance<DayFailure.RuleFailed>()
        val mostBrokenRule = ruleFailures
            .groupBy { it.rule }
            .map { (rule, failures) ->
                BrokenRuleStat(
                    rule = rule,
                    occurrences = failures.size,
                    tradeCount = failures.map { it.tradeId }.distinct().size,
                )
            }
            .sortedWith(
                compareByDescending<BrokenRuleStat> { it.occurrences }
                    .thenByDescending { it.tradeCount }
                    .thenBy { it.rule },
            )
            .firstOrNull()

        val todayStatus = evaluations.lastOrNull { it.date == today }?.status
            ?: DayStatus.IN_PROGRESS

        return RuleStreakResult(
            currentStreak = current,
            bestStreak = best,
            days = evaluations,
            todayStatus = todayStatus,
            mostBrokenRule = mostBrokenRule,
        )
    }

    private fun evaluateDay(
        date: LocalDate,
        dayTrades: List<StreakTradeInput>,
        lossHitInstant: Instant?,
        reviewDates: Set<LocalDate>,
        today: LocalDate,
    ): DayEvaluation {
        val isToday = date == today
        val reviewDone = date in reviewDates
        val ordered = dayTrades.sortedWith(
            compareBy<StreakTradeInput> { it.openTime }.thenBy { it.tradeId },
        )
        val rated = ordered.filter { it.ruleRated }

        // Rule-based failures come from the saved snapshots only.
        val failures = mutableListOf<DayFailure>()
        rated.forEach { trade ->
            if (!trade.hasSetup) {
                failures.add(DayFailure.NoSetup(trade.tradeId, trade.symbol))
            }
            trade.failedRules.forEach { rule ->
                failures.add(DayFailure.RuleFailed(trade.tradeId, trade.symbol, rule))
            }
        }
        // Loss limit: any trade (rated or legacy) opened after the hit instant.
        if (lossHitInstant != null) {
            ordered.filter { trade ->
                val open = trade.openTime
                open != null && open.isAfter(lossHitInstant)
            }.forEach { trade ->
                failures.add(DayFailure.OpenedAfterLossLimit(trade.tradeId, trade.symbol))
            }
        }

        val status = when {
            ordered.isEmpty() -> if (isToday) DayStatus.IN_PROGRESS else DayStatus.NEUTRAL
            rated.isEmpty() -> DayStatus.NOT_RATED
            failures.isNotEmpty() -> when {
                isToday && !reviewDone -> DayStatus.IN_PROGRESS
                else -> DayStatus.BROKEN
            }
            !reviewDone -> when {
                isToday -> DayStatus.IN_PROGRESS
                else -> {
                    failures.add(DayFailure.MissingReview)
                    DayStatus.BROKEN
                }
            }
            else -> DayStatus.CLEAN
        }

        return DayEvaluation(
            date = date,
            status = status,
            failures = failures,
            ratedTradeCount = rated.size,
        )
    }

    /**
     * For each day, the first instant cumulative realized P&L (closes grouped
     * by their zone-local close date, in chronological order) reached
     * `-dailyLossLimitAmount`. All closed trades count toward realized P&L,
     * including legacy ones — the limit is about money, not ratings.
     */
    private fun firstLossLimitHitByDate(
        trades: List<StreakTradeInput>,
        dailyLossLimitAmount: BigDecimal?,
        zone: ZoneId,
    ): Map<LocalDate, Instant> {
        if (dailyLossLimitAmount == null || dailyLossLimitAmount <= BigDecimal.ZERO) {
            return emptyMap()
        }
        val threshold = dailyLossLimitAmount.negate()
        val closesByDate = trades
            .filter { it.isClosed && it.closeTime != null }
            .groupBy { it.closeTime!!.atZone(zone).toLocalDate() }

        val hits = mutableMapOf<LocalDate, Instant>()
        closesByDate.forEach { (date, dayCloses) ->
            var cumulative = BigDecimal.ZERO
            dayCloses.sortedBy { it.closeTime }
                .forEach { trade ->
                    cumulative = cumulative.add(trade.netPnl)
                    if (cumulative <= threshold && !hits.containsKey(date)) {
                        hits[date] = trade.closeTime!!
                    }
                }
        }
        return hits
    }
}
