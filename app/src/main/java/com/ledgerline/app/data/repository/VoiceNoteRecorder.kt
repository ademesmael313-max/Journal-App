package com.ledgerline.app.data.repository

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Short voice-note recording via MediaRecorder (M4A/AAC). Caller owns the
 * RECORD_AUDIO permission flow; start() returns false when recording could
 * not begin. stop() returns the finished file path, cancel() discards it.
 */
@Singleton
class VoiceNoteRecorder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val voiceNoteStore: VoiceNoteStore,
) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null

    val isRecording: Boolean get() = recorder != null

    fun start(): Boolean {
        if (recorder != null) return true
        val file = voiceNoteStore.newRecordingFile()
        return runCatching {
            val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mediaRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = mediaRecorder
            outputFile = file
            true
        }.getOrElse {
            reset()
            file.delete()
            false
        }
    }

    /** Stops and keeps the recording; returns its path or null on failure. */
    fun stop(): String? {
        val mediaRecorder = recorder ?: return null
        val file = outputFile
        val stopped = runCatching {
            mediaRecorder.stop()
            true
        }.getOrDefault(false)
        reset()
        return if (stopped && file != null && file.exists() && file.length() > 0) {
            file.absolutePath
        } else {
            file?.delete()
            null
        }
    }

    /** Stops and deletes the in-progress recording. */
    fun cancel() {
        val mediaRecorder = recorder
        val file = outputFile
        if (mediaRecorder != null) {
            runCatching { mediaRecorder.stop() }
        }
        reset()
        file?.delete()
    }

    private fun reset() {
        recorder?.runCatching { reset() }
        recorder?.release()
        recorder = null
        outputFile = null
    }
}
