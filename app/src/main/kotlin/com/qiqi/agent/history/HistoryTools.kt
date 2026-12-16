package com.qiqi.agent.history

import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.core.tool.Tool
import com.qiqi.agent.core.tool.ToolRegistry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

private fun parseArgs(raw: String): JsonObject =
    runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrElse { buildJsonObject { } }

private fun JsonObject.str(key: String): String? =
    this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

private fun JsonObject.int(key: String): Int? =
    runCatching { this[key]?.jsonPrimitive?.intOrNull }.getOrNull()

/**
 * 在历史对话里搜关键词。
 *
 * 只搜当前 Bot 自己的会话——别的 Bot 说过的话不该被它看见。具体检索交给
 * [HistoryIndex]（SQLite 索引），这里只负责参数校验与结果格式化。
 * 返回的是片段而不是整段对话：整段塞进上下文既贵又容易跑题。
 */
class SearchHistoryTool(
    private val search: suspend (query: String, limit: Int) -> List<HistoryIndex.Hit>,
) : Tool {

    override val spec = ToolSpec(
        name = "search_history",
        description = "在历史对话里搜索关键词，返回会话标题和匹配到的片段。" +
            "用户说「之前聊过」「上次那个」「你还记得吗」这类话时用它找回上下文。",
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("query") {
                    put("type", "string")
                    put("description", "要找的关键词")
                }
                putJsonObject("limit") {
                    put("type", "integer")
                    put("description", "最多返回几条，1-20，默认 8")
                }
            }
            put("required", buildJsonArray { add(JsonPrimitive("query")) })
        },
    )

    override suspend fun execute(arguments: String): ToolResult {
        val args = parseArgs(arguments)
        val query = args.str("query") ?: return ToolResult("", "缺少参数 query", isError = true)
        val limit = (args.int("limit") ?: 8).coerceIn(1, 20)

        val hits = search(query, limit).map { hit ->
            "《${hit.sessionTitle}》 ${HistorySearch.speaker(hit.role)}：" +
                HistorySearch.snippet(hit.text, query)
        }

        if (hits.isEmpty()) return ToolResult("", "历史对话里没有找到包含「$query」的内容。")
        return ToolResult("", hits.joinToString("\n"))
    }

    companion object {
        fun registry(
            search: suspend (query: String, limit: Int) -> List<HistoryIndex.Hit>,
        ): ToolRegistry = ToolRegistry(listOf(SearchHistoryTool(search)))
    }
}
