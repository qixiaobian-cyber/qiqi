package com.qiqi.agent.mcp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** MCP 协议版本。服务端会协商，这里声明我们支持的。 */
const val MCP_PROTOCOL_VERSION = "2025-06-18"

/** JSON-RPC 2.0 错误。 */
data class McpError(val code: Int, val message: String)

class McpException(message: String, val rpcError: McpError? = null) : Exception(message)

/**
 * JSON-RPC 2.0 编解码。
 *
 * MCP 建立在 JSON-RPC 之上，请求与响应都靠 id 关联。通知（notification）
 * 没有 id，也不需要响应——服务端主动推送时用。
 */
object JsonRpc {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun request(id: Long, method: String, params: JsonObject? = null): String =
        buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("method", method)
            if (params != null) put("params", params)
        }.toString()

    fun notification(method: String, params: JsonObject? = null): String =
        buildJsonObject {
            put("jsonrpc", "2.0")
            put("method", method)
            if (params != null) put("params", params)
        }.toString()

    /** 解析一条消息；不是合法 JSON 时返回 null（流式通道里常有空行/注释）。 */
    fun parse(raw: String): JsonObject? =
        runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()

    fun idOf(message: JsonObject): Long? =
        message["id"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()

    fun methodOf(message: JsonObject): String? =
        message["method"]?.jsonPrimitive?.contentOrNull

    /** 取 result；若带 error 则抛 [McpException]。 */
    fun resultOrThrow(message: JsonObject): JsonElement {
        message["error"]?.let { error ->
            val obj = runCatching { error.jsonObject }.getOrNull()
            val code = obj?.get("code")?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: -1
            val text = obj?.get("message")?.jsonPrimitive?.contentOrNull ?: error.toString()
            throw McpException("MCP 错误 $code：$text", McpError(code, text))
        }
        return message["result"] ?: throw McpException("MCP 响应缺少 result")
    }
}
