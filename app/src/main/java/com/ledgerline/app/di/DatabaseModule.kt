package com.ledgerline.app.di

import android.content.Context
import androidx.room.Room
import com.ledgerline.app.data.local.DatabaseMigrations
import com.ledgerline.app.data.local.LedgerlineDatabase
import com.ledgerline.app.data.local.dao.AccountDao
import com.ledgerline.app.data.local.dao.DailyReviewDao
import com.ledgerline.app.data.local.dao.MissedTradeDao
import com.ledgerline.app.data.local.dao.ScreenshotDao
import com.ledgerline.app.data.local.dao.SetupDao
import com.ledgerline.app.data.local.dao.TagDao
import com.ledgerline.app.data.local.dao.TradeDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): LedgerlineDatabase =
        Room.databaseBuilder(
            context,
            LedgerlineDatabase::class.java,
            LedgerlineDatabase.DATABASE_NAME,
        )
            .addMigrations(*DatabaseMigrations.ALL)
            .build()

    @Provides fun provideAccountDao(db: LedgerlineDatabase): AccountDao = db.accountDao()
    @Provides fun provideTradeDao(db: LedgerlineDatabase): TradeDao = db.tradeDao()
    @Provides fun provideSetupDao(db: LedgerlineDatabase): SetupDao = db.setupDao()
    @Provides fun provideTagDao(db: LedgerlineDatabase): TagDao = db.tagDao()
    @Provides fun provideScreenshotDao(db: LedgerlineDatabase): ScreenshotDao = db.screenshotDao()
    @Provides fun provideDailyReviewDao(db: LedgerlineDatabase): DailyReviewDao = db.dailyReviewDao()
    @Provides fun provideMissedTradeDao(db: LedgerlineDatabase): MissedTradeDao = db.missedTradeDao()
}
