package com.ledgerline.app.data.local

import androidx.room.migration.Migration

/**
 * Registry of explicit Room migrations. Add each version bump here so user data
 * is never silently destroyed across app updates.
 */
object DatabaseMigrations {
    val ALL: Array<Migration> = emptyArray()
}
