package com.ledgerline.app.domain.replay

import com.ledgerline.app.data.local.entity.TradeDirection
import com.ledgerline.app.data.local.entity.TradeStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId

class TradeReplayBuilderTest {

    private val zone: ZoneId = ZoneId.of("UTC")

    private fun bd(value: String) = BigDecimal(value)
    private fun ts(value: String) = Instant.parse(value)

    private fun baseInput(
        modify: ReplayTradeInput.() -> ReplayTradeInput = { this },
    ): ReplayTradeInput {
        val base = ReplayTradeInput(
            tradeId = 7L,
            symbol = "AAPL",
            direction = TradeDirection.LONG,
            status = TradeStatus.CLOSED,
            currency = "USD",
            openTime = ts("2026-03-02T09:30:00Z"),
            closeTime = ts("2026-03-02T11:45:00Z"),
            setupName = "Breakout",
            plannedEntry = bd("100"),
            initialStop = bd("95"),
            target = bd("115"),
            checklistMet = 3,
            checklistTotal = 4,
            failedRules = listOf("Waited for retest"),
            avgEntry = bd("102.5"),
            totalEntryQty = bd("10"),
            entryFills = listOf(
                ReplayFillInput(bd("102"), bd("6"), ts("2026-03-02T09:31:00Z")),
                ReplayFillInput(bd("104"), bd("4"), ts("2026-03-02T09:40:00Z")),
            ),
            exitFills = listOf(
                ReplayFillInput(bd("112"), bd("10"), ts("2026-03-02T11:45:00Z")),
            ),
            emotion = "Calm",
            mistakeTags = listOf("early entry"),
            beforeScreenshotPath = "/shots/before.jpg",
            duringScreenshotPath = "/shots/during.jpg",
            afterScreenshotPath = "/shots/after.jpg",
            netPnl = bd("95.00"),
            rMultiple = bd("1.90"),
            notes = "Patient until the break.",
            voiceNotePath = "/voice/note.m4a",
            nextTimeLine = "Wait for the retest",
            reviewedAt = null,
        )
        return base.modify()
    }

    private fun story(input: ReplayTradeInput): ReplayStory =
        TradeReplayBuilder.buildStory(input, zone)!!

    private fun ReplayStory.card(kind: ReplayCardKind): ReplayCard =
        cards.first { it.kind == kind }

    private fun ReplayCard.row(label: String): ReplayRow? = rows.firstOrNull { it.label == label }

    @Test
    fun `full story has all four cards with plan entry exit lesson content`() {
        val result = story(baseInput())

        assertEquals(
            listOf(ReplayCardKind.PLAN, ReplayCardKind.ENTRY, ReplayCardKind.EXIT, ReplayCardKind.LESSON),
            result.cards.map { it.kind },
        )

        val plan = result.card(ReplayCardKind.PLAN)
        assertEquals("Breakout", plan.row("Setup")?.value)
        assertEquals("3/4 rules met", plan.row("Checklist")?.value)
        assertEquals("Waited for retest", plan.row("Missed rules")?.value)
        assertEquals("$100", plan.row("Planned entry")?.value)
        assertEquals("$95", plan.row("Stop")?.value)
        assertEquals("$115", plan.row("Target")?.value)
        assertEquals("/shots/before.jpg", plan.screenshotPath)

        val entry = result.card(ReplayCardKind.ENTRY)
        assertEquals(2, entry.rows.count { it.label.startsWith("Fill") })
        assertEquals("+$2.50", entry.row("Difference from plan")?.value)
        assertEquals("10", entry.row("Position size")?.value)
        assertEquals("Calm", entry.row("Emotion")?.value)
        assertEquals("/shots/during.jpg", entry.screenshotPath)

        val exit = result.card(ReplayCardKind.EXIT)
        assertEquals("+$95.00", exit.row("Net P&L")?.value)
        assertEquals("+1.90R", exit.row("R multiple")?.value)
        assertEquals("2h 15m", exit.row("Holding time")?.value)
        assertEquals("/shots/after.jpg", exit.screenshotPath)

        val lesson = result.card(ReplayCardKind.LESSON)
        assertEquals("early entry", lesson.row("Mistake tags")?.value)
        assertEquals("Patient until the break.", lesson.row("Notes")?.value)
        assertEquals("/voice/note.m4a", lesson.voiceNotePath)
        assertEquals("Wait for the retest", lesson.nextTimeLine)
    }

    @Test
    fun `missing screenshots skip images but keep the cards`() {
        val input = baseInput {
            copy(beforeScreenshotPath = null, duringScreenshotPath = null, afterScreenshotPath = null)
        }
        val result = story(input)

        assertEquals(4, result.cards.size)
        result.cards.forEach { card -> assertNull(card.screenshotPath) }
        assertEquals("Breakout", result.card(ReplayCardKind.PLAN).row("Setup")?.value)
    }

    @Test
    fun `missing content skips rows and empty cards`() {
        val input = baseInput {
            copy(
                setupName = null,
                checklistMet = null,
                checklistTotal = null,
                failedRules = emptyList(),
                plannedEntry = null,
                initialStop = null,
                target = null,
                beforeScreenshotPath = null,
                emotion = null,
                duringScreenshotPath = null,
            )
        }
        val result = story(input)

        // Plan has nothing left -> dropped entirely. Entry keeps fills/averages.
        assertEquals(
            listOf(ReplayCardKind.ENTRY, ReplayCardKind.EXIT, ReplayCardKind.LESSON),
            result.cards.map { it.kind },
        )
        assertNull(result.card(ReplayCardKind.ENTRY).row("Emotion"))
        assertNull(result.card(ReplayCardKind.ENTRY).row("Difference from plan"))
    }

    @Test
    fun `no stop means no R row`() {
        val input = baseInput { copy(initialStop = null, rMultiple = null) }
        val exit = story(input).card(ReplayCardKind.EXIT)

        assertNull(exit.row("R multiple"))
        assertEquals("+$95.00", exit.row("Net P&L")?.value)
    }

    @Test
    fun `partial exits list every exit fill`() {
        val input = baseInput {
            copy(
                exitFills = listOf(
                    ReplayFillInput(bd("108"), bd("4"), ts("2026-03-02T10:30:00Z")),
                    ReplayFillInput(bd("112"), bd("6"), ts("2026-03-02T11:45:00Z")),
                ),
            )
        }
        val exit = story(input).card(ReplayCardKind.EXIT)

        val fills = exit.rows.filter { it.label.startsWith("Fill") }
        assertEquals(2, fills.size)
        assertTrue(fills[0].value.contains("4 @ $108"))
        assertTrue(fills[1].value.contains("6 @ $112"))
        // Holding time still spans open -> final close.
        assertEquals("2h 15m", exit.row("Holding time")?.value)
    }

    @Test
    fun `short trade difference from plan is signed raw average minus planned`() {
        val input = baseInput {
            copy(
                direction = TradeDirection.SHORT,
                plannedEntry = bd("100"),
                avgEntry = bd("97.5"),
                entryFills = listOf(ReplayFillInput(bd("97.5"), bd("10"), ts("2026-03-02T09:31:00Z"))),
            )
        }
        val entry = story(input).card(ReplayCardKind.ENTRY)

        assertEquals("-$2.50", entry.row("Difference from plan")?.value)
    }

    @Test
    fun `export hides money amounts but keeps R and quantities`() {
        val result = story(baseInput())
        val plan = result.card(ReplayCardKind.PLAN)
        val entry = result.card(ReplayCardKind.ENTRY)
        val exit = result.card(ReplayCardKind.EXIT)

        // Money rows without a privacy-safe variant disappear from export.
        assertNull(plan.row("Planned entry")?.exportDisplayValue())
        assertNull(entry.row("Average entry")?.exportDisplayValue())
        assertNull(entry.row("Difference from plan")?.exportDisplayValue())
        assertNull(exit.row("Net P&L")?.exportDisplayValue())

        // Fill rows keep quantity + time, drop the price.
        val fillExport = entry.row("Fill 1")?.exportDisplayValue()
        assertTrue(fillExport!!.contains("6"))
        assertTrue(!fillExport.contains("102"))

        // R, position size, holding time survive export untouched.
        assertEquals("+1.90R", exit.row("R multiple")?.exportDisplayValue())
        assertEquals("10", entry.row("Position size")?.exportDisplayValue())
        assertEquals("2h 15m", exit.row("Holding time")?.exportDisplayValue())
    }

    @Test
    fun `open trade is not replayable`() {
        val input = baseInput { copy(status = TradeStatus.OPEN, closeTime = null, rMultiple = null) }
        assertNull(TradeReplayBuilder.buildStory(input, zone))
    }

    @Test
    fun `reviewed date shows on the lesson card`() {
        val input = baseInput { copy(reviewedAt = ts("2026-03-03T08:00:00Z")) }
        val lesson = story(input).card(ReplayCardKind.LESSON)

        assertEquals("Mar 3, 2026", lesson.row("Reviewed")?.value)
        assertEquals(ts("2026-03-03T08:00:00Z"), lesson.reviewedAt)
    }

    @Test
    fun `unreviewed this week filters reviewed open and stale trades and sorts by close`() {
        val now = ts("2026-03-02T12:00:00Z")
        val inputs = listOf(
            baseInput { copy(tradeId = 1, closeTime = ts("2026-03-02T10:00:00Z")) },
            baseInput { copy(tradeId = 2, closeTime = ts("2026-03-01T10:00:00Z")) },
            baseInput {
                copy(tradeId = 3, closeTime = ts("2026-03-02T11:00:00Z"), reviewedAt = ts("2026-03-02T11:30:00Z"))
            },
            baseInput { copy(tradeId = 4, status = TradeStatus.OPEN, closeTime = null) },
            baseInput { copy(tradeId = 5, closeTime = ts("2026-02-20T10:00:00Z")) }, // older than 7 days
        )

        val week = TradeReplayBuilder.unreviewedThisWeek(inputs, now)

        assertEquals(listOf(2L, 1L), week.map { it.tradeId })
    }

    @Test
    fun `queue state maps flattened pages and clamps restored page after rotation`() {
        val state = ReplayQueueState(cardCounts = listOf(2, 4, 1))
        assertEquals(7, state.totalPages)
        assertEquals(0, state.storyIndexAt(0)); assertEquals(0, state.cardIndexAt(0))
        assertEquals(0, state.storyIndexAt(1)); assertEquals(1, state.cardIndexAt(1))
        assertEquals(1, state.storyIndexAt(2)); assertEquals(0, state.cardIndexAt(2))
        assertEquals(1, state.storyIndexAt(5)); assertEquals(3, state.cardIndexAt(5))
        assertEquals(2, state.storyIndexAt(6)); assertEquals(0, state.cardIndexAt(6))
        assertEquals(6, state.pageAt(2, 0))
        assertEquals(6, state.nextStoryStartPage(1))
        assertNull(state.nextStoryStartPage(2))

        // Rotation/process-death restore: saved page lands clamped & valid.
        assertEquals(5, ReplayQueueState(listOf(2, 4, 1), initialPage = 5).page)
        assertEquals(6, ReplayQueueState(listOf(2, 4, 1), initialPage = 99).page)
        assertEquals(0, ReplayQueueState(listOf(2, 4, 1), initialPage = -3).page)
        assertEquals(0, ReplayQueueState(emptyList(), initialPage = 4).page)
    }

    @Test
    fun `queue state goTo clamps`() {
        val state = ReplayQueueState(listOf(2, 4, 1))
        assertEquals(6, state.goTo(42))
        assertEquals(6, state.page)
        assertEquals(0, state.goTo(-1))
        assertEquals(0, state.page)
    }
}
