package com.qiqi.agent.mcp

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** 一次 JSON-RPC 往返。传输层只负责把请求发出去、把响应拿回来。 */
interface McpTransport {
    suspend fun request(method: String, params: JsonObject?): JsonObject

    /** 发送通知，不等响应。 */
    suspend fun notify(method: String, params: JsonObject?)

    suspend fun close()
}

/**
 * Streamable HTTP 传输。
 *
 * 服务端可能返回 `application/json`（单条响应）或 `text/event-stream`（SSE 流）。
 * 两种都要处理——MCP 规范允许服务端自行选择。
 */
class HttpTransport(
    private val url: String,
    private val headers: Map<String, String> = emptyMap(),
    private val client: OkHttpClient = defaultClient(),
) : McpTransport {

    private val nextId = AtomicLong(1)
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    @Volatile
    private var sessionId: String? = null

    override suspend fun request(method: String, params: JsonObject?): JsonObject =
        withContext(Dispatchers.IO) {
            val id = nextId.getAndIncrement()
            val body = JsonRpc.request(id, method, params)
            val response = post(body)
            val text = response.first
            val contentType = response.second

            // SSE：逐行解析，取 id 匹配的那条
            if (contentType.contains("text/event-stream", ignoreCase = true)) {
                val payload = text.lineSequence()
                    .filter { it.startsWith("data:") }
                    .map { it.removePrefix("data:").trim() }
                    .mapNotNull { JsonRpc.parse(it) }
                    .firstOrNull { JsonRpc.idOf(it) == id }
                    ?: throw McpException("SSE 响应中没有匹配 id=$id 的结果")
                return@withContext JsonRpc.resultOrThrow(payload).jsonObject
            }

            val message = JsonRpc.parse(text) ?: throw McpException("响应不是合法 JSON：${text.take(200)}")
            JsonRpc.resultOrThrow(message).jsonObject
        }

    override suspend fun notify(method: String, params: JsonObject?) {
        withContext(Dispatchers.IO) {
            post(JsonRpc.notification(method, params))
        }
    }

    private fun post(body: String): Pair<String, String> {
        val builder = Request.Builder()
            .url(url)
            .post(body.toRequestBody(JSON_MEDIA))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")

        sessionId?.let { builder.header("Mcp-Session-Id", it) }
        headers.forEach { (k, v) -> builder.header(k, v) }

        try {
            client.newCall(builder.build()).execute().use { response ->
                // 服务端首次响应会下发会话 id，后续请求必须带上
                response.header("Mcp-Session-Id")?.let { sessionId = it }
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw McpException(describeHttp(response.code, text))
                }
                return text to response.header("Content-Type").orEmpty()
            }
        } catch (e: IOException) {
            throw McpException("连接失败：${e.message}")
        }
    }

    override suspend fun close() {
        // HTTP 是无状态的，会话由服务端超时回收，无需显式关闭
    }

    private fun describeHttp(code: Int, body: String): String = when (code) {
        401, 403 -> "鉴权失败（HTTP $code）：请检查 Token 或请求头"
        404 -> "地址不存在（HTTP 404）：请检查 MCP 服务器地址"
        405 -> "服务端不接受该请求方法（HTTP 405）"
        in 500..599 -> "服务端错误（HTTP $code）：${body.take(150)}"
        else -> "请求失败（HTTP $code）：${body.take(150)}"
    }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build()
    }
}
