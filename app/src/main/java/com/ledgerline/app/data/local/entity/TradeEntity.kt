package com.ledgerline.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.time.Instant

@Entity(
    tableName = "trades",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["account_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = SetupEntity::class,
            parentColumns = ["id"],
            childColumns = ["setup_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["account_id"]),
        Index(value = ["setup_id"]),
        Index(value = ["symbol"]),
        Index(value = ["status"]),
        Index(value = ["open_time"]),
    ],
)
data class TradeEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "account_id")
    val accountId: Long,
    @ColumnInfo(name = "setup_id")
    val setupId: Long? = null,
    val symbol: String,
    @ColumnInfo(name = "asset_class")
    val assetClass: AssetClass,
    val direction: TradeDirection,
    val status: TradeStatus,
    @ColumnInfo(name = "planned_entry")
    val plannedEntry: BigDecimal? = null,
    @ColumnInfo(name = "initial_stop")
    val initialStop: BigDecimal? = null,
    val target: BigDecimal? = null,
    @ColumnInfo(name = "contract_multiplier")
    val contractMultiplier: BigDecimal = BigDecimal.ONE,
    @ColumnInfo(name = "conversion_rate")
    val conversionRate: BigDecimal = BigDecimal.ONE,
    val fees: BigDecimal = BigDecimal.ZERO,
    @ColumnInfo(name = "open_time")
    val openTime: Instant? = null,
    @ColumnInfo(name = "close_time")
    val closeTime: Instant? = null,
    val timeframe: String = "",
    val notes: String = "",
    @ColumnInfo(name = "checklist_met")
    val checklistMet: Int = 0,
    @ColumnInfo(name = "checklist_total")
    val checklistTotal: Int = 0,
    @ColumnInfo(name = "voice_note_path")
    val voiceNotePath: String? = null,
    // ---- Rule Streaks snapshot (schema v2) ----
    // Written every time the trade is saved from trade entry, so later setup
    // edits never rewrite history. Legacy rows keep the defaults: not rated.
    @ColumnInfo(name = "is_rule_rated")
    val isRuleRated: Boolean = false,
    @ColumnInfo(name = "rule_has_setup")
    val ruleHasSetup: Boolean = false,
    @ColumnInfo(name = "rule_snapshot_total")
    val ruleSnapshotTotal: Int = 0,
    @ColumnInfo(name = "rule_snapshot_met")
    val ruleSnapshotMet: Int = 0,
    @ColumnInfo(name = "failed_rules_snapshot")
    val failedRulesSnapshot: List<String> = emptyList(),
    // ---- Trade Replay (schema v4) ----
    /** Editable "next time" line written from the replay Lesson card. */
    @ColumnInfo(name = "next_time_line")
    val nextTimeLine: String = "",
    /** When the trade was replayed and confirmed reviewed; null = unreviewed. */
    @ColumnInfo(name = "reviewed_at")
    val reviewedAt: Instant? = null,
)
