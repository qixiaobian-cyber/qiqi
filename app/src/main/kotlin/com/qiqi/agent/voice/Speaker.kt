package com.qiqi.agent.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 把回复念出来。
 *
 * 念之前必须把 Markdown 洗掉：星号、井号、反引号、链接地址念出来只是噪音，
 * 代码块更是没法听——直接跳过并说明跳过，比逐字符念花括号有用。
 */
class Speaker(context: Context) {

    private val appContext = context.applicationContext

    private var tts: TextToSpeech? = null
    private var ready = false
    private val starting = AtomicBoolean(false)

    /** 初始化失败的原因，供界面提示。 */
    @Volatile
    var error: String? = null
        private set

    private fun ensureEngine(): TextToSpeech? {
        tts?.let { return it }
        if (!starting.compareAndSet(false, true)) return null
        val engine = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ready = true
                error = null
            } else {
                error = "系统语音引擎初始化失败（状态码 $status）"
                ready = false
            }
        }
        tts = engine
        return engine
    }

    fun speak(text: String, settings: VoiceSettings, onDone: (() -> Unit)? = null) {
        val spoken = VoiceText.prepare(text)
        if (spoken.isBlank()) {
            onDone?.invoke()
            return
        }
        val engine = ensureEngine() ?: run {
            onDone?.invoke()
            return
        }
        engine.setSpeechRate(settings.rate)
        engine.setPitch(settings.pitch)
        // 回复都是中文，固定中文语音；引擎没装中文包时会回退到默认语音
        engine.language = Locale.SIMPLIFIED_CHINESE

        val id = UUID.randomUUID().toString()
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                if (utteranceId == id) onDone?.invoke()
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (utteranceId == id) onDone?.invoke()
            }
        })
        // 超长文本一次性提交在部分引擎上会被截断，按句切块排队更稳
        VoiceText.chunk(spoken).forEachIndexed { index, piece ->
            engine.speak(
                piece,
                if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD,
                null,
                if (index == 0) id else "$id-$index",
            )
        }
    }

    fun stop() {
        tts?.stop()
    }

    fun release() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
        starting.set(false)
    }
}

/** 把回复整理成适合朗读的文本。纯函数，便于单测。 */
object VoiceText {

    private const val MAX_CHUNK = 300

    /**
     * 洗掉 Markdown 与代码，留下能听懂的话。
     *
     * 代码块替换为一句提示而不是删除：直接删掉会让上下文断裂，
     * 用户听到「然后运行」后面什么都没有，会以为是漏念了。
     */
    fun prepare(raw: String): String {
        var text = raw

        text = text.replace(Regex("```[\\s\\S]*?```"), "（这里有一段代码，略过）")
        text = text.replace(Regex("`([^`\\n]+)`"), "$1")
        text = text.replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), "")
        text = text.replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
        text = text.replace(Regex("(?m)^\\s{0,3}#{1,6}\\s*"), "")
        text = text.replace(Regex("(?m)^\\s*[-*+]\\s+"), "")
        text = text.replace(Regex("(?m)^\\s*\\d+[.)]\\s+"), "")
        text = text.replace(Regex("(?m)^\\s*>\\s?"), "")
        text = text.replace(Regex("(?m)^\\s*[-*_]{3,}\\s*$"), "")
        text = text.replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
        text = text.replace(Regex("(?<!\\*)\\*([^*\\n]+)\\*(?!\\*)"), "$1")
        text = text.replace(Regex("__([^_]+)__"), "$1")
        text = text.replace(Regex("~~([^~]+)~~"), "$1")
        // 表格竖线换成停顿；行首行尾的竖线不该留标点，否则念出来是「逗号 名称 逗号」
        text = text.replace(Regex("(?m)^[ \\t]*\\|"), "")
        text = text.replace(Regex("(?m)\\|[ \\t]*$"), "")
        text = text.replace("|", "，")
        text = text.replace(Regex("\\s*([，。！？；：、])\\s*"), "$1")
        text = text.replace(Regex("[ \\t]+"), " ")
        text = text.replace(Regex("\\n{2,}"), "\n")

        return text.trim()
    }

    /** 按句子切成不超过 [MAX_CHUNK] 的片段，避免单次提交过长被引擎截断。 */
    fun chunk(text: String, max: Int = MAX_CHUNK): List<String> {
        if (text.length <= max) return listOf(text)
        val pieces = mutableListOf<String>()
        val builder = StringBuilder()
        for (sentence in text.split(Regex("(?<=[。！？；.!?;\\n])"))) {
            if (sentence.isBlank()) continue
            if (builder.length + sentence.length > max && builder.isNotEmpty()) {
                pieces += builder.toString().trim()
                builder.clear()
            }
            if (sentence.length > max) {
                sentence.chunked(max).forEach { pieces += it.trim() }
            } else {
                builder.append(sentence)
            }
        }
        if (builder.isNotBlank()) pieces += builder.toString().trim()
        return pieces.filter { it.isNotBlank() }
    }
}
