package com.ledgerline.app.domain.session

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.Instant

/** Plain per-trade input: entry instant plus the metrics the stats need. */
data class SessionTradeInput(
    val tradeId: Long,
    /** First ENTRY fill time (fallback: trade open time); null = cannot be tagged. */
    val entryInstant: Instant?,
    val netPnl: BigDecimal,
    val rMultiple: BigDecimal?,
)

/**
 * Aggregates for one session, one exact overlap set, or outside-hours trades
 * ([sessions] empty). A trade entered during an overlap contributes to
 * *every* session containing it, and also to its overlap row.
 */
data class SessionStatRow(
    val sessions: Set<SessionId>,
    val trades: Int,
    val wins: Int,
    /** Wins as % of trades, scale 1; null when there are no trades. */
    val winRatePercent: BigDecimal?,
    val netPnl: BigDecimal,
    /** Mean of defined R multiples, scale 4; null when no trade has a stop. */
    val averageR: BigDecimal?,
)

data class SessionStats(
    /** One row per configured session (present even with zero trades). */
    val perSession: Map<SessionId, SessionStatRow>,
    /** One row per exact overlapping set seen, largest first by trade count. */
    val overlaps: List<SessionStatRow>,
    /** Trades entered outside every session, or null when there are none. */
    val outsideHours: SessionStatRow?,
    /** Trades that could not be tagged at all (no entry instant). */
    val untaggedTrades: Int,
)

/**
 * Performance by market session. Pure BigDecimal math.
 *
 * Tagging rule: a trade belongs to every session open at its entry instant
 * (first ENTRY fill; trades entered in two overlapping sessions count in
 * both — stated in the UI). Callers must pass trades already restricted to
 * a single currency (e.g. the primary account), exactly like the calendar:
 * amounts are never blended across currencies.
 */
object SessionStatsCalculator {

    private val MC = MathContext.DECIMAL128

    fun calculate(
        trades: List<SessionTradeInput>,
        schedules: List<SessionSchedule>,
    ): SessionStats {
        val perSessionTrades = mutableMapOf<SessionId, MutableList<SessionTradeInput>>()
        schedules.forEach { perSessionTrades[it.id] = mutableListOf() }
        val overlapTrades = mutableMapOf<Set<SessionId>, MutableList<SessionTradeInput>>()
        val outside = mutableListOf<SessionTradeInput>()
        var untagged = 0

        trades.forEach { trade ->
            val entered = trade.entryInstant
            if (entered == null) {
                untagged++
                return@forEach
            }
            val open = SessionCalculator.sessionsOpenAt(schedules, entered)
            if (open.isEmpty()) {
                outside += trade
                return@forEach
            }
            open.forEach { sessionId -> perSessionTrades.getValue(sessionId) += trade }
            if (open.size >= 2) {
                overlapTrades.getOrPut(open.toSet()) { mutableListOf() } += trade
            }
        }

        return SessionStats(
            perSession = schedules.associate { schedule ->
                schedule.id to buildRow(setOf(schedule.id), perSessionTrades.getValue(schedule.id))
            },
            overlaps = overlapTrades.entries
                .map { (sessions, rows) -> buildRow(sessions, rows) }
                .sortedWith(compareByDescending<SessionStatRow> { it.trades }.thenBy { it.sessions.first().ordinal }),
            outsideHours = if (outside.isEmpty()) null else buildRow(emptySet(), outside),
            untaggedTrades = untagged,
        )
    }

    private fun buildRow(sessions: Set<SessionId>, rows: List<SessionTradeInput>): SessionStatRow {
        val wins = rows.count { it.netPnl > BigDecimal.ZERO }
        val definedR = rows.mapNotNull { it.rMultiple }
        return SessionStatRow(
            sessions = sessions,
            trades = rows.size,
            wins = wins,
            winRatePercent = if (rows.isEmpty()) {
                null
            } else {
                BigDecimal.valueOf(wins.toLong())
                    .multiply(BigDecimal.valueOf(100), MC)
                    .divide(BigDecimal.valueOf(rows.size.toLong()), MC)
                    .setScale(1, RoundingMode.HALF_UP)
            },
            netPnl = rows.fold(BigDecimal.ZERO) { acc, row -> acc.add(row.netPnl, MC) }
                .setScale(2, RoundingMode.HALF_UP),
            averageR = if (definedR.isEmpty()) {
                null
            } else {
                definedR.fold(BigDecimal.ZERO, BigDecimal::add)
                    .divide(BigDecimal.valueOf(definedR.size.toLong()), MC)
                    .setScale(4, RoundingMode.HALF_UP)
            },
        )
    }
}
