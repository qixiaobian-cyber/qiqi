package com.qiqi.agent.ui

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 16 kHz、16-bit、单声道 PCM 录音；输出 WAV 供 OpenAI 兼容与天翼短语音共用。 */
@Composable
internal fun VoiceRecordingEffect(
    active: Boolean,
    onFinished: (File) -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val latestFinished by rememberUpdatedState(onFinished)
    val latestError by rememberUpdatedState(onError)
    val holder = remember { RecorderHolder() }

    LaunchedEffect(active) {
        if (active) {
            holder.start(context, latestError)
        } else if (holder.recorder != null) {
            val file = holder.stop()
            if (file != null) latestFinished(file) else latestError("录音为空，或已超过 60 秒，请重试")
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            holder.stop()?.delete()
            holder.release()
        }
    }
}

private class RecorderHolder {
    @Volatile
    var recorder: AudioRecord? = null
        private set
    @Volatile
    private var recording = false
    @Volatile
    private var limitReached = false
    private var worker: Thread? = null
    private var pcm: ByteArrayOutputStream? = null
    private var cacheDir: File? = null

    fun start(context: android.content.Context, onError: (String) -> Unit) {
        if (recorder != null) return
        val sampleRate = 16_000
        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) {
            onError("设备不支持 16 kHz 单声道录音")
            return
        }
        val audio = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer, sampleRate / 2),
            )
        }.getOrElse {
            onError("录音启动失败：${it.message ?: "麦克风不可用"}")
            return
        }
        if (audio.state != AudioRecord.STATE_INITIALIZED) {
            audio.release()
            onError("录音设备初始化失败")
            return
        }
        val output = ByteArrayOutputStream()
        try {
            audio.startRecording()
        } catch (error: Exception) {
            audio.release()
            onError("录音启动失败：${error.message ?: "麦克风不可用"}")
            return
        }
        recorder = audio
        pcm = output
        cacheDir = context.cacheDir
        recording = true
        limitReached = false
        worker = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val buffer = ByteArray(maxOf(minBuffer, 4096))
            val maxBytes = sampleRate * 2 * MAX_SECONDS
            try {
                while (recording) {
                    val count = audio.read(buffer, 0, buffer.size)
                    if (count > 0) {
                        synchronized(output) {
                            val remaining = maxBytes - output.size()
                            if (count > remaining) {
                                if (remaining > 0) output.write(buffer, 0, remaining)
                                limitReached = true
                                recording = false
                            } else {
                                output.write(buffer, 0, count)
                            }
                        }
                    } else if (count < 0) {
                        break
                    }
                }
            } catch (_: IllegalStateException) {
            }
        }, "qiqi-asr-recorder").also { it.start() }
    }

    fun stop(): File? {
        val audio = recorder ?: return null
        recording = false
        runCatching { audio.stop() }
        worker?.let { thread ->
            if (thread !== Thread.currentThread()) runCatching { thread.join(1_000) }
        }
        worker = null
        recorder = null
        audio.release()
        val output = pcm
        pcm = null
        if (limitReached) return null
        val data = output?.let { bytes -> synchronized(bytes) { bytes.toByteArray() } } ?: return null
        if (data.isEmpty()) return null
        val file = File.createTempFile("voice_asr_", ".wav", cacheDir)
        cacheDir = null
        runCatching {
            FileOutputStream(file).use { stream ->
                stream.write(wavHeader(data.size, SAMPLE_RATE, CHANNELS, BITS_PER_SAMPLE))
                stream.write(data)
            }
        }.onFailure {
            file.delete()
            return null
        }
        return file
    }

    fun release() {
        recorder?.let { audio ->
            recording = false
            runCatching { audio.stop() }
            worker?.let { runCatching { it.join(1_000) } }
            audio.release()
        }
        recorder = null
        worker = null
        pcm = null
        cacheDir = null
    }

    private fun wavHeader(dataSize: Int, sampleRate: Int, channels: Int, bits: Int): ByteArray {
        val byteRate = sampleRate * channels * bits / 8
        val blockAlign = channels * bits / 8
        return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(bits.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }.array()
    }

    private companion object {
        const val SAMPLE_RATE = 16_000
        const val CHANNELS = 1
        const val BITS_PER_SAMPLE = 16
        const val MAX_SECONDS = 60
    }
}
