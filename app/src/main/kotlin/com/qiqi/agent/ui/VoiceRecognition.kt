package com.qiqi.agent.ui

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.Locale

@Composable
internal fun VoiceRecognitionEffects(
    active: Boolean,
    requestId: Int,
    useSystemRecognizer: Boolean,
    onPermissionGranted: () -> Unit,
    onPartial: (String) -> Unit,
    onResult: (String) -> Unit,
    onError: (String) -> Unit,
    onSystemUnavailable: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestActive by rememberUpdatedState(active)
    val latestRequestId by rememberUpdatedState(requestId)
    val latestUseSystem by rememberUpdatedState(useSystemRecognizer)
    val latestPermissionGranted by rememberUpdatedState(onPermissionGranted)
    val latestSystemUnavailable by rememberUpdatedState(onSystemUnavailable)
    val callbacks by rememberUpdatedState(RecognitionCallbacks(onPartial, onResult, onError))
    val slot = remember { RecognizerSlot() }
    var pendingPermissionRequest by remember { mutableIntStateOf(0) }

    /**
     * 每次识别都新建一个 SpeechRecognizer，结束就销毁。
     *
     * 以前复用同一个实例、并在 startListening 前先 cancel()：部分厂商的识别服务会把这次
     * cancel 当成 ERROR_CLIENT 立刻回调，界面上就是「语音识别已停止」。不预取消、不跨轮
     * 复用，回调里再按实例身份核对，旧实例的迟到事件就不会打断新的一次识别。
     */
    val startSystem: (Int) -> Unit = { id ->
        slot.release()
        if (!hasDefaultSystemRecognizer(context)) {
            // 系统没有设置默认语音识别服务（部分机型出厂清空）：绑定默认服务必定立刻 ERROR_CLIENT。
            // 直接交给上层决定：有第三方转写就切过去，没有就提示去配置。
            latestSystemUnavailable()
        } else {
            val recognizer = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
            if (recognizer == null) {
                latestSystemUnavailable()
            } else {
                slot.recognizer = recognizer
                recognizer.setRecognitionListener(object : RecognitionListener {
                    private fun current(): Boolean =
                        slot.recognizer === recognizer && latestActive && latestRequestId == id

                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit
                    override fun onError(error: Int) {
                        if (current()) callbacks.onError(errorText(error))
                    }

                    override fun onResults(results: Bundle?) {
                        if (!current()) return
                        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull().orEmpty()
                        callbacks.onResult(text)
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        if (!current()) return
                        val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull().orEmpty()
                        callbacks.onPartial(text)
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.SIMPLIFIED_CHINESE.toLanguageTag())
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                }
                runCatching { recognizer.startListening(intent) }
                    .onFailure { callbacks.onError("语音识别启动失败：${it.message ?: "未知错误"}") }
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val id = pendingPermissionRequest
        pendingPermissionRequest = 0
        if (!latestActive || latestRequestId != id) return@rememberLauncherForActivityResult
        if (granted) {
            if (latestUseSystem) startSystem(id) else latestPermissionGranted()
        } else {
            callbacks.onError("需要麦克风权限才能使用语音输入")
        }
    }

    LaunchedEffect(active, requestId) {
        if (!active) {
            pendingPermissionRequest = 0
            slot.release()
            return@LaunchedEffect
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            if (latestUseSystem) startSystem(requestId) else latestPermissionGranted()
        } else {
            pendingPermissionRequest = requestId
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && latestActive) {
                slot.release()
                callbacks.onError("应用切到后台，语音识别已暂停")
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            slot.release()
        }
    }
}

/**
 * 系统是否设置了默认语音识别服务。
 *
 * Settings.Secure.VOICE_RECOGNITION_SERVICE 为空时，AOSP 的 SpeechRecognizerImpl
 * 会直接回调 ERROR_CLIENT(5)——此时调用系统识别没有任何意义。
 */
internal fun hasDefaultSystemRecognizer(context: android.content.Context): Boolean =
    !Settings.Secure.getString(context.contentResolver, "voice_recognition_service").isNullOrBlank() &&
        SpeechRecognizer.isRecognitionAvailable(context)

/** 当前这次识别用的 SpeechRecognizer；释放时先置空再取消，避免取消回调又被当成一次失败。 */
private class RecognizerSlot {
    var recognizer: SpeechRecognizer? = null

    fun release() {
        val current = recognizer ?: return
        recognizer = null
        runCatching { current.cancel() }
        runCatching { current.destroy() }
    }
}

private data class RecognitionCallbacks(
    val onPartial: (String) -> Unit,
    val onResult: (String) -> Unit,
    val onError: (String) -> Unit,
)

private fun errorText(code: Int): String = when (code) {
    SpeechRecognizer.ERROR_AUDIO -> "麦克风录音失败"
    SpeechRecognizer.ERROR_CLIENT ->
        "系统识别被中断或不可用。请在「语音识别」里改用第三方转写，或检查系统是否设置了默认语音识别服务"
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "没有麦克风权限"
    SpeechRecognizer.ERROR_NETWORK -> "语音识别网络连接失败"
    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "语音识别网络超时"
    SpeechRecognizer.ERROR_NO_MATCH -> "没有识别到内容"
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "语音识别服务正忙，请重试"
    SpeechRecognizer.ERROR_SERVER -> "语音识别服务异常"
    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "没有听到语音，再试一次"
    else -> "语音识别失败（$code）"
}
