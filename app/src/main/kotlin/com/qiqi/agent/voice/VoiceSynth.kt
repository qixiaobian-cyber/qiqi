package com.qiqi.agent.voice

import android.content.Context
import com.qiqi.agent.voice.EdgeSpeaker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * 把文本合成成语音文件，供 AI 发语音条。
 *
 * [Speaker] 和 [EdgeSpeaker] 都是「合成完立刻播」，语音条需要的正好相反：
 * 先落成文件、挂到消息上、由用户自己点播放。所以单独走一条路径。
 */
class VoiceSynth(private val context: Context) {

    private val appContext = context.applicationContext
    private val openAiSpeaker = OpenAiSpeaker(appContext)

    data class Result(val file: File?, val error: String?)

    /**
     * 合成成 mp3。失败时 [Result.file] 为 null。
     *
     * 系统 TTS 在 Android 上不提供「合成到文件」的公开接口，强行调用会写出空文件；
     * 因此系统语音模式下发语音条时回退到 Edge 合成 mp3，不改用户的朗读设置。
     */
    suspend fun synthesize(text: String, settings: VoiceSettings): Result = withContext(Dispatchers.IO) {
        val spoken = VoiceText.prepare(text)
        if (spoken.isBlank()) return@withContext Result(null, "文本为空")

        val engine = synthesisEngine(settings.engine)
        val dir = File(appContext.filesDir, "voice").apply { mkdirs() }
        val out = File(dir, "voice_${UUID.randomUUID()}.mp3")

        val ok = runCatching {
            when (engine) {
                VoiceEngine.EDGE -> EdgeSpeaker(appContext).synthesizeToFile(
                    text = spoken,
                    voice = settings.edgeVoice,
                    rate = settings.rate,
                    pitch = settings.pitch,
                    target = out,
                )
                VoiceEngine.OPENAI -> openAiSpeaker.synthesizeToFile(
                    text = spoken,
                    settings = settings,
                    target = out,
                )
                VoiceEngine.SYSTEM -> false
            }
        }.getOrElse { false }

        if (!ok || !out.isFile || out.length() == 0L) {
            out.delete()
            val reason = if (engine == VoiceEngine.OPENAI) openAiSpeaker.error else null
            return@withContext Result(null, reason ?: "语音合成失败，请检查网络和引擎设置")
        }

        // 原文存成同名 .txt。语音条是合成出来的，文字本来就在手上，
        // 「转文字」直接读它就行，不需要跑语音识别。
        VoiceTranscript.write(out, text)

        Result(out, null)
    }

    /** 语音条对应的文字稿文件（与 mp3 同目录同名，扩展名换成 .txt）。 */
    fun transcriptOf(audio: File): File = VoiceTranscript.fileFor(audio)

    /** 读回语音条的文字稿。没有或为空时返回 null。 */
    fun transcript(audio: File): String? = VoiceTranscript.read(audio)

    /** 语音条时长，秒。读不出来返回 0。 */
    fun durationSeconds(file: File): Int = runCatching {
        val player = android.media.MediaPlayer()
        try {
            player.setDataSource(file.absolutePath)
            player.prepare()
            (player.duration / 1000).coerceAtLeast(1)
        } finally {
            player.release()
        }
    }.getOrDefault(0)
}

/** 语音条只能导出 mp3：用户选系统朗读时用 Edge 合成，不修改朗读偏好。 */
internal fun synthesisEngine(engine: VoiceEngine): VoiceEngine =
    if (engine == VoiceEngine.SYSTEM) VoiceEngine.EDGE else engine
