package com.qiqi.agent.mcp

import android.content.Context
import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.core.tool.Tool
import com.qiqi.agent.core.tool.ToolRegistry
import com.qiqi.agent.data.McpStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.util.UUID

private fun parseArgs(raw: String) =
    runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrElse { buildJsonObject { } }

private fun kotlinx.serialization.json.JsonObject.str(key: String): String? =
    this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

/**
 * 让模型直接管理 MCP 服务器。
 *
 * 没有这组工具时，用户说「帮我加个 MCP」模型只能嘴上说「已添加」——配置页是
 * 唯一入口，而模型看不见也碰不到它。有了工具，添加、连接、移除都能在对话里完成，
 * 而且连接结果会如实回报，而不是假装成功。
 */
class McpTools(
    private val context: Context,
    private val store: McpStore,
    private val manager: McpManager,
    /** 增删后刷新界面状态；传 null 表示只改存储。 */
    private val onChanged: (() -> Unit)? = null,
) {

    fun registry(): ToolRegistry = ToolRegistry(
        listOf(addServer, removeServer, listServers),
    )

    private val addServer = object : Tool {
        override val spec = ToolSpec(
            name = "mcp_add_server",
            description = """
                添加一个 MCP 服务器并连接它。MCP 服务器提供外部工具（例如 Notion、飞书、
                GitHub、内部系统的接口）。用户说「加个 MCP」「接上某某服务」时用这个工具。

                连接成功后会列出它提供的工具名；失败会给出原因，照实告诉用户，不要说「已添加」。
                服务器地址形如 https://example.com/mcp；鉴权 token 会作为 Authorization: Bearer 发送。
            """.trimIndent(),
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("name") {
                        put("type", "string")
                        put("description", "显示名，例如「公司知识库」")
                    }
                    putJsonObject("url") {
                        put("type", "string")
                        put("description", "服务器地址，例如 https://mcp.example.com/mcp")
                    }
                    putJsonObject("token") {
                        put("type", "string")
                        put("description", "可选。鉴权 token，会以 Authorization: Bearer 发送")
                    }
                    putJsonObject("headers") {
                        put("type", "string")
                        put("description", "可选。额外请求头，一行一个「Key: 值」，例如 X-Api-Key: xxx")
                    }
                }
                put("required", buildJsonArray { add(JsonPrimitive("name")); add(JsonPrimitive("url")) })
            },
            risk = ToolRisk.SENSITIVE_WRITE,
        )

        override suspend fun execute(arguments: String): ToolResult = withContext(Dispatchers.IO) {
            val args = parseArgs(arguments)
            val name = args.str("name") ?: return@withContext ToolResult(callId = "mcp", content = "需要名称", isError = true)
            val url = args.str("url") ?: return@withContext ToolResult(callId = "mcp", content = "需要服务器地址", isError = true)
            val token = args.str("token").orEmpty()
            val extra = parseHeaders(args.str("headers").orEmpty())
            val headers = buildMap {
                if (token.isNotBlank()) put("Authorization", "Bearer $token")
                putAll(extra)
            }
            val config = McpServerConfig(
                id = UUID.randomUUID().toString(),
                name = name,
                url = url.trim(),
                headers = headers,
            )
            store.save(store.load() + config)
            onChanged?.invoke()
            val connection = manager.connect(config)
            if (connection == null) {
                val error = manager.error(config.id) ?: "未知错误"
                ToolResult(callId = "mcp", content = "已保存配置，但连接失败：$error。用户可以在设置里重试。", isError = true)
            } else {
                val tools = connection.tools.map { it.name }.joinToString("、")
                ToolResult(
                    callId = "mcp",
                    content = "已添加并连接「$name」，提供 ${connection.tools.size} 个工具：$tools",
                )
            }
        }
    }

    private val removeServer = object : Tool {
        override val spec = ToolSpec(
            name = "mcp_remove_server",
            description = """
                移除一个已添加的 MCP 服务器。用户说「删掉某某 MCP」「不用某某工具了」时用。
                按名称模糊匹配；找不到就照实说，不要假装删掉了。
            """.trimIndent(),
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("name") {
                        put("type", "string")
                        put("description", "服务器显示名或地址片段")
                    }
                }
                put("required", buildJsonArray { add(JsonPrimitive("name")) })
            },
            risk = ToolRisk.IRREVERSIBLE,
        )

        override suspend fun execute(arguments: String): ToolResult = withContext(Dispatchers.IO) {
            val name = parseArgs(arguments).str("name") ?: return@withContext ToolResult(callId = "mcp", content = "需要名称", isError = true)
            val current = store.load()
            val target = current.firstOrNull {
                it.name.contains(name, ignoreCase = true) || it.url.contains(name, ignoreCase = true)
            } ?: return@withContext ToolResult(callId = "mcp", content = "没有找到叫「$name」的 MCP 服务器", isError = true)
            manager.disconnect(target.id)
            store.save(current.filterNot { it.id == target.id })
            onChanged?.invoke()
            ToolResult(
                callId = "mcp",
                content = "已移除「${target.name}」及其 ${manager.registryOf(target.id).size} 个工具",
            )
        }
    }

    private val listServers = object : Tool {
        override val spec = ToolSpec(
            name = "mcp_list_servers",
            description = "列出已配置的 MCP 服务器、连接状态与各自提供的工具名。用户在问「有哪些 MCP」时用。",
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") { }
            },
            risk = ToolRisk.READ_ONLY,
        )

        override suspend fun execute(arguments: String): ToolResult = withContext(Dispatchers.IO) {
            val servers = store.load()
            if (servers.isEmpty()) return@withContext ToolResult(callId = "mcp", content = "还没有配置任何 MCP 服务器")
            val lines = servers.map { server ->
                val tools = manager.registryOf(server.id).map { it.spec.name }
                val status = if (server.id in manager.connectedIds()) "已连接" else "未连接"
                "「${server.name}」$status · ${server.url} · ${tools.size} 个工具：${tools.joinToString("、")}"
            }
            ToolResult(callId = "mcp", content = lines.joinToString("\n"))
        }
    }

    /** 「Key: 值」多行文本解析成请求头；解析失败的行跳过。 */
    private fun parseHeaders(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val result = linkedMapOf<String, String>()
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return@forEach
            val index = trimmed.indexOf(':')
            if (index <= 0) return@forEach
            val key = trimmed.substring(0, index).trim()
            val value = trimmed.substring(index + 1).trim()
            if (key.isNotEmpty()) result[key] = value
        }
        return result
    }
}
