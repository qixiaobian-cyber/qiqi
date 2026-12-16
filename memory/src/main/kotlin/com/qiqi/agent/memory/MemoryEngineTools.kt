package com.qiqi.agent.memory

import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.core.tool.Tool
import com.qiqi.agent.core.tool.ToolRegistry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * 记忆引擎的工具。
 *
 * 参数名故意避开 `id` / `title` / `type` / `description` 这些 JSON Schema 保留字：
 * 宿主把参数表原样当 schema 发出去时，撞上保留字会让整轮请求 400。
 */
object MemoryEngineTools {

    /**
     * @param scopes 当前该注入与检索的作用域，顺序为「当前对话、所属 Bot 或群」。
     * @param rememberScope 新记忆默认写到哪一层：单聊写对话层，群聊写群层。
     */
    fun registry(
        engine: MemoryEngine,
        scopes: () -> List<MemoryScope>,
        rememberScope: () -> MemoryScope,
        who: () -> String = { "" },
    ): ToolRegistry = ToolRegistry(
        listOf(
            RememberTool(engine, rememberScope, who),
            SearchTool(engine, scopes),
            ListTool(engine, scopes),
            ForgetTool(engine, scopes),
        ),
    )

    private class RememberTool(
        private val engine: MemoryEngine,
        private val rememberScope: () -> MemoryScope,
        private val who: () -> String,
    ) : Tool {
        override val spec = ToolSpec(
            name = "memory_remember",
            description = "记一条以后用得上的事。只记长期有效的：用户身份与偏好、正在做的项目、" +
                "明确约定或禁忌。一次性的安排、寒暄、临时任务不要记。",
            parameters = kotlinx.serialization.json.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("text") {
                        put("type", "string")
                        put("description", "一句话说清要记住的事")
                    }
                    putJsonObject("kind") {
                        put("type", "string")
                        put("description", "fact / preference / event / impression，默认 fact")
                    }
                    putJsonObject("heat") {
                        put("type", "integer")
                        put("description", "重要度 1-3，默认 2；3 表示很久都不能忘")
                    }
                }
                put(
                    "required",
                    kotlinx.serialization.json.buildJsonArray {
                        add(kotlinx.serialization.json.JsonPrimitive("text"))
                    },
                )
            },
            risk = ToolRisk.SENSITIVE_WRITE,
        )

        override suspend fun execute(arguments: String): ToolResult {
            val args = runCatching { Json.parseToJsonElement(arguments).jsonObject }.getOrNull()
                ?: return ToolResult("", "参数不是合法 JSON", isError = true)
            val text = args["text"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (text.isEmpty()) return ToolResult("", "缺少参数 text", isError = true)
            val kind = args["kind"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val heat = args["heat"]?.jsonPrimitive?.intOrNull ?: 2
            return runCatching {
                val result = engine.remember(
                    scope = rememberScope(),
                    text = text,
                    kind = kind,
                    heat = heat,
                    who = who(),
                )
                TodoNotice(result, text)
            }.getOrElse { error ->
                ToolResult("", error.message ?: "记忆写入失败", isError = true)
            }
        }
    }

    private fun TodoNotice(result: RememberResult, text: String): ToolResult = ToolResult(
        "",
        if (result.merged) {
            "这条和已有记忆很像，已合并强化（id=${result.item.id}）：${result.item.text}"
        } else {
            "已记住（id=${result.item.id}）：${text.take(200)}"
        },
    )

    private class SearchTool(
        private val engine: MemoryEngine,
        private val scopes: () -> List<MemoryScope>,
    ) : Tool {
        override val spec = ToolSpec(
            name = "memory_search",
            description = "在当前对话与所属 Bot/群的记忆里检索。用户提到「之前说过」「你还记得」时用它；" +
                "别的对话里的记忆只能靠检索，不会自动出现。",
            parameters = kotlinx.serialization.json.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("query") {
                        put("type", "string")
                        put("description", "要查的关键词或一句话")
                    }
                    putJsonObject("limit") {
                        put("type", "integer")
                        put("description", "最多返回几条，默认 6，最大 20")
                    }
                }
                put(
                    "required",
                    kotlinx.serialization.json.buildJsonArray {
                        add(kotlinx.serialization.json.JsonPrimitive("query"))
                    },
                )
            },
            risk = ToolRisk.READ_ONLY,
        )

        override suspend fun execute(arguments: String): ToolResult {
            val args = runCatching { Json.parseToJsonElement(arguments).jsonObject }.getOrNull()
                ?: return ToolResult("", "参数不是合法 JSON", isError = true)
            val query = args["query"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (query.isBlank()) return ToolResult("", "缺少参数 query", isError = true)
            val limit = (args["limit"]?.jsonPrimitive?.intOrNull ?: 6).coerceIn(1, 20)
            val hits = engine.search(scopes(), query, limit)
            if (hits.isEmpty()) return ToolResult("", "没有找到相关记忆。")
            val body = hits.joinToString("\n") { hit ->
                val kind = hit.item.kind
                val who = hit.item.who.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                "- [${hit.item.id}]（$kind$who）${hit.item.text}"
            }
            return ToolResult("", "找到 ${hits.size} 条：\n$body")
        }
    }

    private class ListTool(
        private val engine: MemoryEngine,
        private val scopes: () -> List<MemoryScope>,
    ) : Tool {
        override val spec = ToolSpec(
            name = "memory_list",
            description = "列出当前可见的记忆（最近更新的在前），用于核对记住了什么。",
            parameters = kotlinx.serialization.json.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") { }
            },
            risk = ToolRisk.READ_ONLY,
        )

        override suspend fun execute(arguments: String): ToolResult {
            val sections = scopes().mapNotNull { scope ->
                val items = engine.items(scope).sortedByDescending { it.updatedAt }
                if (items.isEmpty()) null else scope to items
            }
            if (sections.isEmpty()) return ToolResult("", "当前还没有任何记忆。")
            val body = sections.joinToString("\n") { (scope, items) ->
                buildString {
                    appendLine("【${scope.key}】共 ${items.size} 条")
                    items.take(30).forEach { item ->
                        appendLine("- [${item.id}] ${item.text}")
                    }
                }.trimEnd()
            }
            return ToolResult("", body)
        }
    }

    private class ForgetTool(
        private val engine: MemoryEngine,
        private val scopes: () -> List<MemoryScope>,
    ) : Tool {
        override val spec = ToolSpec(
            name = "memory_forget",
            description = "忘掉一条记忆。用户说「别记这个」或信息已经过时时用它；" +
                "memoryId 来自 memory_search / memory_list 的方括号。",
            parameters = kotlinx.serialization.json.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("memoryId") {
                        put("type", "string")
                        put("description", "记忆的 id")
                    }
                }
                put(
                    "required",
                    kotlinx.serialization.json.buildJsonArray {
                        add(kotlinx.serialization.json.JsonPrimitive("memoryId"))
                    },
                )
            },
            risk = ToolRisk.SENSITIVE_WRITE,
        )

        override suspend fun execute(arguments: String): ToolResult {
            val args = runCatching { Json.parseToJsonElement(arguments).jsonObject }.getOrNull()
                ?: return ToolResult("", "参数不是合法 JSON", isError = true)
            val id = args["memoryId"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (id.isEmpty()) return ToolResult("", "缺少参数 memoryId", isError = true)
            val scope = scopes().firstOrNull { engine.forget(it, id) }
                ?: return ToolResult("", "没有找到这条记忆：$id", isError = true)
            return ToolResult("", "已忘记（${scope.key} · $id）")
        }
    }
}
