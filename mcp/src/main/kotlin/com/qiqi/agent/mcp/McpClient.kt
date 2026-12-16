package com.qiqi.agent.mcp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** 一个 MCP 工具的描述。 */
data class McpToolInfo(
    val name: String,
    val description: String,
    val inputSchema: JsonObject,
)

/** 一次工具调用的结果。 */
data class McpCallResult(
    val text: String,
    val isError: Boolean,
)

/**
 * MCP 客户端：负责握手、列工具、调工具。
 *
 * 协议流程固定：initialize → notifications/initialized → tools/list → tools/call。
 * 少了 initialized 通知，部分服务端会拒绝后续请求。
 */
class McpClient(
    private val transport: McpTransport,
    private val clientName: String = "qiqi",
) {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    @Volatile
    private var initialized = false

    @Volatile
    var serverInfo: String = ""
        private set

    @Volatile
    var protocolVersion: String = ""
        private set

    suspend fun initialize() {
        if (initialized) return
        val result = transport.request(
            "initialize",
            buildJsonObject {
                put("protocolVersion", MCP_PROTOCOL_VERSION)
                put("capabilities", buildJsonObject {
                    put("tools", buildJsonObject { })
                })
                put("clientInfo", buildJsonObject {
                    put("name", clientName)
                    put("version", "1.0.0")
                })
            },
        )

        protocolVersion = result["protocolVersion"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val info = result["serverInfo"]?.jsonObject
        val name = info?.get("name")?.jsonPrimitive?.contentOrNull.orEmpty()
        val version = info?.get("version")?.jsonPrimitive?.contentOrNull.orEmpty()
        serverInfo = if (name.isNotEmpty()) "$name $version".trim() else ""

        // 必须发这条通知，否则部分服务端认为握手未完成
        transport.notify("notifications/initialized", null)
        initialized = true
    }

    suspend fun listTools(): List<McpToolInfo> {
        initialize()
        val result = transport.request("tools/list", null)
        val tools = result["tools"]?.jsonArray ?: return emptyList()
        return tools.mapNotNull { element ->
            val obj = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            McpToolInfo(
                name = name,
                description = obj["description"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                inputSchema = runCatching {
                    obj["inputSchema"]?.jsonObject
                }.getOrNull() ?: buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject { })
                },
            )
        }
    }

    suspend fun callTool(name: String, arguments: JsonObject): McpCallResult {
        initialize()
        val result = transport.request(
            "tools/call",
            buildJsonObject {
                put("name", name)
                put("arguments", arguments)
            },
        )

        val isError = result["isError"]?.jsonPrimitive?.contentOrNull?.toBoolean() ?: false
        val content = result["content"]?.jsonArray
        val text = if (content != null) {
            content.mapNotNull { element ->
                val obj = runCatching { element.jsonObject }.getOrNull()
                val type = obj?.get("type")?.jsonPrimitive?.contentOrNull
                when (type) {
                    "text" -> obj.get("text")?.jsonPrimitive?.contentOrNull
                    "image" -> "[图片]"
                    "resource" -> "[资源]"
                    else -> null
                }
            }.joinToString("\n")
        } else {
            result.toString()
        }

        return McpCallResult(
            text = text.ifBlank { "（工具没有返回内容）" },
            isError = isError,
        )
    }

    suspend fun close() {
        runCatching { transport.close() }
    }
}
