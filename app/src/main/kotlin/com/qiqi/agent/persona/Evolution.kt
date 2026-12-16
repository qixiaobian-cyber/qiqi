package com.qiqi.agent.persona

/**
 * 一个 Bot 的两份可进化文档。
 *
 * Soul 记「怎么相处」：语气、脾气、习惯。Memory 记「事实」：用户是谁、在做什么、
 * 有哪些长期有效的背景。两者分开的理由与注入顺序不同——语气影响每一句话，
 * 必须先被看到；事实只在相关时才用得上。
 *
 * 这里的职责只有「提示词 + 解析 + 合并」三件纯函数，便于单独测试；
 * 调模型和落盘由调用方负责。
 */
object Evolution {

    // ---------- Soul ----------

    /**
     * 提炼人格的提示词。
     *
     * 明确排除用户信息与对话流水：那些属于记忆，混进 Soul 会让语气段越来越长、
     * 越来越像摘要，最后失去对回复风格的影响。
     */
    fun soulPrompt(transcript: String): String = """
        从下面这段对话里总结这个 AI 助手的「人格」，不要总结用户信息、不要复述对话内容。
        只写它怎么说话、什么脾气、和这个用户相处时的习惯。
        输出严格用这三行，没有内容的行留空：
        概括：<一句话>
        说话方式：<风格，例如 简短直接、偶尔开玩笑>
        特征：<分号分隔的 2-4 条>

        对话：
        $transcript
    """.trimIndent()

    /** 解析模型返回的三行格式。容忍前后多余的说明文字与列表符号。 */
    fun parseSoulReply(text: String, turns: Int, now: Long = System.currentTimeMillis()): Soul {
        var summary = ""
        var tone = ""
        var traits = emptyList<String>()

        text.lines().forEach { raw ->
            val line = raw.trim().removePrefix("-").trim()
            when {
                line.startsWith("概括") -> summary = afterColon(line)
                line.startsWith("说话方式") -> tone = afterColon(line)
                line.startsWith("特征") -> traits = afterColon(line)
                    .split("；", ";")
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
            }
        }
        return Soul(summary = summary, tone = tone, traits = traits, updatedAt = now, basedOnTurns = turns)
    }

    /**
     * 取冒号之后的内容。全角、半角都要试，
     * 但不能串成两次 substringAfter——第二次找不到冒号时会把结果清空。
     */
    private fun afterColon(line: String): String {
        val full = line.indexOf('：')
        val half = line.indexOf(':')
        val cut = when {
            full >= 0 && half >= 0 -> minOf(full, half)
            full >= 0 -> full
            half >= 0 -> half
            else -> return ""
        }
        return line.substring(cut + 1).trim()
    }

    // ---------- Memory ----------

    /**
     * 提炼记忆的提示词。
     *
     * 要求只输出「核心记忆」段的条目，并且带上已有内容：没有已有内容做参照，
     * 模型每次都会重写一遍，越写越散；给它看现状才能做增量。
     */
    fun memoryPrompt(transcript: String, existing: String): String = """
        从下面这段对话里提取值得长期记住的「事实」，不要写人格、不要写寒暄。
        只收这类内容：用户的身份与背景、长期偏好、正在做的项目、明确的约定与禁忌。
        一次性安排、临时任务、已经过期的信息不要收。
        输出格式：每行一条，以「- 」开头，一条一句话。不要输出标题、编号或其他文字。

        已有的核心记忆（可修正、可补充，重复的不要重写）：
        ${existing.ifBlank { "（空）" }}

        对话：
        $transcript
    """.trimIndent()

    /**
     * 把模型返回的条目整理成干净的列表。
     *
     * 模型经常带出代码块、标题或解释性句子，这里只留列表行，并去掉空条目。
     */
    fun parseMemoryBullets(text: String): List<String> = text.lines()
        .map { it.trim() }
        .filter { it.startsWith("-") || it.startsWith("•") }
        .map { it.removePrefix("-").removePrefix("•").trim() }
        .filter { it.isNotBlank() }
        .distinct()

    /**
     * 把新条目合并进已有记忆文档。
     *
     * 只改写「# 核心记忆」标题下那段连续的列表，其余内容（子标题、其他分类、
     * 用户手写的段落）原样保留。合并是并集，不清空：模型某次漏掉的旧条目
     * 不该因此消失。
     */
    fun mergeMemory(existing: String, bullets: List<String>): String {
        val lines = if (existing.isBlank()) mutableListOf() else existing.lines().toMutableList()
        val headingIndex = lines.indexOfFirst {
            it.trimStart().startsWith("#") && it.contains("核心记忆")
        }

        val oldBullets = if (headingIndex < 0) emptyList() else collectBullets(lines, headingIndex)
        val merged = (oldBullets + bullets)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

        if (headingIndex < 0) {
            val head = buildString {
                appendLine("# 核心记忆")
                appendLine()
                merged.forEach { appendLine("- $it") }
            }.trimEnd()
            return if (lines.isEmpty()) head + "\n" else lines.joinToString("\n").trimEnd() + "\n\n" + head + "\n"
        }

        // 标题后面紧跟的空行与连续列表行属于这一段，整体替换；遇到子标题或正文就停
        var start = headingIndex + 1
        while (start < lines.size && lines[start].isBlank()) start++
        var end = start
        while (end < lines.size) {
            val line = lines[end].trim()
            if (line.startsWith("#")) break
            if (line.isNotEmpty() && !line.startsWith("-") && !line.startsWith("•")) break
            end++
        }
        // 尾部空行留着，避免与后面的段落粘在一起
        while (end > start && lines[end - 1].isBlank()) end--

        val replacement = buildList {
            add("")
            merged.forEach { add("- $it") }
            add("")
        }
        val result = lines.subList(0, headingIndex + 1) + replacement + lines.drop(end)
        return result.joinToString("\n").trimEnd() + "\n"
    }

    /** 取「核心记忆」标题下那段连续列表的条目。 */
    private fun collectBullets(lines: List<String>, headingIndex: Int): List<String> {
        val out = mutableListOf<String>()
        var i = headingIndex + 1
        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.startsWith("#")) break
            if (line.isNotEmpty() && !line.startsWith("-") && !line.startsWith("•")) break
            if (line.startsWith("-") || line.startsWith("•")) {
                out += line.removePrefix("-").removePrefix("•").trim()
            }
            i++
        }
        return out.filter { it.isNotBlank() }
    }
}
