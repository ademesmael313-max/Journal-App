package com.ledgerline.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.time.Instant

/**
 * A valid setup the trader saw but did not take. Lives in its own table so it
 * can never leak into real P&L, win rate, equity curve, drawdown, or rule
 * streaks — those only ever read `trades`.
 */
@Entity(
    tableName = "missed_trades",
    foreignKeys = [
        ForeignKey(
            entity = SetupEntity::class,
            parentColumns = ["id"],
            childColumns = ["setup_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["setup_id"]),
        Index(value = ["missed_at"]),
        Index(value = ["reason"]),
    ],
)
data class MissedTradeEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "setup_id")
    val setupId: Long? = null,
    val symbol: String,
    val direction: TradeDirection,
    val reason: MissedReason,
    @ColumnInfo(name = "entry_price")
    val entryPrice: BigDecimal? = null,
    @ColumnInfo(name = "stop_price")
    val stopPrice: BigDecimal? = null,
    @ColumnInfo(name = "target_price")
    val targetPrice: BigDecimal? = null,
    val outcome: MissedOutcome = MissedOutcome.UNKNOWN,
    val note: String = "",
    @ColumnInfo(name = "screenshot_path")
    val screenshotPath: String? = null,
    @ColumnInfo(name = "missed_at")
    val missedAt: Instant,
)
