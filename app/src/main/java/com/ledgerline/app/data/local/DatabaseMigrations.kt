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

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2)
}
