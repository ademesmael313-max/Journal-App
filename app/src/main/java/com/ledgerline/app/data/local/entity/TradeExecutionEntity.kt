package com.ledgerline.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.time.Instant

@Entity(
    tableName = "trade_executions",
    foreignKeys = [
        ForeignKey(
            entity = TradeEntity::class,
            parentColumns = ["id"],
            childColumns = ["trade_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["trade_id"]),
    ],
)
data class TradeExecutionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "trade_id")
    val tradeId: Long,
    val type: ExecutionType,
    val price: BigDecimal,
    val quantity: BigDecimal,
    val fee: BigDecimal = BigDecimal.ZERO,
    @ColumnInfo(name = "executed_at")
    val executedAt: Instant = Instant.now(),
)
