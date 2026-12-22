package com.qiqi.agent.voice

import android.content.Context
import android.media.MediaPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * OpenAI 兼容的语音合成（/audio/speech）。
 *
 * 除了系统 TTS 和 Edge 之外，很多服务都提供同一条接口：
 * OpenAI、Groq、硅基流动、自建网关……只要地址、Key、模型、音色对上就能念。
 * 合成出 MP3 后用 MediaPlayer 播放，与 Edge 的播放方式一致。
 */
class OpenAiSpeaker(context: Context) {

    private val appContext = context.applicationContext
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    private var player: MediaPlayer? = null
    private val tempFiles = mutableListOf<File>()

    @Volatile
    var error: String? = null
        private set

    suspend fun speak(
        text: String,
        settings: VoiceSettings,
        onDone: () -> Unit,
    ): Boolean {
        val spoken = VoiceText.prepare(text)
        if (spoken.isBlank()) {
            onDone()
            return true
        }
        val pieces = VoiceText.chunk(spoken, max = 1200)
        val files = mutableListOf<File>()
        for (piece in pieces) {
            val bytes = synthesizeOne(piece, settings) ?: return false
            val file = File(appContext.cacheDir, "openai_tts_${UUID.randomUUID()}.mp3")
            withContext(Dispatchers.IO) { file.writeBytes(bytes) }
            tempFiles += file
            files += file
        }
        if (files.isEmpty()) return false
        withContext(Dispatchers.Main) { playQueue(files, 0, onDone) }
        return true
    }

    /** 合成到文件，供语音条复用同一个 OpenAI 兼容接口。 */
    suspend fun synthesizeToFile(
        text: String,
        settings: VoiceSettings,
        target: File,
    ): Boolean {
        val spoken = VoiceText.prepare(text)
        if (spoken.isBlank()) {
            error = "文本为空"
            return false
        }
        if (VoiceText.chunk(spoken, max = 1200).size > 1) {
            error = "语音条过长，请控制在 1200 字以内"
            return false
        }
        val bytes = synthesizeOne(spoken, settings) ?: return false
        return withContext(Dispatchers.IO) {
            runCatching {
                target.parentFile?.mkdirs()
                target.writeBytes(bytes)
                target.isFile && target.length() > 0L
            }.getOrElse {
                error = "保存语音文件失败：${it.message ?: "存储异常"}"
                false
            }
        }
    }

    private suspend fun synthesizeOne(text: String, settings: VoiceSettings): ByteArray? =
        withContext(Dispatchers.IO) {
            val base = settings.openaiBaseUrl.trim().trimEnd('/')
            if (base.isEmpty()) {
                error = "没有填写语音服务地址"
                return@withContext null
            }
            val url = if (base.endsWith("/audio/speech")) base else "$base/audio/speech"
            val body = JSONObject().apply {
                put("model", settings.openaiModel.ifBlank { "tts-1" })
                put("voice", settings.openaiVoice.ifBlank { "alloy" })
                put("input", text)
                put("response_format", "mp3")
                put("speed", settings.rate.toDouble().coerceIn(0.25, 4.0))
                if (settings.openaiInstructions.isNotBlank()) {
                    put("instructions", settings.openaiInstructions.trim())
                }
            }
            val request = Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .apply {
                    val key = settings.openaiApiKey.trim()
                    if (key.isNotEmpty()) header("Authorization", "Bearer $key")
                }
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            try {
                client.newCall(request).execute().use { response ->
                    val bytes = response.body?.bytes()
                    if (!response.isSuccessful || bytes == null || bytes.isEmpty()) {
                        val text = bytes?.toString(Charsets.UTF_8)?.take(200).orEmpty()
                        error = when (response.code) {
                            401, 403 -> "语音服务鉴权失败（${response.code}），检查 Key"
                            404 -> "语音服务地址不对（404）：$url"
                            else -> "语音合成失败（${response.code}）${text.ifBlank { "" }}"
                        }
                        return@withContext null
                    }
                    bytes
                }
            } catch (e: Exception) {
                error = "连不上语音服务：${e.message ?: "网络异常"}"
                null
            }
        }

    private fun playQueue(files: List<File>, index: Int, onDone: () -> Unit) {
        if (index >= files.size) {
            onDone()
            clearTemp()
            return
        }
        val mp = MediaPlayer()
        player = mp
        try {
            mp.setDataSource(files[index].absolutePath)
            mp.setOnCompletionListener {
                mp.release()
                if (player === mp) player = null
                playQueue(files, index + 1, onDone)
            }
            mp.setOnErrorListener { _, what, extra ->
                error = "播放失败（$what/$extra）"
                mp.release()
                if (player === mp) player = null
                onDone()
                clearTemp()
                true
            }
            mp.prepare()
            mp.start()
        } catch (e: Exception) {
            error = "播放失败：${e.message}"
            mp.release()
            if (player === mp) player = null
            onDone()
            clearTemp()
        }
    }

    fun stop() {
        player?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        player = null
        clearTemp()
    }

    private fun clearTemp() {
        tempFiles.forEach { runCatching { it.delete() } }
        tempFiles.clear()
    }

    fun release() {
        stop()
    }
}
