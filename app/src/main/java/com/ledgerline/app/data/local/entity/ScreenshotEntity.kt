package com.ledgerline.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant

@Entity(
    tableName = "screenshots",
    foreignKeys = [
        ForeignKey(
            entity = TradeEntity::class,
            parentColumns = ["id"],
            childColumns = ["trade_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = SetupEntity::class,
            parentColumns = ["id"],
            childColumns = ["setup_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["trade_id"]),
        Index(value = ["setup_id"]),
    ],
)
data class ScreenshotEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "trade_id")
    val tradeId: Long? = null,
    @ColumnInfo(name = "setup_id")
    val setupId: Long? = null,
    val stage: ScreenshotStage,
    @ColumnInfo(name = "file_path")
    val filePath: String,
    val caption: String = "",
    @ColumnInfo(name = "created_at")
    val createdAt: Instant = Instant.now(),
)
