package com.ledgerline.app.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.ledgerline.app.data.local.entity.ScreenshotEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ScreenshotDao {
    @Query("SELECT * FROM screenshots ORDER BY created_at ASC")
    fun observeAll(): Flow<List<ScreenshotEntity>>

    @Query("SELECT * FROM screenshots WHERE trade_id = :tradeId ORDER BY created_at ASC")
    fun observeForTrade(tradeId: Long): Flow<List<ScreenshotEntity>>

    @Query("SELECT * FROM screenshots WHERE setup_id = :setupId ORDER BY created_at ASC")
    fun observeForSetup(setupId: Long): Flow<List<ScreenshotEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(screenshot: ScreenshotEntity): Long

    @Delete
    suspend fun delete(screenshot: ScreenshotEntity)
}
