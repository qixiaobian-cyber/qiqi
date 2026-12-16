package com.qiqi.agent.tools.fs

import com.qiqi.agent.core.tool.Tool
import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolSpec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** 单次工具输出的字符上限，避免一次读取撑爆上下文。 */
private const val MAX_OUTPUT_CHARS = 30_000

internal fun JsonObject.stringArg(name: String): String? =
    this[name]?.jsonPrimitive?.contentOrNull

internal fun JsonObject.intArg(name: String): Int? =
    this[name]?.jsonPrimitive?.intOrNull

internal fun parseArgs(raw: String): JsonObject =
    if (raw.isBlank()) buildJsonObject { } else Json.parseToJsonElement(raw).jsonObject

internal fun truncate(text: String, limit: Int = MAX_OUTPUT_CHARS): String =
    if (text.length <= limit) text else text.take(limit) + "\n…（已截断，共 ${text.length} 字符）"

private fun schema(build: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): JsonObject =
    buildJsonObject {
        put("type", "object")
        putJsonObject("properties") { build() }
        put("additionalProperties", false)
    }

private fun property(
    builder: kotlinx.serialization.json.JsonObjectBuilder,
    name: String,
    type: String,
    description: String,
) {
    builder.putJsonObject(name) {
        put("type", type)
        put("description", description)
    }
}

class ReadFileTool(private val sandbox: Sandbox) : Tool {
    override val spec = ToolSpec(
        name = "read_file",
        description = "读取工作区内一个文本文件的内容。路径相对工作区根目录。",
        parameters = schema {
            property(this, "path", "string", "文件路径，相对工作区")
            property(this, "offset", "integer", "从第几个字符开始读，默认 0")
        },
        risk = ToolRisk.READ_ONLY,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val args = parseArgs(arguments)
        val path = args.stringArg("path") ?: return err("缺少参数 path")
        val file = sandbox.resolve(path)
        if (!file.exists()) return err("文件不存在：$path")
        if (file.isDirectory) return err("$path 是目录，请用 list_dir")
        val text = file.readText()
        val offset = args.intArg("offset") ?: 0
        val slice = if (offset in 1 until text.length) text.substring(offset) else text
        return ToolResult("", truncate(slice))
    }
}

class WriteFileTool(private val sandbox: Sandbox) : Tool {
    override val spec = ToolSpec(
        name = "write_file",
        description = "把内容写入工作区内的文件，会覆盖已有内容。父目录不存在时自动创建。",
        parameters = schema {
            property(this, "path", "string", "文件路径，相对工作区")
            property(this, "content", "string", "要写入的完整内容")
        },
        risk = ToolRisk.SENSITIVE_WRITE,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val args = parseArgs(arguments)
        val path = args.stringArg("path") ?: return err("缺少参数 path")
        val content = args.stringArg("content") ?: return err("缺少参数 content")
        val file = sandbox.resolveForWrite(path)
        file.writeText(content)
        return ToolResult("", "已写入 ${sandbox.relative(file)}（${content.length} 字符）")
    }
}

class EditFileTool(private val sandbox: Sandbox) : Tool {
    override val spec = ToolSpec(
        name = "edit_file",
        description = "对工作区内的文件做精确字符串替换。old_string 必须在文件中唯一出现，否则拒绝执行。",
        parameters = schema {
            property(this, "path", "string", "文件路径，相对工作区")
            property(this, "old_string", "string", "要被替换的原文，需唯一")
            property(this, "new_string", "string", "替换后的内容")
        },
        risk = ToolRisk.SENSITIVE_WRITE,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val args = parseArgs(arguments)
        val path = args.stringArg("path") ?: return err("缺少参数 path")
        val oldString = args.stringArg("old_string") ?: return err("缺少参数 old_string")
        val newString = args.stringArg("new_string") ?: return err("缺少参数 new_string")

        val file = sandbox.resolve(path)
        if (!file.exists()) return err("文件不存在：$path")
        val text = file.readText()
        val occurrences = text.windowed(oldString.length).count { it == oldString }
        if (occurrences == 0) return err("未找到要替换的内容，请先 read_file 确认原文")
        if (occurrences > 1) return err("要替换的内容出现 $occurrences 次，请提供更多上下文使其唯一")

        file.writeText(text.replace(oldString, newString))
        return ToolResult("", "已修改 ${sandbox.relative(file)}")
    }
}

class ListDirTool(private val sandbox: Sandbox) : Tool {
    override val spec = ToolSpec(
        name = "list_dir",
        description = "列出工作区内某个目录下的文件和子目录。",
        parameters = schema {
            property(this, "path", "string", "目录路径，相对工作区，默认为根目录")
        },
        risk = ToolRisk.READ_ONLY,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val args = parseArgs(arguments)
        val path = args.stringArg("path")?.takeIf { it.isNotBlank() } ?: "."
        val dir = sandbox.resolve(path)
        if (!dir.exists()) return err("目录不存在：$path")
        if (!dir.isDirectory) return err("$path 不是目录")

        val entries = dir.listFiles().orEmpty().sortedWith(
            compareBy({ !it.isDirectory }, { it.name })
        )
        if (entries.isEmpty()) return ToolResult("", "目录为空")
        val listing = entries.joinToString("\n") { entry ->
            val suffix = if (entry.isDirectory) "/" else ""
            val size = if (entry.isFile) " (${entry.length()} B)" else ""
            entry.name + suffix + size
        }
        return ToolResult("", truncate(listing))
    }
}

class GrepTool(private val sandbox: Sandbox) : Tool {
    override val spec = ToolSpec(
        name = "grep",
        description = "在工作区文件中按正则搜索文本，返回匹配的文件名、行号与内容。",
        parameters = schema {
            property(this, "pattern", "string", "正则表达式")
            property(this, "path", "string", "搜索起点目录，相对工作区，默认根目录")
            property(this, "max_results", "integer", "最多返回多少条，默认 50")
        },
        risk = ToolRisk.READ_ONLY,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val args = parseArgs(arguments)
        val patternText = args.stringArg("pattern") ?: return err("缺少参数 pattern")
        val regex = runCatching { Regex(patternText) }.getOrElse {
            return err("正则表达式无效：${it.message}")
        }
        val start = sandbox.resolve(args.stringArg("path")?.takeIf { it.isNotBlank() } ?: ".")
        val limit = (args.intArg("max_results") ?: 50).coerceIn(1, 500)

        val hits = mutableListOf<String>()
        val files = start.walkTopDown()
            .onEnter { it.name != ".git" && it.name != "node_modules" }
            .filter { it.isFile && it.length() < 2_000_000 }
            .take(5_000)

        for (file in files) {
            if (hits.size >= limit) break
            val lines = runCatching { file.readLines() }.getOrNull() ?: continue
            lines.forEachIndexed { index, line ->
                if (hits.size < limit && regex.containsMatchIn(line)) {
                    hits += "${sandbox.relative(file)}:${index + 1}: ${line.take(200)}"
                }
            }
        }

        return if (hits.isEmpty()) ToolResult("", "没有匹配项")
        else ToolResult("", truncate(hits.joinToString("\n")))
    }
}

private fun err(message: String) = ToolResult("", message, isError = true)
