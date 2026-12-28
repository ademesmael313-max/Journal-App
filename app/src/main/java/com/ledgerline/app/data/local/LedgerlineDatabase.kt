package com.ledgerline.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.ledgerline.app.data.local.dao.AccountDao
import com.ledgerline.app.data.local.dao.DailyReviewDao
import com.ledgerline.app.data.local.dao.MissedTradeDao
import com.ledgerline.app.data.local.dao.ScreenshotDao
import com.ledgerline.app.data.local.dao.SetupDao
import com.ledgerline.app.data.local.dao.TagDao
import com.ledgerline.app.data.local.dao.TradeDao
import com.ledgerline.app.data.local.entity.AccountEntity
import com.ledgerline.app.data.local.entity.DailyReviewEntity
import com.ledgerline.app.data.local.entity.MissedTradeEntity
import com.ledgerline.app.data.local.entity.ScreenshotEntity
import com.ledgerline.app.data.local.entity.SetupEntity
import com.ledgerline.app.data.local.entity.TagEntity
import com.ledgerline.app.data.local.entity.TradeEntity
import com.ledgerline.app.data.local.entity.TradeExecutionEntity
import com.ledgerline.app.data.local.entity.TradeTagCrossRef

@Database(
    entities = [
        AccountEntity::class,
        TradeEntity::class,
        TradeExecutionEntity::class,
        SetupEntity::class,
        TagEntity::class,
        TradeTagCrossRef::class,
        ScreenshotEntity::class,
        DailyReviewEntity::class,
        MissedTradeEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
@TypeConverters(LedgerlineTypeConverters::class)
abstract class LedgerlineDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun tradeDao(): TradeDao
    abstract fun setupDao(): SetupDao
    abstract fun tagDao(): TagDao
    abstract fun screenshotDao(): ScreenshotDao
    abstract fun dailyReviewDao(): DailyReviewDao
    abstract fun missedTradeDao(): MissedTradeDao

    companion object {
        const val DATABASE_NAME = "ledgerline.db"
    }
}
