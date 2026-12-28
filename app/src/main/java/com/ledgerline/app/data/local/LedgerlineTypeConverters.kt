package com.ledgerline.app.data.local

import androidx.room.TypeConverter
import com.ledgerline.app.data.local.entity.AssetClass
import com.ledgerline.app.data.local.entity.DailyMood
import com.ledgerline.app.data.local.entity.ExecutionType
import com.ledgerline.app.data.local.entity.MissedOutcome
import com.ledgerline.app.data.local.entity.MissedReason
import com.ledgerline.app.data.local.entity.ScreenshotStage
import com.ledgerline.app.data.local.entity.TagCategory
import com.ledgerline.app.data.local.entity.TradeDirection
import com.ledgerline.app.data.local.entity.TradeStatus
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

class LedgerlineTypeConverters {
    private val json = Json { ignoreUnknownKeys = true }

    @TypeConverter
    fun fromBigDecimal(value: BigDecimal?): String? = value?.toPlainString()

    @TypeConverter
    fun toBigDecimal(value: String?): BigDecimal? = value?.let { BigDecimal(it) }

    @TypeConverter
    fun fromInstant(value: Instant?): Long? = value?.toEpochMilli()

    @TypeConverter
    fun toInstant(value: Long?): Instant? = value?.let { Instant.ofEpochMilli(it) }

    @TypeConverter
    fun fromLocalDate(value: LocalDate?): String? = value?.toString()

    @TypeConverter
    fun toLocalDate(value: String?): LocalDate? = value?.let { LocalDate.parse(it) }

    @TypeConverter
    fun fromStringList(value: List<String>): String = json.encodeToString(value)

    @TypeConverter
    fun toStringList(value: String): List<String> =
        if (value.isBlank()) emptyList() else json.decodeFromString(value)

    @TypeConverter
    fun fromAssetClass(value: AssetClass): String = value.name

    @TypeConverter
    fun toAssetClass(value: String): AssetClass = AssetClass.valueOf(value)

    @TypeConverter
    fun fromDirection(value: TradeDirection): String = value.name

    @TypeConverter
    fun toDirection(value: String): TradeDirection = TradeDirection.valueOf(value)

    @TypeConverter
    fun fromStatus(value: TradeStatus): String = value.name

    @TypeConverter
    fun toStatus(value: String): TradeStatus = TradeStatus.valueOf(value)

    @TypeConverter
    fun fromExecutionType(value: ExecutionType): String = value.name

    @TypeConverter
    fun toExecutionType(value: String): ExecutionType = ExecutionType.valueOf(value)

    @TypeConverter
    fun fromTagCategory(value: TagCategory): String = value.name

    @TypeConverter
    fun toTagCategory(value: String): TagCategory = TagCategory.valueOf(value)

    @TypeConverter
    fun fromScreenshotStage(value: ScreenshotStage): String = value.name

    @TypeConverter
    fun toScreenshotStage(value: String): ScreenshotStage = ScreenshotStage.valueOf(value)

    @TypeConverter
    fun fromDailyMood(value: DailyMood): String = value.name

    @TypeConverter
    fun toDailyMood(value: String): DailyMood = DailyMood.valueOf(value)

    @TypeConverter
    fun fromMissedReason(value: MissedReason): String = value.name

    @TypeConverter
    fun toMissedReason(value: String): MissedReason = MissedReason.valueOf(value)

    @TypeConverter
    fun fromMissedOutcome(value: MissedOutcome): String = value.name

    @TypeConverter
    fun toMissedOutcome(value: String): MissedOutcome = MissedOutcome.valueOf(value)
}
