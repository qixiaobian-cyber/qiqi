package com.qiqi.agent.memory

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * 长期记忆：一个 Markdown 文件。
 *
 * 刻意不用数据库：用户要能直接读、直接改、直接备份。结构约定是
 * `# 核心记忆` 段放必须每次注入的内容，其余按需检索。
 */
class MemoryStore(private val file: File) {

    /** 单次注入的字符上限，避免记忆膨胀后挤占上下文。 */
    private val budget = 4000

    data class Snapshot(
        val content: String,
        val revision: String,
    )

    fun read(): Snapshot {
        if (!file.exists()) return Snapshot("", revisionOf(""))
        val text = runCatching { file.readText() }.getOrElse { "" }
        return Snapshot(text, revisionOf(text))
    }

    /**
     * 写入。带 revision 校验：并发修改时返回失败而不是覆盖别人的改动。
     *
     * @param expectedRevision 读取时拿到的 revision；传 null 表示不校验（覆盖写）
     */
    fun write(content: String, expectedRevision: String?): Result<Unit> {
        if (expectedRevision != null) {
            val current = revisionOf(read().content)
            if (current != expectedRevision) {
                return Result.failure(
                    IllegalStateException(
                        "记忆已被其他操作修改，请重新读取后再写。当前 revision=$current"
                    )
                )
            }
        }
        return runCatching {
            file.parentFile?.mkdirs()
            // 原子写：先写临时文件再替换，避免写一半崩溃留下损坏内容
            val temp = File(file.parentFile, "${file.name}.tmp")
            temp.writeText(content)
            Files.move(
                temp.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }

    /**
     * 生成注入系统提示的内容。
     *
     * 只取「核心记忆」段；没有该标题时返回空——不自动注入全文，
     * 否则记忆一长就会把上下文吃光。
     */
    fun promptContext(): String {
        val text = read().content
        if (text.isBlank()) return ""
        val core = extractCoreSection(text) ?: return ""
        if (core.isBlank()) return ""
        val clipped = if (core.length > budget) core.take(budget) + "\n…（已截断）" else core
        return "关于用户与过往对话的记忆：\n$clipped"
    }

    private fun extractCoreSection(text: String): String? {
        val lines = text.lines()
        val start = lines.indexOfFirst {
            it.trimStart().startsWith("#") && it.contains("核心记忆")
        }
        if (start < 0) return null
        val startLevel = lines[start].takeWhile { it == '#' }.length
        val body = StringBuilder()
        for (i in start + 1 until lines.size) {
            val line = lines[i]
            val level = line.takeWhile { it == '#' }.length
            // 遇到同级或更高级标题即结束
            if (level in 1..startLevel && line.trimStart().startsWith("#")) break
            body.appendLine(line)
        }
        return body.toString().trim()
    }

    private fun revisionOf(content: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(content.toByteArray())
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }
}
