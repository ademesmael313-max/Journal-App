package com.ledgerline.app.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.ledgerline.app.data.local.entity.SetupEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SetupDao {
    @Query("SELECT * FROM setups ORDER BY name ASC")
    fun observeAll(): Flow<List<SetupEntity>>

    @Query("SELECT * FROM setups WHERE id = :id")
    suspend fun getById(id: Long): SetupEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(setup: SetupEntity): Long

    @Update
    suspend fun update(setup: SetupEntity)

    @Delete
    suspend fun delete(setup: SetupEntity)
}
