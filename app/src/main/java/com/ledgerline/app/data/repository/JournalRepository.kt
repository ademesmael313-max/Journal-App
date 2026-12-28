package com.ledgerline.app.data.repository

import com.ledgerline.app.data.local.dao.AccountDao
import com.ledgerline.app.data.local.dao.DailyReviewDao
import com.ledgerline.app.data.local.dao.MissedTradeDao
import com.ledgerline.app.data.local.dao.ScreenshotDao
import com.ledgerline.app.data.local.dao.SetupDao
import com.ledgerline.app.data.local.dao.TagDao
import com.ledgerline.app.data.local.dao.TradeDao
import com.ledgerline.app.data.local.dao.TradeWithDetails
import com.ledgerline.app.data.local.entity.AccountEntity
import com.ledgerline.app.data.local.entity.DailyReviewEntity
import com.ledgerline.app.data.local.entity.MissedTradeEntity
import com.ledgerline.app.data.local.entity.ScreenshotEntity
import com.ledgerline.app.data.local.entity.SetupEntity
import com.ledgerline.app.data.local.entity.TagCategory
import com.ledgerline.app.data.local.entity.TagEntity
import com.ledgerline.app.data.local.entity.TradeEntity
import com.ledgerline.app.data.local.entity.TradeExecutionEntity
import com.ledgerline.app.data.local.entity.TradeStatus
import com.ledgerline.app.data.local.entity.TradeTagCrossRef
import com.ledgerline.app.domain.calc.ExecutionInput
import com.ledgerline.app.domain.calc.TradeCalcInput
import com.ledgerline.app.domain.calc.TradeCalculator
import com.ledgerline.app.domain.calc.TradeMetrics
import com.ledgerline.app.domain.streak.StreakTradeInput
import com.ledgerline.app.domain.widget.WidgetAccountInput
import com.ledgerline.app.domain.widget.WidgetExecutionInput
import com.ledgerline.app.domain.widget.WidgetTradeInput
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import java.math.BigDecimal
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class JournalRepository @Inject constructor(
    private val accountDao: AccountDao,
    private val tradeDao: TradeDao,
    private val setupDao: SetupDao,
    private val tagDao: TagDao,
    private val screenshotDao: ScreenshotDao,
    private val dailyReviewDao: DailyReviewDao,
    private val missedTradeDao: MissedTradeDao,
) {
    fun observePrimaryAccount(): Flow<AccountEntity?> = accountDao.observePrimary()

    fun observeAccounts(): Flow<List<AccountEntity>> = accountDao.observeAll()

    fun observeAllTrades(): Flow<List<TradeWithDetails>> = tradeDao.observeAllWithDetails()

    fun observeTrade(tradeId: Long): Flow<TradeWithDetails?> = tradeDao.observeById(tradeId)

    fun observeSetups(): Flow<List<SetupEntity>> = setupDao.observeAll()

    fun observeTags(): Flow<List<TagEntity>> = tagDao.observeAll()

    suspend fun getOrCreateDefaultAccount(): AccountEntity {
        val existing = accountDao.observePrimary().firstOrNull()
        if (existing != null) return existing
        val defaultAccount = AccountEntity(
            name = "Main Account",
            currency = "USD",
            startingBalance = BigDecimal("10000.00"),
        )
        val id = accountDao.insert(defaultAccount)
        return defaultAccount.copy(id = id)
    }

    suspend fun getTrade(tradeId: Long): TradeWithDetails? = tradeDao.getById(tradeId)

    suspend fun saveTrade(
        trade: TradeEntity,
        executions: List<TradeExecutionEntity>,
        tagIds: List<Long>,
    ): Long {
        val tradeId = if (trade.id == 0L) {
            tradeDao.insertTrade(trade)
        } else {
            tradeDao.updateTrade(trade)
            trade.id
        }

        tradeDao.deleteExecutionsForTrade(tradeId)
        if (executions.isNotEmpty()) {
            tradeDao.insertExecutions(executions.map { it.copy(id = 0, tradeId = tradeId) })
        }

        tradeDao.deleteTagsForTrade(tradeId)
        if (tagIds.isNotEmpty()) {
            tradeDao.insertTradeTags(tagIds.map { TradeTagCrossRef(trade_id = tradeId, tag_id = it) })
        }

        return tradeId
    }

    suspend fun deleteTrade(trade: TradeEntity) {
        tradeDao.deleteTrade(trade)
    }

    suspend fun restoreTrade(snapshot: TradeWithDetails) {
        val tradeId = tradeDao.insertTrade(snapshot.trade)
        if (snapshot.executions.isNotEmpty()) {
            tradeDao.insertExecutions(snapshot.executions.map { it.copy(tradeId = tradeId) })
        }
        if (snapshot.tags.isNotEmpty()) {
            tradeDao.insertTradeTags(snapshot.tags.map { TradeTagCrossRef(trade_id = tradeId, tag_id = it.id) })
        }
    }

    // ---------- Playbook: setups ----------

    suspend fun getSetup(id: Long): SetupEntity? = setupDao.getById(id)

    suspend fun saveSetup(setup: SetupEntity): Long =
        if (setup.id == 0L) {
            setupDao.insert(setup)
        } else {
            setupDao.update(setup)
            setup.id
        }

    suspend fun deleteSetup(setup: SetupEntity) {
        // Trades referencing this setup keep existing with setup_id = NULL
        // (FK ON DELETE SET_NULL); screenshots cascade-delete with the setup.
        setupDao.delete(setup)
    }

    // ---------- Tags ----------

    /**
     * Creates a tag (trimmed). Returns the new/existing row id, or -1 if the
     * (name, category) pair already existed and was ignored by the unique index.
     */
    suspend fun createTag(name: String, category: TagCategory): Long {
        val cleaned = name.trim()
        if (cleaned.isEmpty()) return -1L
        return tagDao.insert(TagEntity(name = cleaned, category = category))
    }

    suspend fun deleteTag(tag: TagEntity) {
        // Attached trades lose the tag via FK CASCADE on trade_tags.
        tagDao.delete(tag)
    }

    /**
     * Seeds a starter tag library the first time the playbook or trade entry
     * screen is opened. Idempotent: the unique (name, category) index makes
     * repeat calls harmless.
     */
    suspend fun ensureSeedTags() {
        DefaultTagSeeds.emotions.forEach { tagDao.insert(TagEntity(name = it, category = TagCategory.EMOTION)) }
        DefaultTagSeeds.mistakes.forEach { tagDao.insert(TagEntity(name = it, category = TagCategory.MISTAKE)) }
        DefaultTagSeeds.marketConditions.forEach {
            tagDao.insert(TagEntity(name = it, category = TagCategory.MARKET_CONDITION))
        }
    }

    // ---------- Screenshots ----------

    fun observeScreenshotsForTrade(tradeId: Long): Flow<List<ScreenshotEntity>> =
        screenshotDao.observeForTrade(tradeId)

    fun observeScreenshotsForSetup(setupId: Long): Flow<List<ScreenshotEntity>> =
        screenshotDao.observeForSetup(setupId)

    suspend fun addScreenshot(screenshot: ScreenshotEntity): Long = screenshotDao.insert(screenshot)

    suspend fun deleteScreenshot(screenshot: ScreenshotEntity) {
        screenshotDao.delete(screenshot)
    }

    // ---------- Daily review ----------

    fun observeDailyReview(date: LocalDate): Flow<DailyReviewEntity?> = dailyReviewDao.observeByDate(date)

    fun observeAllDailyReviews(): Flow<List<DailyReviewEntity>> = dailyReviewDao.observeAll()

    // ---------- Missed trades (isolated from real-trade statistics) ----------

    fun observeMissedTrades(): Flow<List<MissedTradeEntity>> = missedTradeDao.observeAll()

    fun observeMissedTrade(id: Long): Flow<MissedTradeEntity?> = missedTradeDao.observeById(id)

    suspend fun getMissedTrade(id: Long): MissedTradeEntity? = missedTradeDao.getById(id)

    suspend fun saveMissedTrade(missedTrade: MissedTradeEntity): Long =
        missedTradeDao.save(missedTrade)

    suspend fun deleteMissedTrade(missedTrade: MissedTradeEntity) {
        missedTradeDao.delete(missedTrade)
    }

    suspend fun saveDailyReview(review: DailyReviewEntity) {
        dailyReviewDao.upsert(review)
    }
}

/** Starter tags inserted once so emotion/mistake/market tagging works out of the box. */
object DefaultTagSeeds {
    val emotions = listOf(
        "Calm", "Focused", "Confident", "Patient", "Anxious", "Fearful", "Greedy", "Impulsive",
    )
    val mistakes = listOf(
        "FOMO", "Chased entry", "No stop loss", "Sized too big", "Revenge trading",
        "Overtrading", "Early exit", "Moved stop",
    )
    val marketConditions = listOf(
        "Trending", "Ranging", "Breakout", "Reversal", "News-driven", "Low volume",
    )
}

/**
 * Flattens a trade into the pure input the Rule Streaks calculator needs.
 * Rule fields come from the snapshot columns saved with the trade — never
 * from the (possibly since-edited) setup — so history is stable.
 */
fun TradeWithDetails.toStreakInput(): StreakTradeInput = StreakTradeInput(
    tradeId = trade.id,
    symbol = trade.symbol,
    openTime = trade.openTime,
    closeTime = trade.closeTime,
    netPnl = toMetrics().netPnl,
    isClosed = trade.status == TradeStatus.CLOSED,
    ruleRated = trade.isRuleRated,
    hasSetup = trade.ruleHasSetup,
    failedRules = trade.failedRulesSnapshot,
)

/** Widget mapper (next to [toMetrics]): keeps execution timestamps for partial-exit attribution. */
fun TradeWithDetails.toWidgetInput(): WidgetTradeInput =
    WidgetTradeInput(
        direction = trade.direction,
        status = trade.status,
        openTime = trade.openTime,
        executions = executions.map { execution ->
            WidgetExecutionInput(
                type = execution.type,
                price = execution.price,
                quantity = execution.quantity,
                fee = execution.fee,
                executedAt = execution.executedAt,
            )
        },
        contractMultiplier = trade.contractMultiplier,
        conversionRate = trade.conversionRate,
        tradeFees = trade.fees,
    )

fun AccountEntity.toWidgetInput(): WidgetAccountInput =
    WidgetAccountInput(
        id = id,
        name = name,
        currency = currency,
        startingBalance = startingBalance,
    )

fun TradeWithDetails.toMetrics(): TradeMetrics = TradeCalculator.calculate(
    TradeCalcInput(
        direction = trade.direction,
        executions = executions.map {
            ExecutionInput(
                type = it.type,
                price = it.price,
                quantity = it.quantity,
                fee = it.fee,
            )
        },
        initialStop = trade.initialStop,
        contractMultiplier = trade.contractMultiplier,
        conversionRate = trade.conversionRate,
        tradeFees = trade.fees,
    ),
)
