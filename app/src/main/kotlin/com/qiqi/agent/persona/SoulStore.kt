package com.qiqi.agent.persona

import java.io.File

/**
 * Soul：从长期对话里沉淀出来的人格画像。
 *
 * 和记忆的区别：记忆记的是「事实」（用户叫什么、喜欢什么），
 * Soul 记的是「相处方式」（怎么说话、什么脾气、什么习惯）。
 * 两者分开存，因为注入提示时语气比事实更影响回复风格。
 */
data class Soul(
    /** 一句话概括这个 Bot 的性格。 */
    val summary: String = "",
    /** 分条的性格特征。 */
    val traits: List<String> = emptyList(),
    /** 说话风格，例如「简短、直接、偶尔开玩笑」。 */
    val tone: String = "",
    /** 最近一次沉淀的时间。 */
    val updatedAt: Long = 0,
    /** 已经沉淀过多少轮对话。 */
    val basedOnTurns: Int = 0,
) {
    val isEmpty: Boolean get() = summary.isBlank() && traits.isEmpty() && tone.isBlank()

    fun toPromptSection(): String {
        if (isEmpty) return ""
        return buildString {
            appendLine("你与这个用户相处下来形成的人格：")
            if (summary.isNotBlank()) appendLine("- 概括：$summary")
            if (tone.isNotBlank()) appendLine("- 说话方式：$tone")
            if (traits.isNotEmpty()) {
                appendLine("- 特征：${traits.joinToString("；")}")
            }
        }
    }
}

/**
 * Soul 的存取。
 *
 * 存成纯文本而不是 JSON：用户可能想直接改，或者看一眼到底总结成了什么。
 * 格式故意做得像 Markdown 清单，人改起来也不容易改坏。
 */
class SoulStore(private val file: File) {

    fun load(): Soul {
        if (!file.exists()) return Soul()
        val text = runCatching { file.readText() }.getOrNull() ?: return Soul()
        return parse(text)
    }

    fun save(soul: Soul) {
        file.parentFile?.mkdirs()
        file.writeText(render(soul))
    }

    fun clear() {
        if (file.exists()) file.delete()
    }

    fun parse(text: String): Soul {
        var summary = ""
        var tone = ""
        val traits = mutableListOf<String>()
        var updatedAt = 0L
        var turns = 0

        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            when {
                line.startsWith("- 概括：") -> summary = line.removePrefix("- 概括：").trim()
                line.startsWith("- 说话方式：") -> tone = line.removePrefix("- 说话方式：").trim()
                line.startsWith("- 特征：") ->
                    traits += line.removePrefix("- 特征：").split("；")
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                line.startsWith("更新于：") -> updatedAt = line.removePrefix("更新于：").trim().toLongOrNull() ?: 0
                line.startsWith("基于对话轮数：") ->
                    turns = line.removePrefix("基于对话轮数：").trim().toIntOrNull() ?: 0
            }
        }
        return Soul(summary = summary, traits = traits, tone = tone, updatedAt = updatedAt, basedOnTurns = turns)
    }

    private fun render(soul: Soul): String = buildString {
        appendLine("# Soul")
        appendLine()
        appendLine("更新于：${soul.updatedAt}")
        appendLine("基于对话轮数：${soul.basedOnTurns}")
        appendLine()
        if (soul.summary.isNotBlank()) appendLine("- 概括：${soul.summary}")
        if (soul.tone.isNotBlank()) appendLine("- 说话方式：${soul.tone}")
        if (soul.traits.isNotEmpty()) appendLine("- 特征：${soul.traits.joinToString("；")}")
    }

    /**
     * 要不要沉淀。
     *
     * 每轮都总结既费 token 又会把人格磨平，所以隔一段对话才做一次；
     * 用户也可以随时手动触发。
     */
    fun shouldDistill(completedTurns: Int, current: Soul, every: Int = 10): Boolean {
        if (current.isEmpty) return completedTurns >= 3
        return completedTurns - current.basedOnTurns >= every
    }
}
