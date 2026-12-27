package com.example.util

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/**
 * Clean MediaRecorder & MediaPlayer wrapper for voice notes with automatic resource cleanup.
 */
class VoiceRecorderHelper(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var outputFile: File? = null
    private var startTimeMs: Long = 0L

    var playingId: String? = null
        private set

    fun startRecording(): Result<File> = try {
        stopRecording(discard = true)
        val dir = File(context.filesDir, "voice").apply { mkdirs() }
        val file = File(dir, "voice_${System.currentTimeMillis()}.m4a")
        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        mr.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioEncodingBitRate(64_000)
            setAudioSamplingRate(22_050)
            setOutputFile(file.absolutePath)
            prepare()
            start()
        }
        recorder = mr
        outputFile = file
        startTimeMs = System.currentTimeMillis()
        Result.success(file)
    } catch (e: Exception) {
        stopRecording(discard = true)
        Result.failure(e)
    }

    /** Stops recording and returns (file, durationMs) or null when discarded/failed. */
    fun stopRecording(discard: Boolean = false): Pair<File, Long>? {
        val duration = (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L)
        val file = outputFile
        try {
            recorder?.stop()
        } catch (_: Exception) {
        }
        try {
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
        outputFile = null
        if (discard || file == null || !file.exists() || duration < 400L) {
            file?.delete()
            return null
        }
        return file to duration
    }

    fun playBytes(id: String, audioBytes: ByteArray, onComplete: () -> Unit): Result<Unit> = try {
        stopPlayback()
        val cacheDir = File(context.cacheDir, "attachments").apply { mkdirs() }
        val tempFile = File(cacheDir, "play_$id.m4a")
        tempFile.writeBytes(audioBytes)
        val mp = MediaPlayer().apply {
            setDataSource(tempFile.absolutePath)
            prepare()
            setOnCompletionListener {
                playingId = null
                onComplete()
            }
            start()
        }
        player = mp
        playingId = id
        Result.success(Unit)
    } catch (e: Exception) {
        stopPlayback()
        Result.failure(e)
    }

    fun stopPlayback() {
        try {
            player?.stop()
        } catch (_: Exception) {
        }
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
        playingId = null
    }

    fun release() {
        stopRecording(discard = true)
        stopPlayback()
    }
}
