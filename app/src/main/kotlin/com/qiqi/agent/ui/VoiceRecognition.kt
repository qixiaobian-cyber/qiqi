package com.qiqi.agent.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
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
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestActive by rememberUpdatedState(active)
    val latestRequestId by rememberUpdatedState(requestId)
    val latestUseSystem by rememberUpdatedState(useSystemRecognizer)
    val latestPermissionGranted by rememberUpdatedState(onPermissionGranted)
    val callbacks by rememberUpdatedState(RecognitionCallbacks(onPartial, onResult, onError))
    val recognizer = remember(context) {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else {
            null
        }
    }
    var pendingPermissionRequest by remember { mutableIntStateOf(0) }

    val beginRecognition = remember(recognizer, callbacks) {
        { id: Int ->
            if (recognizer == null) {
                callbacks.onError("设备没有可用的语音识别服务")
            } else {
                runCatching {
                    recognizer.cancel()
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.SIMPLIFIED_CHINESE.toLanguageTag())
                        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
                    }
                    recognizer.startListening(intent)
                }.onFailure { callbacks.onError("语音识别启动失败：${it.message ?: "未知错误"}") }
                id
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val id = pendingPermissionRequest
        pendingPermissionRequest = 0
        if (granted && latestActive && latestRequestId == id) {
            if (latestUseSystem) beginRecognition(id) else latestPermissionGranted()
        } else if (!granted && latestActive && latestRequestId == id) {
            callbacks.onError("需要麦克风权限才能使用语音输入")
        }
    }

    DisposableEffect(recognizer) {
        if (recognizer == null) return@DisposableEffect onDispose { }
        val listener = object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onError(error: Int) {
                if (latestActive) callbacks.onError(errorText(error))
            }
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                callbacks.onResult(text)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                callbacks.onPartial(text)
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        }
        recognizer.setRecognitionListener(listener)
        onDispose {
            runCatching { recognizer.cancel() }
            recognizer.destroy()
        }
    }

    LaunchedEffect(active, requestId, recognizer) {
        if (!active) {
            pendingPermissionRequest = 0
            runCatching { recognizer?.cancel() }
            return@LaunchedEffect
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            if (latestUseSystem) beginRecognition(requestId) else latestPermissionGranted()
        } else {
            pendingPermissionRequest = requestId
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    DisposableEffect(lifecycleOwner, recognizer) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && latestActive) {
                runCatching { recognizer?.cancel() }
                callbacks.onError("应用切到后台，语音识别已暂停")
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

private data class RecognitionCallbacks(
    val onPartial: (String) -> Unit,
    val onResult: (String) -> Unit,
    val onError: (String) -> Unit,
)

private fun errorText(code: Int): String = when (code) {
    SpeechRecognizer.ERROR_AUDIO -> "麦克风录音失败"
    SpeechRecognizer.ERROR_CLIENT -> "语音识别已停止"
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "没有麦克风权限"
    SpeechRecognizer.ERROR_NETWORK -> "语音识别网络连接失败"
    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "语音识别网络超时"
    SpeechRecognizer.ERROR_NO_MATCH -> "没有识别到内容"
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "语音识别服务正忙，请重试"
    SpeechRecognizer.ERROR_SERVER -> "语音识别服务异常"
    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "没有听到语音，再试一次"
    else -> "语音识别失败（$code）"
}
