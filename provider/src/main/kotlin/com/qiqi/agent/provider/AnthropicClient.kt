package com.qiqi.agent.provider

import com.qiqi.agent.core.model.ContentPart
import com.qiqi.agent.core.model.FinishReason
import com.qiqi.agent.core.model.Message
import com.qiqi.agent.core.model.ModelClient
import com.qiqi.agent.core.model.ModelException
import com.qiqi.agent.core.model.ModelParams
import com.qiqi.agent.core.model.ModelResponse
import com.qiqi.agent.core.model.StreamSink
import com.qiqi.agent.core.model.ToolCall
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.core.model.Usage
import com.qiqi.agent.provider.JsonSafe.arrOrNull
import com.qiqi.agent.provider.JsonSafe.intOrNull
import com.qiqi.agent.provider.JsonSafe.objOrNull
import com.qiqi.agent.provider.JsonSafe.strOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Anthropic Messages API。
 *
 * 与 OpenAI 的差异点：system 是顶层字段而非消息；tool 结果放在 user 消息的
 * tool_result 块里；tool_use 与 tool_result 必须成对且顺序一致。
 */
class AnthropicClient(
    private val config: ProviderEndpoint,
    private val http: OkHttpClient = defaultHttp(),
) : ModelClient {

    override suspend fun complete(
        messages: List<Message>,
        tools: List<ToolSpec>,
        params: ModelParams,
        sink: StreamSink?,
    ): ModelResponse = withContext(Dispatchers.IO) {
        val body = buildBody(messages, tools, params)
        val request = try {
            Request.Builder()
                .url("${config.baseUrl.trimEnd('/')}/messages")
                .header("x-api-key", config.apiKey)
                .header("anthropic-version", "2023-06-01")
                .apply { config.headers.forEach { (k, v) -> header(k, v) } }
                .post(body.toString().toRequestBody(JSON_MEDIA))
                .build()
        } catch (e: IllegalArgumentException) {
            throw ModelException("地址格式不正确：${config.baseUrl}")
        }

        val text = try {
            http.newCall(request).execute().use { response ->
                val payload = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw ModelException(describeError(response.code, payload), response.code >= 500, statusCode = response.code)
                }
                payload
            }
        } catch (e: IOException) {
            throw ModelException("网络请求失败：${e.message}", retryable = true, cause = e)
        }
        parse(text)
    }

    private fun buildBody(
        messages: List<Message>,
        tools: List<ToolSpec>,
        params: ModelParams,
    ): JsonObject = buildJsonObject {
        put("model", params.model.ifBlank { config.model })
        put("max_tokens", params.maxTokens ?: 4096)

        val systemText = messages.filterIsInstance<Message.System>()
            .joinToString("\n\n") { it.text }
        if (systemText.isNotBlank()) put("system", systemText)

        putJsonArray("messages") {
            messages.filterNot { it is Message.System }.forEach { message ->
                when (message) {
                    is Message.User -> addJsonObject {
                        put("role", "user")
                        putJsonArray("content") {
                            message.parts.forEach { part ->
                                when (part) {
                                    is ContentPart.Text -> addJsonObject {
                                        put("type", "text")
                                        put("text", part.text)
                                    }

                                    is ContentPart.Image -> addJsonObject {
                                        put("type", "image")
                                        putJsonObject("source") {
                                            put("type", "base64")
                                            put("media_type", "image/png")
                                            put("data", part.dataUrl.substringAfter("base64,", ""))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    is Message.Assistant -> addJsonObject {
                        put("role", "assistant")
                        putJsonArray("content") {
                            message.parts.filterIsInstance<ContentPart.Text>().forEach { part ->
                                addJsonObject {
                                    put("type", "text")
                                    put("text", part.text)
                                }
                            }
                            message.toolCalls.forEach { call ->
                                addJsonObject {
                                    put("type", "tool_use")
                                    put("id", call.id)
                                    put("name", call.name)
                                    put("input", parseObject(call.arguments))
                                }
                            }
                        }
                    }

                    // Anthropic 要求工具结果放在 user 消息的 tool_result 块中
                    is Message.Tool -> addJsonObject {
                        put("role", "user")
                        putJsonArray("content") {
                            message.results.forEach { result ->
                                addJsonObject {
                                    put("type", "tool_result")
                                    put("tool_use_id", result.callId)
                                    put("content", result.content)
                                    if (result.isError) put("is_error", true)
                                }
                            }
                        }
                    }

                    is Message.System -> Unit
                }
            }
        }

        if (tools.isNotEmpty()) {
            putJsonArray("tools") {
                tools.forEach { spec ->
                    addJsonObject {
                        put("name", spec.name)
                        put("description", spec.description)
                        put("input_schema", spec.parameters)
                    }
                }
            }
        }
        params.temperature?.let { put("temperature", it) }
        params.topP?.let { put("top_p", it) }
    }

    private fun parse(text: String): ModelResponse {
        val root = runCatching { Json.parseToJsonElement(text) }.getOrNull().objOrNull()
            ?: throw ModelException("响应不是合法 JSON")
        val content = root["content"].arrOrNull() ?: JsonArray(emptyList())

        val parts = content.mapNotNull { element ->
            val obj = element.objOrNull() ?: return@mapNotNull null
            if (obj["type"].strOrNull() == "text") {
                obj["text"].strOrNull()?.let { ContentPart.Text(it) }
            } else {
                null
            }
        }
        val calls = content.mapNotNull { element ->
            val obj = element.objOrNull() ?: return@mapNotNull null
            if (obj["type"].strOrNull() == "tool_use") {
                ToolCall(
                    id = obj["id"].strOrNull().orEmpty(),
                    name = obj["name"].strOrNull().orEmpty(),
                    arguments = obj["input"]?.toString() ?: "{}",
                    step = ToolCall.extractStep(obj["input"]?.toString() ?: "{}"),
                )
            } else {
                null
            }
        }

        val usage = root["usage"].objOrNull()
        return ModelResponse(
            parts = parts,
            toolCalls = calls,
            finishReason = if (calls.isNotEmpty()) FinishReason.TOOL_CALLS else FinishReason.STOP,
            usage = Usage(
                promptTokens = usage?.get("input_tokens").intOrNull() ?: 0,
                completionTokens = usage?.get("output_tokens").intOrNull() ?: 0,
            ),
        )
    }

    private fun parseObject(raw: String): JsonObject =
        runCatching { Json.parseToJsonElement(raw) }.getOrNull().objOrNull() ?: buildJsonObject { }

    private fun describeError(code: Int, body: String): String {
        val message = runCatching {
            Json.parseToJsonElement(body).objOrNull()?.get("error").objOrNull()
                ?.get("message").strOrNull()
        }.getOrNull() ?: body.take(200)
        return when (code) {
            401, 403 -> "鉴权失败（HTTP $code）：Key 无效。$message"
            404 -> "模型或地址不存在（HTTP 404）：$message"
            429 -> "限流或额度不足（HTTP 429）：$message"
            else -> "请求失败（HTTP $code）：$message"
        }
    }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        fun defaultHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(300, TimeUnit.SECONDS)
            .build()
    }
}

/** 通用端点描述，供各协议客户端复用。 */
data class ProviderEndpoint(
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    /** 供应商与模型级额外请求头。 */
    val headers: Map<String, String> = emptyMap(),
)
