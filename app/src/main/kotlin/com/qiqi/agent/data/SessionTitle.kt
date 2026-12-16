package com.qiqi.agent.data

/**
 * 把模型返回的标题收拾成能直接显示的样子。
 *
 * 模型很爱回「标题：xxx。」或者带引号、加粗、代码块，
 * 直接存进会话列表会显得很脏，所以统一在这里剥掉。
 */
object SessionTitle {

    const val MAX_LENGTH = 20

    fun clean(raw: String): String {
        var text = raw.trim()
        if (text.startsWith("```")) {
            text = text.removePrefix("```").removeSuffix("```")
        }
        // 只要第一行有内容的文字，模型的解释性段落一律不要
        text = text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        text = text.removePrefix("标题：").removePrefix("标题:")
        text = text.trim('"', '\'', '“', '”', '‘', '’', '「', '」', '《', '》', '*', '#', '`', ' ')
        text = text.trimEnd('。', '.', '，', ',', '！', '!', '？', '?', '；', ';')
        text = text.replace(Regex("\\s+"), " ").trim()
        if (text.codePointCount(0, text.length) <= MAX_LENGTH) return text
        // 按码点截，避免把 emoji 的代理对切一半
        return text.substring(0, text.offsetByCodePoints(0, MAX_LENGTH)).trimEnd()
    }
}
