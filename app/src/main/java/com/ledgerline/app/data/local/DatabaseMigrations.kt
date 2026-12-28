package com.ledgerline.app.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Registry of explicit Room migrations. Add each version bump here so user data
 * is never silently destroyed across app updates. There is intentionally NO
 * destructive fallback anywhere in the database builder.
 */
object DatabaseMigrations {

    /**
     * v1 -> v2 (Rule Streaks): per-trade rule snapshots.
     *
     * Adds snapshot columns to `trades`. Existing rows default to
     * `is_rule_rated = 0`, i.e. "not rated", so pre-feature history is
     * excluded from streaks until a trade is edited and re-saved.
     * Column types must match the Room-generated schema exactly:
     * Boolean -> INTEGER, Int -> INTEGER, List<String> (JSON converter) -> TEXT.
     */
    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE trades ADD COLUMN `is_rule_rated` INTEGER NOT NULL DEFAULT 0",
            )
            db.execSQL(
                "ALTER TABLE trades ADD COLUMN `rule_has_setup` INTEGER NOT NULL DEFAULT 0",
            )
            db.execSQL(
                "ALTER TABLE trades ADD COLUMN `rule_snapshot_total` INTEGER NOT NULL DEFAULT 0",
            )
            db.execSQL(
                "ALTER TABLE trades ADD COLUMN `rule_snapshot_met` INTEGER NOT NULL DEFAULT 0",
            )
            db.execSQL(
                "ALTER TABLE trades ADD COLUMN `failed_rules_snapshot` TEXT NOT NULL DEFAULT '[]'",
            )
        }
    }

    /**
     * v2 -> v3 (Missed Trades): separate `missed_trades` table.
     *
     * A brand-new table, so existing data is untouched. The DDL mirrors the
     * Room-generated schema for MissedTradeEntity exactly: enum columns are
     * TEXT via type converters, BigDecimal prices are TEXT, Instant is
     * INTEGER (epoch millis), and setup_id SET NULLs when a setup is deleted.
     */
    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `missed_trades` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`setup_id` INTEGER, " +
                    "`symbol` TEXT NOT NULL, " +
                    "`direction` TEXT NOT NULL, " +
                    "`reason` TEXT NOT NULL, " +
                    "`entry_price` TEXT, " +
                    "`stop_price` TEXT, " +
                    "`target_price` TEXT, " +
                    "`outcome` TEXT NOT NULL, " +
                    "`note` TEXT NOT NULL, " +
                    "`screenshot_path` TEXT, " +
                    "`missed_at` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`setup_id`) REFERENCES `setups`(`id`) " +
                    "ON UPDATE NO ACTION ON DELETE SET NULL)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_missed_trades_setup_id` " +
                    "ON `missed_trades` (`setup_id`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_missed_trades_missed_at` " +
                    "ON `missed_trades` (`missed_at`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_missed_trades_reason` " +
                    "ON `missed_trades` (`reason`)",
            )
        }
    }

    /**
     * v3 -> v4 (Trade Replay): "next time" line + reviewed date on trades.
     *
     * Existing rows default to an empty next-time line and `reviewed_at`
     * NULL (= unreviewed), so history is untouched and the weekly replay
     * queue simply picks up every closed trade until reviewed. Instant is
     * INTEGER (epoch millis) via the existing converter.
     */
    val MIGRATION_3_4: Migration = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE trades ADD COLUMN `next_time_line` TEXT NOT NULL DEFAULT ''",
            )
            db.execSQL(
                "ALTER TABLE trades ADD COLUMN `reviewed_at` INTEGER",
            )
        }
    }

    /**
     * v4 -> v5 (P&L Calendar): manual high-impact-news flag on daily reviews.
     *
     * Existing rows default to 0 (not flagged), so history is untouched.
     * Boolean is INTEGER via the same convention as `is_rule_rated`.
     */
    val MIGRATION_4_5: Migration = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE daily_reviews ADD COLUMN `high_impact_news` INTEGER NOT NULL DEFAULT 0",
            )
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
}
