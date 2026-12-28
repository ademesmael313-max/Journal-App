package com.ledgerline.app.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.ledgerline.app.data.local.entity.MissedTradeEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MissedTradeDao {
    @Query("SELECT * FROM missed_trades ORDER BY missed_at DESC")
    fun observeAll(): Flow<List<MissedTradeEntity>>

    @Query("SELECT * FROM missed_trades WHERE id = :id")
    fun observeById(id: Long): Flow<MissedTradeEntity?>

    @Query("SELECT * FROM missed_trades WHERE id = :id")
    suspend fun getById(id: Long): MissedTradeEntity?

    /** Insert-or-replace serves both create (id = 0) and edit (existing id). */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(missedTrade: MissedTradeEntity): Long

    @Delete
    suspend fun delete(missedTrade: MissedTradeEntity)
}
