package com.ledgerline.app.data.repository

import com.ledgerline.app.data.local.dao.AccountDao
import com.ledgerline.app.data.local.dao.SetupDao
import com.ledgerline.app.data.local.dao.TagDao
import com.ledgerline.app.data.local.dao.TradeDao
import com.ledgerline.app.data.local.dao.TradeWithDetails
import com.ledgerline.app.data.local.entity.AccountEntity
import com.ledgerline.app.data.local.entity.SetupEntity
import com.ledgerline.app.data.local.entity.TagEntity
import com.ledgerline.app.data.local.entity.TradeEntity
import com.ledgerline.app.data.local.entity.TradeExecutionEntity
import com.ledgerline.app.data.local.entity.TradeTagCrossRef
import com.ledgerline.app.domain.calc.ExecutionInput
import com.ledgerline.app.domain.calc.TradeCalcInput
import com.ledgerline.app.domain.calc.TradeCalculator
import com.ledgerline.app.domain.calc.TradeMetrics
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import java.math.BigDecimal
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class JournalRepository @Inject constructor(
    private val accountDao: AccountDao,
    private val tradeDao: TradeDao,
    private val setupDao: SetupDao,
    private val tagDao: TagDao,
) {
    fun observePrimaryAccount(): Flow<AccountEntity?> = accountDao.observePrimary()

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
}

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
