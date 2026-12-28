package com.ledgerline.app.domain.streak

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class RuleStreakCalculatorTest {

    private val utc: ZoneId = ZoneId.of("UTC")

    private fun trade(
        id: Long,
        open: String,
        close: String? = null,
        pnl: String = "10",
        rated: Boolean = true,
        hasSetup: Boolean = true,
        failedRules: List<String> = emptyList(),
        symbol: String = "AAPL",
    ): StreakTradeInput = StreakTradeInput(
        tradeId = id,
        symbol = symbol,
        openTime = Instant.parse(open),
        closeTime = close?.let { Instant.parse(it) },
        netPnl = BigDecimal(pnl),
        isClosed = close != null,
        ruleRated = rated,
        hasSetup = hasSetup,
        failedRules = failedRules,
    )

    private fun statusOn(result: RuleStreakResult, date: LocalDate): DayStatus =
        result.days.first { it.date == date }.status

    // 2026-09-01 is a Tuesday; we only care about relative day arithmetic.

    @Test
    fun `clean past day with review extends streak`() {
        val today = LocalDate.of(2026, 9, 3)
        val result = RuleStreakCalculator.calculate(
            trades = listOf(
                trade(1, "2026-09-01T10:00:00Z", "2026-09-01T11:00:00Z"),
                trade(2, "2026-09-02T10:00:00Z", "2026-09-02T11:00:00Z"),
            ),
            reviewDates = setOf(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 2)),
            dailyLossLimitAmount = null,
            zone = utc,
            today = today,
            windowStart = LocalDate.of(2026, 9, 1),
        )
        assertEquals(DayStatus.CLEAN, statusOn(result, LocalDate.of(2026, 9, 1)))
        assertEquals(DayStatus.CLEAN, statusOn(result, LocalDate.of(2026, 9, 2)))
        assertEquals(2, result.currentStreak)
        assertEquals(2, result.bestStreak)
    }

    @Test
    fun `days with no trades are neutral and preserve the streak`() {
        val result = RuleStreakCalculator.calculate(
            trades = listOf(
                trade(1, "2026-09-01T10:00:00Z", "2026-09-01T11:00:00Z"),
                trade(2, "2026-09-04T10:00:00Z", "2026-09-04T11:00:00Z"),
            ),
            reviewDates = setOf(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 4)),
            dailyLossLimitAmount = null,
            zone = utc,
            today = LocalDate.of(2026, 9, 5),
            windowStart = LocalDate.of(2026, 9, 1),
        )
        assertEquals(DayStatus.NEUTRAL, statusOn(result, LocalDate.of(2026, 9, 2)))
        assertEquals(DayStatus.NEUTRAL, statusOn(result, LocalDate.of(2026, 9, 3)))
        assertEquals(2, result.currentStreak)
    }

    @Test
    fun `past trading day without review is broken and resets streak`() {
        val result = RuleStreakCalculator.calculate(
            trades = listOf(
                trade(1, "2026-09-01T10:00:00Z", "2026-09-01T11:00:00Z"),
                trade(2, "2026-09-02T10:00:00Z", "2026-09-02T11:00:00Z"),
                trade(3, "2026-09-03T10:00:00Z", "2026-09-03T11:00:00Z"),
            ),
            reviewDates = setOf(LocalDate.of(2026, 9, 1)), // Sep 2 review missing
            dailyLossLimitAmount = null,
            zone = utc,
            today = LocalDate.of(2026, 9, 3),
            windowStart = LocalDate.of(2026, 9, 1),
        )
        val sep2 = result.days.first { it.date == LocalDate.of(2026, 9, 2) }
        assertEquals(DayStatus.BROKEN, sep2.status)
        assertEquals(listOf(DayFailure.MissingReview), sep2.failures)
        // Sep 3 is today without a review yet -> in progress, streak stays 0 after break.
        assertEquals(DayStatus.IN_PROGRESS, statusOn(result, LocalDate.of(2026, 9, 3)))
        assertEquals(0, result.currentStreak)
        assertEquals(1, result.bestStreak)
    }

    @Test
    fun `today without review is in progress and does not break streak`() {
        val result = RuleStreakCalculator.calculate(
            trades = listOf(
                trade(1, "2026-09-01T10:00:00Z", "2026-09-01T11:00:00Z"),
                trade(2, "2026-09-02T10:00:00Z", "2026-09-02T11:00:00Z"),
            ),
            reviewDates = setOf(LocalDate.of(2026, 9, 1)),
            dailyLossLimitAmount = null,
            zone = utc,
            today = LocalDate.of(2026, 9, 2),
            windowStart = LocalDate.of(2026, 9, 1),
        )
        assertEquals(DayStatus.IN_PROGRESS, result.todayStatus)
        assertEquals(1, result.currentStreak)
    }

    @Test
    fun `today settles to clean once review is saved`() {
        val trades = listOf(
            trade(1, "2026-09-02T10:00:00Z", "2026-09-02T11:00:00Z", pnl = "-30"),
        )
        val before = RuleStreakCalculator.calculate(
            trades, emptySet(), null, utc, LocalDate.of(2026, 9, 2), LocalDate.of(2026, 9, 2),
        )
        val after = RuleStreakCalculator.calculate(
            trades, setOf(LocalDate.of(2026, 9, 2)), null, utc,
            LocalDate.of(2026, 9, 2), LocalDate.of(2026, 9, 2),
        )
        assertEquals(DayStatus.IN_PROGRESS, before.todayStatus)
        // A losing day with every rule followed is a success.
        assertEquals(DayStatus.CLEAN, after.todayStatus)
        assertEquals(1, after.currentStreak)
    }

    @Test
    fun `trade with no setup breaks the day`() {
        val result = RuleStreakCalculator.calculate(
            trades = listOf(
                trade(7, "2026-09-01T10:00:00Z", "2026-09-01T11:00:00Z", hasSetup = false, symbol = "TSLA"),
            ),
            reviewDates = setOf(LocalDate.of(2026, 9, 1)),
            dailyLossLimitAmount = null,
            zone = utc,
            today = LocalDate.of(2026, 9, 1),
            windowStart = LocalDate.of(2026, 9, 1),
        )
        val day = result.days.first()
        assertEquals(DayStatus.BROKEN, day.status)
        assertEquals(listOf(DayFailure.NoSetup(7, "TSLA")), day.failures)
    }

    @Test
    fun `failed rule breaks day and names the trade and rule`() {
        val result = RuleStreakCalculator.calculate(
            trades = listOf(
                trade(
                    3, "2026-09-01T10:00:00Z", "2026-09-01T11:00:00Z",
                    failedRules = listOf("Waited for pullback"), symbol = "NVDA",
                ),
            ),
            reviewDates = setOf(LocalDate.of(2026, 9, 1)),
            dailyLossLimitAmount = null,
            zone = utc,
            today = LocalDate.of(2026, 9, 1),
            windowStart = LocalDate.of(2026, 9, 1),
        )
        assertEquals(DayStatus.BROKEN, result.todayStatus)
        assertEquals(
            listOf(DayFailure.RuleFailed(3, "NVDA", "Waited for pullback")),
            result.days.first().failures,
        )
    }

    @Test
    fun `trade opened after loss limit was hit breaks the day`() {
        val trades = listOf(
            // Loses $150 by 11:00 -> limit of $100 hit at 11:00.
            trade(1, "2026-09-01T09:00:00Z", "2026-09-01T11:00:00Z", pnl = "-150"),
            // Opened after the hit -> violation even though its own rules were met.
            trade(2, "2026-09-01T12:00:00Z", null, symbol = "MSFT"),
            // Opened before the hit -> fine.
            trade(3, "2026-09-01T10:30:00Z", "2026-09-01T11:30:00Z", pnl = "20", symbol = "AMD"),
        )
        val result = RuleStreakCalculator.calculate(
            trades, setOf(LocalDate.of(2026, 9, 1)), BigDecimal("100"),
            utc, LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 1),
        )
        val day = result.days.first()
        assertEquals(DayStatus.BROKEN, day.status)
        assertEquals(
            listOf(DayFailure.OpenedAfterLossLimit(2, "MSFT")),
            day.failures,
        )
    }

    @Test
    fun `loss limit recovery does not excuse trades opened while limit was hit`() {
        val trades = listOf(
            trade(1, "2026-09-01T09:00:00Z", "2026-09-01T10:00:00Z", pnl = "-120"),
            trade(2, "2026-09-01T09:30:00Z", "2026-09-01T12:00:00Z", pnl = "200"),
            trade(3, "2026-09-01T13:00:00Z", null, symbol = "META"),
        )
        val result = RuleStreakCalculator.calculate(
            trades, setOf(LocalDate.of(2026, 9, 1)), BigDecimal("100"),
            utc, LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 1),
        )
        // Cumulative recovered to +80 by noon, but trade 3 still opened after the hit.
        assertEquals(
            listOf(DayFailure.OpenedAfterLossLimit(3, "META")),
            result.days.first().failures,
        )
    }

    @Test
    fun `disabled loss limit never produces limit failures`() {
        val trades = listOf(
            trade(1, "2026-09-01T09:00:00Z", "2026-09-01T10:00:00Z", pnl = "-500"),
            trade(2, "2026-09-01T11:00:00Z", null),
        )
        val result = RuleStreakCalculator.calculate(
            trades, setOf(LocalDate.of(2026, 9, 1)), null,
            utc, LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 1),
        )
        assertEquals(DayStatus.CLEAN, result.todayStatus)
        assertTrue(result.days.first().failures.none { it is DayFailure.OpenedAfterLossLimit })
    }

    @Test
    fun `legacy unrated trades are excluded as not rated`() {
        val result = RuleStreakCalculator.calculate(
            trades = listOf(
                trade(1, "2026-09-01T10:00:00Z", "2026-09-01T11:00:00Z", rated = false),
                trade(2, "2026-09-02T10:00:00Z", "2026-09-02T11:00:00Z"),
            ),
            reviewDates = setOf(LocalDate.of(2026, 9, 2)),
            dailyLossLimitAmount = null,
            zone = utc,
            today = LocalDate.of(2026, 9, 2),
            windowStart = LocalDate.of(2026, 9, 1),
        )
        assertEquals(DayStatus.NOT_RATED, statusOn(result, LocalDate.of(2026, 9, 1)))
        assertEquals(DayStatus.CLEAN, statusOn(result, LocalDate.of(2026, 9, 2)))
        assertEquals(1, result.currentStreak) // Not-rated day neither extends nor breaks.
    }

    @Test
    fun `editing an old trade re-rates it and can flip its day`() {
        val legacy = trade(
            1, "2026-09-01T10:00:00Z", "2026-09-01T11:00:00Z",
            rated = false, hasSetup = false,
        )
        val today = LocalDate.of(2026, 9, 2)

        val beforeEdit = RuleStreakCalculator.calculate(
            listOf(legacy), setOf(LocalDate.of(2026, 9, 1)), null,
            utc, today, LocalDate.of(2026, 9, 1),
        )
        assertEquals(DayStatus.NOT_RATED, statusOn(beforeEdit, LocalDate.of(2026, 9, 1)))

        // Same trade, same timestamps — re-saved from trade entry with snapshot
        // saying a rule was missed. History before the edit must not change
        // until the save happens; after it, the day is broken.
        val afterEdit = RuleStreakCalculator.calculate(
            listOf(legacy.copy(ruleRated = true, hasSetup = true, failedRules = listOf("Entry at intended price"))),
            setOf(LocalDate.of(2026, 9, 1)), null,
            utc, today, LocalDate.of(2026, 9, 1),
        )
        assertEquals(DayStatus.BROKEN, statusOn(afterEdit, LocalDate.of(2026, 9, 1)))
        assertEquals(0, afterEdit.currentStreak)
    }

    @Test
    fun `setup with zero rules plus review is a clean day`() {
        val result = RuleStreakCalculator.calculate(
            trades = listOf(trade(1, "2026-09-01T10:00:00Z", "2026-09-01T11:00:00Z")),
            reviewDates = setOf(LocalDate.of(2026, 9, 1)),
            dailyLossLimitAmount = null,
            zone = utc,
            today = LocalDate.of(2026, 9, 1),
            windowStart = LocalDate.of(2026, 9, 1),
        )
        assertEquals(DayStatus.CLEAN, result.todayStatus)
    }

    @Test
    fun `timezone determines which local day a trade belongs to`() {
        // 2026-09-01T23:30Z is already Sep 2 in Auckland (UTC+12/+13) and
        // still Sep 1 evening in New York (UTC-4).
        val lateUtc = trade(1, "2026-09-01T23:30:00Z", "2026-09-02T00:30:00Z")
        val trades = listOf(lateUtc)
        val windowStart = LocalDate.of(2026, 9, 1)
        val today = LocalDate.of(2026, 9, 2)

        val auckland = RuleStreakCalculator.calculate(
            trades, emptySet(), null, ZoneId.of("Pacific/Auckland"), today, windowStart,
        )
        assertEquals(DayStatus.NEUTRAL, statusOn(auckland, LocalDate.of(2026, 9, 1)))
        // Sep 2 is "today" there without a review -> in progress (trade attributed to Sep 2).
        assertEquals(DayStatus.IN_PROGRESS, statusOn(auckland, LocalDate.of(2026, 9, 2)))

        val newYork = RuleStreakCalculator.calculate(
            trades, emptySet(), null, ZoneId.of("America/New_York"), today, windowStart,
        )
        // Trade attributed to Sep 1 in New York: past trading day, no review -> broken.
        assertEquals(DayStatus.BROKEN, statusOn(newYork, LocalDate.of(2026, 9, 1)))
    }

    @Test
    fun `midnight boundary - trade opened just after midnight counts for new day`() {
        val result = RuleStreakCalculator.calculate(
            trades = listOf(
                trade(1, "2026-09-01T23:59:00Z", "2026-09-02T00:10:00Z"),
                trade(2, "2026-09-02T00:01:00Z", "2026-09-02T00:20:00Z"),
            ),
            reviewDates = setOf(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 2)),
            dailyLossLimitAmount = null,
            zone = utc,
            today = LocalDate.of(2026, 9, 2),
            windowStart = LocalDate.of(2026, 9, 1),
        )
        assertEquals(DayStatus.CLEAN, statusOn(result, LocalDate.of(2026, 9, 1)))
        assertEquals(DayStatus.CLEAN, statusOn(result, LocalDate.of(2026, 9, 2)))
        assertEquals(2, result.bestStreak)
    }

    @Test
    fun `most frequently broken rule is ranked by occurrences then trades`() {
        val trades = listOf(
            trade(1, "2026-09-01T10:00:00Z", "2026-09-01T11:00:00Z",
                failedRules = listOf("Wait for pullback", "Risk defined")),
            trade(2, "2026-09-01T12:00:00Z", "2026-09-01T13:00:00Z",
                failedRules = listOf("Wait for pullback")),
            trade(3, "2026-09-02T10:00:00Z", "2026-09-02T11:00:00Z",
                failedRules = listOf("Risk defined", "Waited for news")),
        )
        val result = RuleStreakCalculator.calculate(
            trades, setOf(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 2)), null,
            utc, LocalDate.of(2026, 9, 2), LocalDate.of(2026, 9, 1),
        )
        val top = result.mostBrokenRule
        // Both rules failed twice across two trades; ties break alphabetically
        // so the result is deterministic.
        assertEquals("Risk defined", top?.rule)
        assertEquals(2, top?.occurrences)
        assertEquals(2, top?.tradeCount)
    }

    @Test
    fun `best streak survives later broken days`() {
        val trades = (1..3).map { day ->
            trade(day.toLong(), "2026-09-0${day}T10:00:00Z", "2026-09-0${day}T11:00:00Z")
        } + trade(4, "2026-09-04T10:00:00Z", "2026-09-04T11:00:00Z", failedRules = listOf("No chase"))
        val result = RuleStreakCalculator.calculate(
            trades,
            reviewDates = setOf(
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 2),
                LocalDate.of(2026, 9, 3), LocalDate.of(2026, 9, 4),
            ),
            dailyLossLimitAmount = null,
            zone = utc,
            today = LocalDate.of(2026, 9, 4),
            windowStart = LocalDate.of(2026, 9, 1),
        )
        assertEquals(3, result.bestStreak)
        assertEquals(0, result.currentStreak)
    }

    @Test
    fun `today with failed rule stays in progress until review saved then broken`() {
        val trades = listOf(
            trade(1, "2026-09-01T10:00:00Z", "2026-09-01T11:00:00Z", failedRules = listOf("No chase")),
        )
        val today = LocalDate.of(2026, 9, 1)
        val inProgress = RuleStreakCalculator.calculate(
            trades, emptySet(), null, utc, today, today,
        )
        val settled = RuleStreakCalculator.calculate(
            trades, setOf(today), null, utc, today, today,
        )
        assertEquals(DayStatus.IN_PROGRESS, inProgress.todayStatus)
        assertEquals(DayStatus.BROKEN, settled.todayStatus)
    }
}
