package com.qiqi.agent.ui

import android.media.MediaRecorder
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import java.io.File

/**
 * 第三方语音识别的录音：权限通过后开始录 m4a，点「说完了」停止并把文件交给 ViewModel 上传。
 * 系统识别不走这里，所以只有在 [active] 为 true 时才碰麦克风。
 */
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
            if (file != null) latestFinished(file) else latestError("录音文件为空，请重试")
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (holder.recorder != null) holder.stop()
            holder.release()
        }
    }
}

private class RecorderHolder {
    var recorder: MediaRecorder? = null
        private set
    private var file: File? = null

    fun start(context: android.content.Context, onError: (String) -> Unit) {
        if (recorder != null) return
        val out = File(context.cacheDir, "voice_asr_${System.currentTimeMillis()}.m4a")
        val created = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        runCatching {
            created.setAudioSource(MediaRecorder.AudioSource.MIC)
            created.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            created.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            created.setAudioEncodingBitRate(64_000)
            created.setAudioSamplingRate(16_000)
            created.setOutputFile(out.absolutePath)
            created.prepare()
            created.start()
            recorder = created
            file = out
        }.onFailure {
            runCatching { created.release() }
            out.delete()
            onError("录音启动失败：${it.message ?: "麦克风不可用"}")
        }
    }

    fun stop(): File? {
        val current = recorder ?: return null
        recorder = null
        runCatching { current.stop() }
        runCatching { current.release() }
        val out = file
        file = null
        return out?.takeIf { it.isFile && it.length() > 0L }
    }

    fun release() {
        recorder?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        recorder = null
        file?.delete()
        file = null
    }
}
