package com.qiqi.agent.ui

/** 回复里出现的一个音频。 */
data class AudioClip(
    val label: String,
    /** 可以直接交给播放器的地址：本地文件路径或 http(s) URL。 */
    val source: String,
    /** 从回复里抽出来的歌词或描述行，播放页显示用。 */
    val lyric: String = "",
) {
    /**
     * 时长（秒）。标签写成「语音 8s」时能读出来，读不到返回 0。
     * 语音条靠它决定气泡宽度。
     */
    val seconds: Int
        get() = SECONDS.find(label)?.groupValues?.get(1)?.toIntOrNull() ?: 0

    /** 是否是一条语音。模型合成语音条时把标签写成「语音 Ns」。 */
    val isVoice: Boolean
        get() = label.contains("语音")

    private companion object {
        val SECONDS = Regex("""(\d{1,3})\s*s""")
    }
}

/**
 * 从回复文本里找出音频。
 *
 * 模型习惯写成 `![名字](路径.mp3)` 或直接贴 `.mp3` 链接。这些原本只是一行字，
 * 用户得自己去文件管理器里找；识别出来后渲染成可点的播放条。
 *
 * 纯函数，便于单测。
 */
object AudioDetector {

    private val AUDIO_EXT = listOf("mp3", "m4a", "wav", "ogg", "flac", "aac", "opus")

    /** Markdown 图片/链接语法：`![label](url)` 或 `[label](url)`。 */
    private val MD_LINK = Regex("""!?\[([^\]]*)]\(([^)\s]+)\)""")

    /** 裸链接。 */
    private val BARE_URL = Regex("""(https?://[^\s)\]）"]+)""")

    /** 裸路径：以音频扩展名结尾的一段非空白文本。 */
    private val BARE_PATH = Regex("""((?:[a-zA-Z0-9_\-./~]+)\.(?:mp3|m4a|wav|ogg|flac|aac|opus))""", RegexOption.IGNORE_CASE)

    fun detect(text: String): List<AudioClip> {
        if (text.isBlank()) return emptyList()
        val found = mutableListOf<AudioClip>()
        val seen = mutableSetOf<String>()

        // 已经被更具体的规则匹配过的区间要挖掉，
        // 否则 ![](a.mp3) 里的 a.mp3 又会被裸路径规则再匹配一次。
        val consumed = mutableListOf<IntRange>()

        fun add(label: String, source: String, range: IntRange?) {
            if (!isAudioPath(source)) return
            val key = source.trim()
            if (!seen.add(key)) {
                range?.let { consumed += it }
                return
            }
            found += AudioClip(
                label = label.ifBlank { key.substringAfterLast('/') },
                source = key,
                lyric = lyricNear(text, range),
            )
            range?.let { consumed += it }
        }

        MD_LINK.findAll(text).forEach { match ->
            add(match.groupValues[1], match.groupValues[2], match.range)
        }

        BARE_URL.findAll(text).forEach { match ->
            if (consumed.any { it.contains(match.range.first) }) return@forEach
            add("", match.groupValues[1], match.range)
        }

        BARE_PATH.findAll(text).forEach { match ->
            if (consumed.any { it.contains(match.range.first) }) return@forEach
            add("", match.groupValues[1], match.range)
        }

        return found
    }

    /**
     * 取音频标记前面最像「歌词」的一行。
     *
     * 只往前找，而且必须是被引用或带引号的——之前往后找，
     * 把「我做了这些：」这种正文当成了歌词。
     * 真正的歌词在 mp3 的 ID3 标签里，这里只是兜底。
     */
    private fun lyricNear(text: String, range: IntRange?): String {
        if (range == null) return ""
        val before = text.substring(0, range.first)
        val candidates = before.lines().reversed().take(3).map { it.trim() }

        val quoted = candidates.firstOrNull {
            it.startsWith(">") || it.startsWith("「") || it.startsWith("\"")
        } ?: return ""
        return quoted.removePrefix(">").trim().removeSurrounding("\"")
    }

    fun isAudioPath(source: String): Boolean {
        val cleaned = source.substringBefore('?').substringBefore('#').lowercase()
        return AUDIO_EXT.any { cleaned.endsWith(".$it") }
    }

    /** 把回复里指向音频的 Markdown 标记去掉，避免同一段内容既显示占位又显示播放条。 */
    fun stripAudioMarkup(text: String): String {
        var result = text
        MD_LINK.findAll(text).forEach { match ->
            if (isAudioPath(match.groupValues[2])) {
                result = result.replace(match.value, "")
            }
        }
        return result
    }
}
