package com.example.mic

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class MicrophoneTelemetry(
    val permissionGranted: Boolean = false,
    val enabledInSettings: Boolean = true,
    val isCapturing: Boolean = false,
    val framesSent: Long = 0L,
    val bytesCaptured: Long = 0L,
    val sampleRateHz: Int = MicrophoneInputHandler.SAMPLE_RATE_HZ,
)

/**
 * Real Android [AudioRecord] capture handler for the Android Auto Microphone channel (CH7).
 * Captures 16 kHz, 16-bit mono PCM when the connected phone sends `MICROPHONE_REQUEST (open=true)`
 * and forwards timestamped frames over CH7.
 */
class MicrophoneInputHandler(
    context: Context,
    private val onPcmFrameReady: suspend (timestampedPayload: ByteArray) -> Boolean,
    private val onLog: (isError: Boolean, tag: String, message: String) -> Unit = { _, _, _ -> },
) : Closeable {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _telemetry = MutableStateFlow(
        MicrophoneTelemetry(permissionGranted = hasPermission()),
    )
    val telemetry: StateFlow<MicrophoneTelemetry> = _telemetry.asStateFlow()

    @Volatile
    private var enabledInSettings: Boolean = true

    private var captureJob: Job? = null
    private var audioRecord: AudioRecord? = null

    fun hasPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun refreshPermissionState() {
        _telemetry.update { it.copy(permissionGranted = hasPermission()) }
    }

    fun setEnabled(enabled: Boolean) {
        enabledInSettings = enabled
        _telemetry.update { it.copy(enabledInSettings = enabled, permissionGranted = hasPermission()) }
        if (!enabled) {
            stopCapture()
        }
    }

    fun isAvailableForSession(): Boolean = enabledInSettings && hasPermission()

    @SuppressLint("MissingPermission")
    fun startCapture(sessionId: Int = 0): Boolean {
        refreshPermissionState()
        if (!enabledInSettings) {
            onLog(false, "MIC", "Microphone capture skipped: disabled in Settings")
            return false
        }
        if (!hasPermission()) {
            onLog(true, "MIC", "Microphone permission not granted; request RECORD_AUDIO first")
            return false
        }
        if (captureJob?.isActive == true) {
            return true
        }

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) {
            onLog(true, "MIC", "Invalid AudioRecord minBufferSize: $minBuf")
            return false
        }

        val bufferSize = maxOf(minBuf * 2, CHUNK_BYTES * 4)
        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
        } catch (e: Exception) {
            onLog(true, "MIC", "AudioRecord init failed: ${e.message ?: e.javaClass.simpleName}")
            return false
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record.release() }
            onLog(true, "MIC", "AudioRecord failed to reach STATE_INITIALIZED")
            return false
        }

        audioRecord = record
        runCatching { record.startRecording() }.onFailure { err ->
            runCatching { record.release() }
            audioRecord = null
            onLog(true, "MIC", "AudioRecord startRecording failed: ${err.message}")
            return false
        }

        _telemetry.update { it.copy(isCapturing = true) }
        onLog(false, "MIC", "Started AudioRecord capture (16 kHz mono PCM16, session=$sessionId)")

        captureJob = scope.launch {
            val readBuf = ByteArray(CHUNK_BYTES)
            try {
                while (isActive && enabledInSettings) {
                    val read = record.read(readBuf, 0, readBuf.size)
                    if (read > 0) {
                        val timestampUs = SystemClock.elapsedRealtimeNanos() / 1_000L
                        val packet = ByteBuffer.allocate(8 + read).order(ByteOrder.BIG_ENDIAN).apply {
                            putLong(timestampUs)
                            put(readBuf, 0, read)
                        }.array()
                        val sent = onPcmFrameReady(packet)
                        if (sent) {
                            _telemetry.update { prev ->
                                prev.copy(
                                    framesSent = prev.framesSent + 1,
                                    bytesCaptured = prev.bytesCaptured + read.toLong(),
                                )
                            }
                        }
                    }
                }
            } catch (_: CancellationException) {
                // Normal stop
            } catch (e: Exception) {
                onLog(true, "MIC", "AudioRecord read error: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                releaseRecordInternal()
                _telemetry.update { it.copy(isCapturing = false) }
            }
        }
        return true
    }

    fun stopCapture() {
        val job = captureJob
        captureJob = null
        job?.cancel()
        releaseRecordInternal()
        if (_telemetry.value.isCapturing) {
            onLog(false, "MIC", "Stopped AudioRecord capture")
        }
        _telemetry.update { it.copy(isCapturing = false) }
    }

    private fun releaseRecordInternal() {
        val rec = audioRecord
        audioRecord = null
        if (rec != null) {
            runCatching {
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
            }
            runCatching { rec.release() }
        }
    }

    override fun close() {
        stopCapture()
        scope.cancel()
    }

    companion object {
        const val SAMPLE_RATE_HZ = 16_000
        private const val CHUNK_BYTES = 1_024 // ~32ms at 16kHz mono 16-bit PCM
    }
}
