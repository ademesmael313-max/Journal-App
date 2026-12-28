package com.ledgerline.app.data.repository

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Copies user-picked chart screenshots into the app's private internal storage
 * so they persist offline and survive picker permission revocation.
 * Files live under `filesDir/screenshots/` and are referenced by absolute path
 * from [com.ledgerline.app.data.local.entity.ScreenshotEntity.filePath].
 */
@Singleton
class ScreenshotStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val screenshotsDir: File
        get() = File(context.filesDir, "screenshots").apply { mkdirs() }

    /**
     * Copies the image behind [uri] into internal storage on the IO dispatcher.
     * Returns the stored file's absolute path, or null if the copy failed.
     */
    suspend fun copyFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val extension = extensionForType(context.contentResolver.getType(uri))
            val target = File(screenshotsDir, "${UUID.randomUUID()}.$extension")
            val input = context.contentResolver.openInputStream(uri)
                ?: return@runCatching null
            input.use { stream ->
                target.outputStream().use { out -> stream.copyTo(out) }
            }
            target.absolutePath
        }.getOrNull()
    }

    /** Best-effort delete of a stored screenshot file. */
    fun deleteFile(path: String) {
        runCatching { File(path).delete() }
    }

    private fun extensionForType(mimeType: String?): String = when (mimeType) {
        "image/png" -> "png"
        "image/webp" -> "webp"
        else -> "jpg"
    }
}
