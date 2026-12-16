package com.qiqi.agent.voice

import java.io.File

/**
 * 语音条的文字稿。
 *
 * 语音条是 TTS 合成出来的，原文在合成那一刻就在手上，所以「转文字」不需要
 * 跑语音识别——把原文存成音频旁边的 .txt，要用时读回来就行。这样既准确
 * （没有识别错误），也离线可用。
 *
 * 独立成对象是为了可测：不碰 Android Context。
 */
object VoiceTranscript {

    /** 与音频同目录、同文件名，扩展名换成 .txt。 */
    fun fileFor(audio: File): File =
        File(audio.parentFile, audio.nameWithoutExtension + ".txt")

    /** 写入文字稿。失败时静默——文字稿只是附加信息，不该让合成整体失败。 */
    fun write(audio: File, text: String) {
        runCatching { fileFor(audio).writeText(text) }
    }

    /** 读回文字稿。文件不存在或内容为空时返回 null。 */
    fun read(audio: File): String? = runCatching {
        val file = fileFor(audio)
        if (!file.isFile) null else file.readText().trim().ifBlank { null }
    }.getOrNull()
}
