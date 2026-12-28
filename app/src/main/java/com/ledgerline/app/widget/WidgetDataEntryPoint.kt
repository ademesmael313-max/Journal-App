package com.ledgerline.app.widget

import android.content.Context
import com.ledgerline.app.data.repository.JournalRepository
import com.ledgerline.app.data.repository.SettingsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/**
 * Glance widgets, broadcast receivers and the config activity run outside
 * the Compose/Hilt ViewModel graph, so they resolve repositories through
 * this entry point instead of field injection.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetDataEntryPoint {
    fun journalRepository(): JournalRepository
    fun settingsRepository(): SettingsRepository
}

object WidgetData {
    private fun entryPoint(context: Context): WidgetDataEntryPoint =
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            WidgetDataEntryPoint::class.java,
        )

    fun journalRepository(context: Context): JournalRepository =
        entryPoint(context).journalRepository()

    fun settingsRepository(context: Context): SettingsRepository =
        entryPoint(context).settingsRepository()
}
