package com.ledgerline.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.time.Instant

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val currency: String = "USD",
    @ColumnInfo(name = "starting_balance")
    val startingBalance: BigDecimal,
    @ColumnInfo(name = "daily_loss_limit")
    val dailyLossLimit: BigDecimal? = null,
    @ColumnInfo(name = "max_consecutive_losses")
    val maxConsecutiveLosses: Int = 3,
    @ColumnInfo(name = "created_at")
    val createdAt: Instant = Instant.now(),
)
