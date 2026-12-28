package com.ledgerline.app.ui.screens

import com.ledgerline.app.data.local.entity.AssetClass
import com.ledgerline.app.data.local.entity.ExecutionType
import com.ledgerline.app.data.local.entity.TradeDirection
import com.ledgerline.app.data.local.entity.TradeEntity
import com.ledgerline.app.data.local.entity.TradeStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant

/**
 * Editing must be lossless: a trade saved from the edit screen keeps its
 * original fill timestamps, and its previously ticked checklist rules come
 * back exactly as they were saved.
 */
class AddTradeEditPreservationTest {

    private fun trade(
        checklistMet: Int = 0,
        checklistTotal: Int = 0,
        isRuleRated: Boolean = false,
        ruleHasSetup: Boolean = false,
        ruleSnapshotMet: Int = 0,
        ruleSnapshotTotal: Int = 0,
        failedRules: List<String> = emptyList(),
    ): TradeEntity = TradeEntity(
        accountId = 1,
        symbol = "AAPL",
        assetClass = AssetClass.STOCKS,
        direction = TradeDirection.LONG,
        status = TradeStatus.CLOSED,
        checklistMet = checklistMet,
        checklistTotal = checklistTotal,
        isRuleRated = isRuleRated,
        ruleHasSetup = ruleHasSetup,
        ruleSnapshotMet = ruleSnapshotMet,
        ruleSnapshotTotal = ruleSnapshotTotal,
        failedRulesSnapshot = failedRules,
    )

    private val rules = listOf("Waited for confirmation", "Risk defined", "No FOMO")

    // ---------- checklist restoration ----------

    @Test
    fun `rated partial checklist reconstructs exact ticks`() {
        val restored = restoredCheckedRuleIndexes(
            trade = trade(
                checklistMet = 2,
                checklistTotal = 3,
                isRuleRated = true,
                ruleHasSetup = true,
                ruleSnapshotMet = 2,
                ruleSnapshotTotal = 3,
                failedRules = listOf("Risk defined"),
            ),
            setupRules = rules,
        )
        assertEquals(setOf(0, 2), restored)
    }

    @Test
    fun `rated fully met checklist restores all ticks`() {
        val restored = restoredCheckedRuleIndexes(
            trade = trade(
                checklistMet = 3,
                checklistTotal = 3,
                isRuleRated = true,
                ruleHasSetup = true,
                ruleSnapshotMet = 3,
                ruleSnapshotTotal = 3,
            ),
            setupRules = rules,
        )
        assertEquals(setOf(0, 1, 2), restored)
    }

    @Test
    fun `rated unmet checklist restores no ticks`() {
        val restored = restoredCheckedRuleIndexes(
            trade = trade(
                checklistMet = 0,
                checklistTotal = 3,
                isRuleRated = true,
                ruleHasSetup = true,
                ruleSnapshotMet = 0,
                ruleSnapshotTotal = 3,
                failedRules = rules,
            ),
            setupRules = rules,
        )
        assertTrue(restored.isEmpty())
    }

    @Test
    fun `legacy unrated partial checklist keeps old all-or-nothing fallback`() {
        val restored = restoredCheckedRuleIndexes(
            trade = trade(checklistMet = 1, checklistTotal = 3),
            setupRules = rules,
        )
        assertTrue(restored.isEmpty())
    }

    @Test
    fun `legacy unrated full checklist restores all ticks`() {
        val restored = restoredCheckedRuleIndexes(
            trade = trade(checklistMet = 3, checklistTotal = 3),
            setupRules = rules,
        )
        assertEquals(setOf(0, 1, 2), restored)
    }

    @Test
    fun `setup rules changed since save fall back instead of guessing`() {
        // Snapshot says 1 of 2 ticked and "Old rule" failed, but the setup now
        // has entirely different rule texts: reconstruction would tick both,
        // disagreeing with the stored count, so the fallback applies.
        val restored = restoredCheckedRuleIndexes(
            trade = trade(
                checklistMet = 1,
                checklistTotal = 2,
                isRuleRated = true,
                ruleHasSetup = true,
                ruleSnapshotMet = 1,
                ruleSnapshotTotal = 2,
                failedRules = listOf("Old rule"),
            ),
            setupRules = listOf("New rule A", "New rule B"),
        )
        assertTrue(restored.isEmpty())
    }

    @Test
    fun `duplicate rule texts are matched one-to-one`() {
        val restored = restoredCheckedRuleIndexes(
            trade = trade(
                checklistMet = 2,
                checklistTotal = 3,
                isRuleRated = true,
                ruleHasSetup = true,
                ruleSnapshotMet = 2,
                ruleSnapshotTotal = 3,
                failedRules = listOf("Same text"),
            ),
            setupRules = listOf("Same text", "Same text", "Other"),
        )
        // Exactly one of the duplicates was failed; count agrees, so one
        // duplicate stays ticked.
        assertEquals(2, restored.size)
        assertTrue(2 in restored)
    }

    @Test
    fun `no setup rules restores nothing`() {
        val restored = restoredCheckedRuleIndexes(
            trade = trade(
                checklistMet = 3,
                checklistTotal = 3,
                isRuleRated = true,
                ruleHasSetup = true,
                ruleSnapshotMet = 3,
                ruleSnapshotTotal = 3,
            ),
            setupRules = emptyList(),
        )
        assertTrue(restored.isEmpty())
    }

    // ---------- execution timestamps ----------

    private val originalFillTime: Instant = Instant.parse("2026-01-05T14:30:00Z")
    private val saveTime: Instant = Instant.parse("2026-12-28T09:00:00Z")

    @Test
    fun `loaded fill keeps its original timestamp on save`() {
        val draft = ExecutionDraft(
            localId = 1,
            type = ExecutionType.ENTRY,
            price = "100",
            quantity = "5",
            fee = "1.50",
            executedAt = originalFillTime,
        )
        val entity = executionEntityForDraft(draft, tradeId = 42, fallbackExecutedAt = saveTime)
        assertEquals(originalFillTime, entity?.executedAt)
        assertEquals(42L, entity?.tradeId)
        assertEquals(BigDecimal("100"), entity?.price)
        assertEquals(0, BigDecimal("1.50").compareTo(entity!!.fee))
    }

    @Test
    fun `fill added while editing is stamped at save time`() {
        val draft = ExecutionDraft(
            localId = 3,
            type = ExecutionType.EXIT,
            price = "110",
            quantity = "5",
        )
        val entity = executionEntityForDraft(draft, tradeId = 42, fallbackExecutedAt = saveTime)
        assertEquals(saveTime, entity?.executedAt)
    }

    @Test
    fun `blank price or quantity yields no execution`() {
        val noPrice = ExecutionDraft(localId = 1, type = ExecutionType.ENTRY, quantity = "5")
        val noQuantity = ExecutionDraft(localId = 2, type = ExecutionType.ENTRY, price = "100")
        assertNull(executionEntityForDraft(noPrice, tradeId = 1, fallbackExecutedAt = saveTime))
        assertNull(executionEntityForDraft(noQuantity, tradeId = 1, fallbackExecutedAt = saveTime))
    }

    @Test
    fun `blank fee defaults to zero`() {
        val draft = ExecutionDraft(
            localId = 1,
            type = ExecutionType.ENTRY,
            price = "100",
            quantity = "5",
            fee = "",
        )
        val entity = executionEntityForDraft(draft, tradeId = 1, fallbackExecutedAt = saveTime)
        assertEquals(BigDecimal.ZERO, entity?.fee)
    }
}
