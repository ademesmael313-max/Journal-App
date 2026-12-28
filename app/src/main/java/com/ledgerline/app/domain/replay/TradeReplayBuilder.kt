package com.ledgerline.app.domain.replay

import com.ledgerline.app.data.local.entity.TradeDirection
import com.ledgerline.app.data.local.entity.TradeStatus
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One executed fill, pre-mapped from TradeExecutionEntity (timestamps kept). */
data class ReplayFillInput(
    val price: BigDecimal,
    val quantity: BigDecimal,
    val at: Instant,
)

/**
 * Everything the replay needs about one trade, precomputed by the repository
 * mapper (which reuses TradeCalculator via toMetrics() for P&L/R pieces).
 * Money is carried as raw BigDecimal; all formatting happens here so the
 * builder is pure and unit-testable.
 */
data class ReplayTradeInput(
    val tradeId: Long,
    val symbol: String,
    val direction: TradeDirection,
    val status: TradeStatus,
    val currency: String,
    val openTime: Instant? = null,
    val closeTime: Instant? = null,
    val setupName: String? = null,
    val plannedEntry: BigDecimal? = null,
    val initialStop: BigDecimal? = null,
    val target: BigDecimal? = null,
    val checklistMet: Int? = null,
    val checklistTotal: Int? = null,
    val failedRules: List<String> = emptyList(),
    val avgEntry: BigDecimal? = null,
    val totalEntryQty: BigDecimal = BigDecimal.ZERO,
    val entryFills: List<ReplayFillInput> = emptyList(),
    val exitFills: List<ReplayFillInput> = emptyList(),
    val emotion: String? = null,
    val mistakeTags: List<String> = emptyList(),
    val beforeScreenshotPath: String? = null,
    val duringScreenshotPath: String? = null,
    val afterScreenshotPath: String? = null,
    val netPnl: BigDecimal = BigDecimal.ZERO,
    val rMultiple: BigDecimal? = null,
    val notes: String = "",
    val voiceNotePath: String? = null,
    val nextTimeLine: String = "",
    val reviewedAt: Instant? = null,
)

enum class ReplayCardKind(val title: String) {
    PLAN("Plan"),
    ENTRY("Entry"),
    EXIT("Exit"),
    LESSON("Lesson"),
}

data class ReplayRow(
    val label: String,
    val value: String,
    /** Money amounts are hidden in exported card images. */
    val isMoney: Boolean = false,
    /** Privacy-safe variant for export (quantity/time only); null = omit row. */
    val exportValue: String? = null,
) {
    /** Value used by the shareable card image. */
    fun exportDisplayValue(): String? = if (isMoney) exportValue else value
}

data class ReplayCard(
    val kind: ReplayCardKind,
    val tradeId: Long,
    val symbol: String,
    val title: String,
    val rows: List<ReplayRow>,
    val screenshotPath: String? = null,
    val voiceNotePath: String? = null,
    val nextTimeLine: String = "",
    val reviewedAt: Instant? = null,
)

data class ReplayStory(
    val tradeId: Long,
    val symbol: String,
    val cards: List<ReplayCard>,
)

/**
 * Turns one closed trade into its replay story: Plan → Entry → Exit →
 * Lesson. Missing content is skipped row-by-row, and a card with no rows
 * and no screenshot is dropped entirely (Lesson always remains). Nothing
 * is invented: no stop means no R row, no screenshot means no image.
 */
object TradeReplayBuilder {

    private val dateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
    private val timeFormatter = DateTimeFormatter.ofPattern("MMM d · HH:mm", Locale.US)

    fun isReplayable(input: ReplayTradeInput): Boolean = input.status == TradeStatus.CLOSED

    fun buildStory(input: ReplayTradeInput, zone: ZoneId): ReplayStory? {
        if (!isReplayable(input)) return null
        val cards = listOfNotNull(
            planCard(input),
            entryCard(input, zone),
            exitCard(input, zone),
            lessonCard(input, zone),
        )
        return ReplayStory(tradeId = input.tradeId, symbol = input.symbol, cards = cards)
    }

    fun buildStories(inputs: List<ReplayTradeInput>, zone: ZoneId): List<ReplayStory> =
        inputs.mapNotNull { buildStory(it, zone) }

    /**
     * Closed, unreviewed trades whose close falls in the trailing 7 days,
     * oldest first (story order). Falls back to last exit, then open time.
     */
    fun unreviewedThisWeek(inputs: List<ReplayTradeInput>, now: Instant): List<ReplayTradeInput> {
        val windowStart = now.minus(Duration.ofDays(7))
        return inputs
            .filter { it.status == TradeStatus.CLOSED && it.reviewedAt == null }
            .mapNotNull { input ->
                val closeStamp = input.closeTime
                    ?: input.exitFills.maxOfOrNull { it.at }
                    ?: input.openTime
                    ?: return@mapNotNull null
                if (closeStamp.isBefore(windowStart) || closeStamp.isAfter(now)) {
                    null
                } else {
                    closeStamp to input
                }
            }
            .sortedBy { it.first }
            .map { it.second }
    }

    private fun planCard(input: ReplayTradeInput): ReplayCard? {
        val rows = mutableListOf<ReplayRow>()
        input.setupName?.takeIf { it.isNotBlank() }?.let { rows += ReplayRow("Setup", it) }
        val total = input.checklistTotal
        val met = input.checklistMet
        if (total != null && total > 0 && met != null) {
            rows += ReplayRow("Checklist", "$met/$total rules met")
        }
        if (input.failedRules.isNotEmpty()) {
            rows += ReplayRow("Missed rules", input.failedRules.joinToString(", "))
        }
        input.plannedEntry?.let { rows += ReplayRow("Planned entry", money(it), isMoney = true) }
        input.initialStop?.let { rows += ReplayRow("Stop", money(it), isMoney = true) }
        input.target?.let { rows += ReplayRow("Target", money(it), isMoney = true) }

        if (rows.isEmpty() && input.beforeScreenshotPath == null) return null
        return ReplayCard(
            kind = ReplayCardKind.PLAN,
            tradeId = input.tradeId,
            symbol = input.symbol,
            title = ReplayCardKind.PLAN.title,
            rows = rows,
            screenshotPath = input.beforeScreenshotPath,
        )
    }

    private fun entryCard(input: ReplayTradeInput, zone: ZoneId): ReplayCard? {
        val rows = mutableListOf<ReplayRow>()
        input.entryFills.forEachIndexed { index, fill ->
            rows += fillRow("Fill ${index + 1}", fill, zone)
        }
        input.avgEntry?.let { rows += ReplayRow("Average entry", money(it), isMoney = true) }
        val planned = input.plannedEntry
        val avg = input.avgEntry
        if (planned != null && avg != null) {
            rows += ReplayRow(
                label = "Difference from plan",
                value = signedMoney(avg.subtract(planned)),
                isMoney = true,
            )
        }
        if (input.totalEntryQty > BigDecimal.ZERO) {
            rows += ReplayRow("Position size", input.totalEntryQty.toPlainString())
        }
        input.emotion?.takeIf { it.isNotBlank() }?.let { rows += ReplayRow("Emotion", it) }

        if (rows.isEmpty() && input.duringScreenshotPath == null) return null
        return ReplayCard(
            kind = ReplayCardKind.ENTRY,
            tradeId = input.tradeId,
            symbol = input.symbol,
            title = ReplayCardKind.ENTRY.title,
            rows = rows,
            screenshotPath = input.duringScreenshotPath,
        )
    }

    private fun exitCard(input: ReplayTradeInput, zone: ZoneId): ReplayCard? {
        val rows = mutableListOf<ReplayRow>()
        input.exitFills.forEachIndexed { index, fill ->
            rows += fillRow("Fill ${index + 1}", fill, zone)
        }
        rows += ReplayRow("Net P&L", signedMoney(input.netPnl), isMoney = true)
        // R is not a money amount: it stays visible in exported card images.
        input.rMultiple?.let { r ->
            rows += ReplayRow("R multiple", formatR(r))
        }
        holdingTime(input)?.let { rows += ReplayRow("Holding time", it) }

        val hasContent = input.exitFills.isNotEmpty() || input.rMultiple != null
        if (!hasContent && input.afterScreenshotPath == null) return null
        return ReplayCard(
            kind = ReplayCardKind.EXIT,
            tradeId = input.tradeId,
            symbol = input.symbol,
            title = ReplayCardKind.EXIT.title,
            rows = rows,
            screenshotPath = input.afterScreenshotPath,
        )
    }

    private fun lessonCard(input: ReplayTradeInput, zone: ZoneId): ReplayCard {
        val rows = mutableListOf<ReplayRow>()
        if (input.mistakeTags.isNotEmpty()) {
            rows += ReplayRow("Mistake tags", input.mistakeTags.joinToString(", "))
        }
        if (input.notes.isNotBlank()) {
            rows += ReplayRow("Notes", input.notes)
        }
        input.reviewedAt?.let { reviewed ->
            rows += ReplayRow("Reviewed", reviewed.atZone(zone).format(dateFormatter))
        }
        return ReplayCard(
            kind = ReplayCardKind.LESSON,
            tradeId = input.tradeId,
            symbol = input.symbol,
            title = ReplayCardKind.LESSON.title,
            rows = rows,
            voiceNotePath = input.voiceNotePath,
            nextTimeLine = input.nextTimeLine,
            reviewedAt = input.reviewedAt,
        )
    }

    private fun fillRow(label: String, fill: ReplayFillInput, zone: ZoneId): ReplayRow {
        val time = fill.at.atZone(zone).format(timeFormatter)
        val qty = fill.quantity.toPlainString()
        return ReplayRow(
            label = label,
            value = "$qty @ ${money(fill.price)} · $time",
            isMoney = true,
            exportValue = "$qty · $time",
        )
    }

    private fun holdingTime(input: ReplayTradeInput): String? {
        val open = input.openTime ?: return null
        val close = input.closeTime ?: input.exitFills.maxOfOrNull { it.at } ?: return null
        val duration = Duration.between(open, close)
        if (duration.isNegative) return null
        val totalSeconds = duration.seconds
        val days = totalSeconds / 86_400
        val hours = (totalSeconds % 86_400) / 3_600
        val minutes = (totalSeconds % 3_600) / 60
        val seconds = totalSeconds % 60
        return when {
            days > 0 -> "${days}d ${hours}h"
            hours > 0 -> "${hours}h ${minutes}m"
            minutes > 0 -> "${minutes}m"
            else -> "${seconds}s"
        }
    }

    private fun money(value: BigDecimal): String = "$" + value.toPlainString()

    private fun signedMoney(value: BigDecimal): String {
        val scaled = value.setScale(2, RoundingMode.HALF_UP)
        return when {
            scaled > BigDecimal.ZERO -> "+$" + scaled.toPlainString()
            scaled < BigDecimal.ZERO -> "-$" + scaled.abs().toPlainString()
            else -> "$0.00"
        }
    }

    private fun formatR(r: BigDecimal): String {
        val scaled = r.setScale(2, RoundingMode.HALF_UP)
        val sign = if (scaled > BigDecimal.ZERO) "+" else ""
        return sign + scaled.toPlainString() + "R"
    }
}
