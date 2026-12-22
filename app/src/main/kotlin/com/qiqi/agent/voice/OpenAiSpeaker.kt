package com.qiqi.agent.voice

import android.content.Context
import android.media.MediaPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * OpenAI 兼容的语音合成（/audio/speech）。
 *
 * 除了系统 TTS 和 Edge 之外，很多服务都提供同一条接口：
 * OpenAI、Groq、硅基流动、自建网关……只要地址、Key、模型、音色对上就能念。
 * 合成出 MP3 后用 MediaPlayer 播放，与 Edge 的播放方式一致。
 */
class OpenAiSpeaker(context: Context) {

    private val appContext = context.applicationContext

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
            val output = VoiceTts.synthesize(text, settings)
            if (output.bytes == null) {
                error = output.error ?: "语音合成失败"
                return@withContext null
            }
            output.bytes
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
