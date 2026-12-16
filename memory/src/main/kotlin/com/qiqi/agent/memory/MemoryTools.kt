package com.qiqi.agent.memory

import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.core.tool.Tool
import com.qiqi.agent.core.tool.ToolRegistry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

private fun parseArgs(raw: String) =
    runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrElse { buildJsonObject { } }

/** 读取记忆全文，用于模型核对细节。 */
class MemoryReadTool(private val store: MemoryStore) : Tool {
    override val spec = ToolSpec(
        name = "memory_read",
        description = "读取长期记忆的完整内容。记忆是一份 Markdown 文件，记录了关于用户的事实。",
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") { }
            put("additionalProperties", false)
        },
        risk = ToolRisk.READ_ONLY,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val snapshot = store.read()
        if (snapshot.content.isBlank()) {
            return ToolResult("", "记忆还是空的。用 memory_write 记录值得长期记住的事。")
        }
        return ToolResult("", "revision: ${snapshot.revision}\n\n${snapshot.content}")
    }
}

/**
 * 写入记忆。
 *
 * 要求传 revision 是为了防并发覆盖：模型读到的是旧版本、用户同时手改了文件，
 * 直接写会把用户的改动抹掉。
 */
class MemoryWriteTool(private val store: MemoryStore) : Tool {
    override val spec = ToolSpec(
        name = "memory_write",
        description = "覆盖写入长期记忆。必须先 memory_read 拿到 revision 再写，" +
            "否则会因版本冲突失败。只记录值得长期保留的事实（偏好、习惯、重要背景），不要记流水账。",
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("content") {
                    put("type", "string")
                    put("description", "完整的新内容（Markdown）")
                }
                putJsonObject("revision") {
                    put("type", "string")
                    put("description", "memory_read 返回的 revision")
                }
            }
            put("required", buildJsonArray { add(JsonPrimitive("content")) })
            put("additionalProperties", false)
        },
        risk = ToolRisk.SENSITIVE_WRITE,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val args = parseArgs(arguments)
        val content = args["content"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult("", "缺少参数 content", isError = true)
        val revision = args["revision"]?.jsonPrimitive?.contentOrNull

        return store.write(content, revision).fold(
            onSuccess = { ToolResult("", "记忆已更新（${content.length} 字符）") },
            onFailure = { ToolResult("", it.message ?: "写入失败", isError = true) },
        )
    }
}

object MemoryTools {
    fun registry(store: MemoryStore): ToolRegistry =
        ToolRegistry(listOf(MemoryReadTool(store), MemoryWriteTool(store)))
}
