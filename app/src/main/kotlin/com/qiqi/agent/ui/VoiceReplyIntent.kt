package com.qiqi.agent.ui

/** 用户这句话是否明确想听 Bot 的声音/发语音条（而不是单纯要文字回复）。 */
internal fun requestsVoiceReply(text: String): Boolean {
    val raw = text.trim()
    if (raw.isEmpty()) return false
    val patterns = listOf(
        Regex("(发|回|来|整|生成|给)(一?[条个段])?(语音条|语音)"),
        Regex("(想听|要听|让我听|给我听).{0,18}(声音|念|读|说|叫|唱)"),
        Regex("(念|读|说|唱)给我听"),
        Regex("用语音.{0,10}(说|回|叫|念|聊)"),
    )
    return patterns.any { it.containsMatchIn(raw) }
}

/** 把回复里的动作旁白括号去掉，只留适合念出来的正文；全被去掉时退回原文。 */
internal fun voiceScriptFromReply(raw: String): String {
    val withoutActions = raw
        .replace(Regex("（[^）]{1,120}）"), " ")
        .replace(Regex("\\([^)]{1,120}\\)"), " ")
        .replace(Regex("[ \\t]+"), " ")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
    val cleaned = withoutActions.trim().trim('，', ',', '。', '、')
    return cleaned.ifBlank { raw.trim() }
}