package com.ledgerline.app.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Voice-note files under `filesDir/voice_notes/`, mirroring ScreenshotStore.
 * Referenced by absolute path from TradeEntity.voiceNotePath; included in
 * full backups alongside screenshots.
 */
@Singleton
class VoiceNoteStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    val voiceNotesDir: File
        get() = File(context.filesDir, "voice_notes").apply { mkdirs() }

    fun newRecordingFile(): File = File(voiceNotesDir, "${UUID.randomUUID()}.m4a")

    fun deleteFile(path: String) {
        runCatching { File(path).delete() }
    }
}
