package com.ledgerline.app.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.ledgerline.app.data.local.entity.TradeEntity
import com.ledgerline.app.data.local.entity.TradeExecutionEntity
import com.ledgerline.app.data.local.entity.TradeStatus
import com.ledgerline.app.data.local.entity.TradeTagCrossRef
import kotlinx.coroutines.flow.Flow

@Dao
interface TradeDao {
    @Transaction
    @Query("SELECT * FROM trades ORDER BY COALESCE(open_time, close_time, id) DESC")
    fun observeAllWithDetails(): Flow<List<TradeWithDetails>>

    @Transaction
    @Query("SELECT * FROM trades WHERE status = :status ORDER BY COALESCE(open_time, close_time, id) DESC")
    fun observeByStatus(status: TradeStatus): Flow<List<TradeWithDetails>>

    @Transaction
    @Query("SELECT * FROM trades WHERE id = :tradeId")
    fun observeById(tradeId: Long): Flow<TradeWithDetails?>

    @Transaction
    @Query("SELECT * FROM trades WHERE id = :tradeId")
    suspend fun getById(tradeId: Long): TradeWithDetails?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrade(trade: TradeEntity): Long

    @Update
    suspend fun updateTrade(trade: TradeEntity)

    @Delete
    suspend fun deleteTrade(trade: TradeEntity)

    @Query("DELETE FROM trades WHERE id = :tradeId")
    suspend fun deleteById(tradeId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExecutions(executions: List<TradeExecutionEntity>)

    @Query("DELETE FROM trade_executions WHERE trade_id = :tradeId")
    suspend fun deleteExecutionsForTrade(tradeId: Long)

    // ---- Trade Replay updates (targeted, no full-entity rewrite) ----

    @Query("UPDATE trades SET next_time_line = :line WHERE id = :tradeId")
    suspend fun updateNextTimeLine(tradeId: Long, line: String)

    @Query("UPDATE trades SET reviewed_at = :reviewedAt WHERE id = :tradeId")
    suspend fun updateReviewedAt(tradeId: Long, reviewedAt: java.time.Instant?)

    @Query("UPDATE trades SET voice_note_path = :path WHERE id = :tradeId")
    suspend fun updateVoiceNotePath(tradeId: Long, path: String?)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTradeTags(refs: List<TradeTagCrossRef>)

    @Query("DELETE FROM trade_tags WHERE trade_id = :tradeId")
    suspend fun deleteTagsForTrade(tradeId: Long)
}
