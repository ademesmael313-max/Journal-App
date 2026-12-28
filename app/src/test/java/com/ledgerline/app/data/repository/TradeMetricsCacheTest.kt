package com.ledgerline.app.data.repository

import com.ledgerline.app.data.local.dao.TradeWithDetails
import com.ledgerline.app.data.local.entity.AssetClass
import com.ledgerline.app.data.local.entity.ExecutionType
import com.ledgerline.app.data.local.entity.TradeDirection
import com.ledgerline.app.data.local.entity.TradeEntity
import com.ledgerline.app.data.local.entity.TradeExecutionEntity
import com.ledgerline.app.data.local.entity.TradeStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import java.math.BigDecimal

/**
 * The cache is what keeps search keystrokes and filter toggles from
 * recomputing BigDecimal metrics for the whole history: unchanged snapshots
 * must hit, changed snapshots must miss.
 */
class TradeMetricsCacheTest {

    private fun details(notes: String = ""): TradeWithDetails = TradeWithDetails(
        trade = TradeEntity(
            id = 7,
            accountId = 1,
            symbol = "AAPL",
            assetClass = AssetClass.STOCKS,
            direction = TradeDirection.LONG,
            status = TradeStatus.CLOSED,
            notes = notes,
        ),
        executions = listOf(
            TradeExecutionEntity(
                tradeId = 7,
                type = ExecutionType.ENTRY,
                price = BigDecimal("100"),
                quantity = BigDecimal("10"),
            ),
            TradeExecutionEntity(
                tradeId = 7,
                type = ExecutionType.EXIT,
                price = BigDecimal("110"),
                quantity = BigDecimal("10"),
            ),
        ),
    )

    @Test
    fun `same snapshot instance hits the cache`() {
        val cache = TradeMetricsCache()
        val snapshot = details()
        val first = cache.metricsFor(snapshot)
        val second = cache.metricsFor(snapshot)
        assertSame(first, second)
        assertEquals(0, BigDecimal("100.00").compareTo(first.netPnl))
    }

    @Test
    fun `equal snapshot from a fresh emission also hits`() {
        val cache = TradeMetricsCache()
        val first = cache.metricsFor(details())
        // Room re-emits equal-but-new instances on unrelated table changes.
        val second = cache.metricsFor(details())
        assertSame(first, second)
    }

    @Test
    fun `changed snapshot recomputes`() {
        val cache = TradeMetricsCache()
        val first = cache.metricsFor(details())
        val changed = cache.metricsFor(details(notes = "edited"))
        assertNotSame(first, changed)
        // Content-only change (notes) recomputes to the same numbers.
        assertEquals(0, first.netPnl.compareTo(changed.netPnl))
    }

    @Test
    fun `retainFor evicts deleted trades`() {
        val cache = TradeMetricsCache()
        val snapshot = details()
        val first = cache.metricsFor(snapshot)

        cache.retainFor(emptyList())

        val recomputed = cache.metricsFor(snapshot)
        assertNotSame(first, recomputed)
    }

    @Test
    fun `retainFor keeps entries for surviving trades`() {
        val cache = TradeMetricsCache()
        val snapshot = details()
        val first = cache.metricsFor(snapshot)

        cache.retainFor(listOf(snapshot))

        assertSame(first, cache.metricsFor(snapshot))
    }
}
