package com.ledgerline.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.ledgerline.app.data.local.entity.DailyReviewEntity
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Dao
interface DailyReviewDao {
    @Query("SELECT * FROM daily_reviews WHERE date = :date")
    fun observeByDate(date: LocalDate): Flow<DailyReviewEntity?>

    @Query("SELECT * FROM daily_reviews ORDER BY date DESC")
    fun observeAll(): Flow<List<DailyReviewEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(review: DailyReviewEntity)
}
