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
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/** OpenAI 兼容端点的配置。baseUrl 形如 https://api.deepseek.com/v1 。 */
data class OpenAiConfig(
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val headers: Map<String, String> = emptyMap(),
    /** 对话请求路径，拼在 baseUrl 之后。网关不一定是 /chat/completions。 */
    val path: String = ProviderProfile.DEFAULT_API_PATH,
    /** 端点是否支持流式。本地推理或部分网关可能只支持非流式。 */
    val stream: Boolean = true,
    /** 把历史消息里的思考过程作为 reasoning_content 回传。 */
    val resendReasoning: Boolean = false,
)

/**
 * OpenAI Chat Completions 协议实现。
 *
 * 兼容任何 OpenAI 兼容端点（OpenAI / DeepSeek / Kimi / 智谱 / 通义 / SiliconFlow /
 * OpenRouter / vLLM / Ollama 等），差异只在 baseUrl 与 model。
 */
class OpenAiClient(
    private val config: OpenAiConfig,
    client: OkHttpClient = defaultClient(),
) : ModelClient {

    private val http = client

    override suspend fun complete(
        messages: List<Message>,
        tools: List<ToolSpec>,
        params: ModelParams,
        sink: StreamSink?,
    ): ModelResponse {
        val body = buildRequestBody(messages, tools, params)
        return if (config.stream && sink != null) {
            completeStreaming(body, sink)
        } else {
            completeBlocking(body)
        }
    }

    private suspend fun completeBlocking(body: JsonObject): ModelResponse = withContext(Dispatchers.IO) {
        val request = buildRequest(body)
        val response = try {
            http.newCall(request).execute()
        } catch (e: IOException) {
            throw ModelException("网络请求失败：${e.message}", retryable = true, cause = e)
        }
        response.use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw httpError(resp.code, text)
            }
            parseCompletion(Json.parseToJsonElement(text).jsonObject)
        }
    }

    private suspend fun completeStreaming(body: JsonObject, sink: StreamSink): ModelResponse =
        suspendCancellableCoroutine { continuation ->
            val request = buildRequest(body)
            val accumulator = StreamAccumulator()
            val listener = object : EventSourceListener() {
                override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                    if (data == "[DONE]") {
                        eventSource.cancel()
                        if (continuation.isActive) continuation.resume(accumulator.toResponse())
                        return
                    }
                    // 部分网关会下发空行或注释行，跳过而不是当成错误
                    if (data.isBlank()) return
                    val chunk = runCatching { Json.parseToJsonElement(data) }.getOrNull().objOrNull()
                        ?: return
                    try {
                        accumulator.accept(chunk, sink)
                    } catch (e: Exception) {
                        // 单条分片解析失败不应中断整个流，否则已收到的内容也丢了
                        if (continuation.isActive) {
                            continuation.resumeWithException(
                                ModelException("流式响应解析失败：${e.message}")
                            )
                        }
                    }
                }

                override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                    if (!continuation.isActive) return
                    val code = response?.code
                    val message = if (code != null) {
                        "HTTP $code ${response.body?.string().orEmpty().take(300)}"
                    } else {
                        t?.message ?: "流式连接中断"
                    }
                    continuation.resumeWithException(
                        ModelException(
                            message,
                            retryable = code == null || code >= 500,
                            statusCode = code,
                        )
                    )
                }

                override fun onClosed(eventSource: EventSource) {
                    if (continuation.isActive) continuation.resume(accumulator.toResponse())
                }
            }
            val source = EventSources.createFactory(http).newEventSource(request, listener)
            continuation.invokeOnCancellation { source.cancel() }
        }

    private fun buildRequest(body: JsonObject): Request {
        val url = config.baseUrl.trimEnd('/') + config.path.trim().ifEmpty {
            ProviderProfile.DEFAULT_API_PATH
        }.let { if (it.startsWith("/")) it else "/$it" }
        val builder = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody(JSON_MEDIA))
            .header("Content-Type", "application/json")
        if (config.apiKey.isNotBlank()) {
            builder.header("Authorization", "Bearer ${config.apiKey}")
        }
        config.headers.forEach { (k, v) -> builder.header(k, v) }
        return builder.build()
    }

    private fun buildRequestBody(
        messages: List<Message>,
        tools: List<ToolSpec>,
        params: ModelParams,
    ): JsonObject = buildJsonObject {
        put("model", params.model.ifBlank { config.model })
        put("messages", buildJsonArray { messages.forEach { addAll(encodeMessage(it)) } })
        if (config.stream) put("stream", true)
        params.temperature?.let { put("temperature", it) }
        params.topP?.let { put("top_p", it) }
        params.maxTokens?.let { put("max_tokens", it) }
        if (tools.isNotEmpty()) {
            putJsonArray("tools") {
                tools.forEach { spec ->
                    addJsonObject {
                        put("type", "function")
                        putJsonObject("function") {
                            put("name", spec.name)
                            put("description", spec.description)
                            put("parameters", spec.parameters)
                        }
                    }
                }
            }
            put("tool_choice", "auto")
        }
        params.extra?.forEach { (k, v) -> put(k, v) }
    }

    private fun encodeMessage(message: Message): List<JsonObject> = when (message) {
        is Message.System -> listOf(
            buildJsonObject {
                put("role", "system")
                put("content", message.text)
            }
        )

        is Message.User -> listOf(
            buildJsonObject {
                put("role", "user")
                val hasImage = message.parts.any { it is ContentPart.Image }
                if (hasImage) {
                    putJsonArray("content") {
                        message.parts.forEach { part ->
                            when (part) {
                                is ContentPart.Text -> addJsonObject {
                                    put("type", "text")
                                    put("text", part.text)
                                }
                                is ContentPart.Image -> addJsonObject {
                                    put("type", "image_url")
                                    putJsonObject("image_url") { put("url", part.dataUrl) }
                                }
                            }
                        }
                    }
                } else {
                    put("content", message.parts.filterIsInstance<ContentPart.Text>().joinToString("") { it.text })
                }
            }
        )

        is Message.Assistant -> listOf(
            buildJsonObject {
                put("role", "assistant")
                val text = message.parts.filterIsInstance<ContentPart.Text>().joinToString("") { it.text }
                put("content", text.ifEmpty { null })
                if (config.resendReasoning) {
                    message.reasoning?.takeIf { it.isNotBlank() }?.let { put("reasoning_content", it) }
                }
                if (message.toolCalls.isNotEmpty()) {
                    putJsonArray("tool_calls") {
                        message.toolCalls.forEach { call ->
                            addJsonObject {
                                put("id", call.id)
                                put("type", "function")
                                putJsonObject("function") {
                                    put("name", call.name)
                                    put("arguments", call.arguments)
                                }
                            }
                        }
                    }
                }
            }
        )

        // OpenAI 协议要求每个工具结果单独一条 tool 消息，不能合并
        is Message.Tool -> message.results.map { result ->
            buildJsonObject {
                put("role", "tool")
                put("tool_call_id", result.callId)
                put("content", result.content)
            }
        }
    }

    private fun parseCompletion(json: JsonObject): ModelResponse {
        val choice = json["choices"].arrOrNull()?.firstOrNull().objOrNull()
            ?: throw ModelException("响应缺少 choices")
        val message = choice["message"].objOrNull()
        val content = message?.get("content").strOrNull().orEmpty()
        val calls = message?.get("tool_calls").arrOrNull()?.mapNotNull { element ->
            val obj = element.objOrNull() ?: return@mapNotNull null
            val fn = obj["function"].objOrNull() ?: return@mapNotNull null
            val name = fn["name"].strOrNull().orEmpty()
            if (name.isEmpty()) return@mapNotNull null
            ToolCall(
                id = obj["id"].strOrNull().orEmpty(),
                name = name,
                arguments = fn["arguments"].strOrNull().orEmpty().ifEmpty { "{}" },
                step = ToolCall.extractStep(fn["arguments"].strOrNull().orEmpty()),
            )
        }.orEmpty()

        val usageObj = json["usage"].objOrNull()
        return ModelResponse(
            parts = if (content.isEmpty()) emptyList() else listOf(ContentPart.Text(content)),
            toolCalls = calls,
            finishReason = mapFinishReason(choice["finish_reason"].strOrNull()),
            usage = Usage(
                promptTokens = usageObj?.get("prompt_tokens").intOrNull() ?: 0,
                completionTokens = usageObj?.get("completion_tokens").intOrNull() ?: 0,
            ),
        )
    }

    private fun httpError(code: Int, body: String): ModelException {
        val detail = runCatching {
            Json.parseToJsonElement(body).jsonObject["error"]?.jsonObject
                ?.get("message")?.jsonPrimitive?.contentOrNull
        }.getOrNull() ?: body.take(300)
        val message = when (code) {
            401, 403 -> "鉴权失败（HTTP $code）：请检查 API Key。$detail"
            404 -> "接口或模型不存在（HTTP 404）：请检查 baseUrl 与模型名。$detail"
            429 -> "请求过于频繁或额度不足（HTTP 429）：$detail"
            in 500..599 -> "服务端错误（HTTP $code）：$detail"
            else -> "请求失败（HTTP $code）：$detail"
        }
        return ModelException(message, retryable = code == 429 || code >= 500, statusCode = code)
    }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(300, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()

        internal fun mapFinishReason(raw: String?): FinishReason = when (raw) {
            "stop", "end_turn" -> FinishReason.STOP
            "tool_calls", "function_call" -> FinishReason.TOOL_CALLS
            "length", "max_tokens" -> FinishReason.LENGTH
            "content_filter" -> FinishReason.CONTENT_FILTER
            null -> FinishReason.UNKNOWN
            else -> FinishReason.UNKNOWN
        }
    }
}

/** 把 SSE 增量拼成完整响应。工具调用的 arguments 是分段下发的，必须按 index 拼接。 */
internal class StreamAccumulator {
    private val text = StringBuilder()
    private val calls = LinkedHashMap<Int, MutableCall>()
    private var finishReason: FinishReason = FinishReason.UNKNOWN
    private var promptTokens = 0
    private var completionTokens = 0

    private class MutableCall(
        var id: String = "",
        var name: String = "",
        val arguments: StringBuilder = StringBuilder(),
    )

    fun accept(chunk: JsonObject, sink: StreamSink) {
        chunk["usage"].objOrNull()?.let {
            promptTokens = it["prompt_tokens"].intOrNull() ?: promptTokens
            completionTokens = it["completion_tokens"].intOrNull() ?: completionTokens
        }
        val choice = chunk["choices"].arrOrNull()?.firstOrNull().objOrNull() ?: return
        choice["finish_reason"].strOrNull()?.let {
            finishReason = OpenAiClient.mapFinishReason(it)
        }
        val delta = choice["delta"].objOrNull() ?: return

        delta["content"].strOrNull()?.takeIf { it.isNotEmpty() }?.let {
            text.append(it)
            sink.onTextDelta(it)
        }
        delta["reasoning_content"].strOrNull()?.takeIf { it.isNotEmpty() }?.let {
            sink.onReasoningDelta(it)
        }
        delta["tool_calls"].arrOrNull()?.forEach { element ->
            val obj = element.objOrNull() ?: return@forEach
            val index = obj["index"].intOrNull() ?: 0
            val call = calls.getOrPut(index) { MutableCall() }
            obj["id"].strOrNull()?.takeIf { it.isNotEmpty() }?.let { call.id = it }
            obj["function"].objOrNull()?.let { fn ->
                fn["name"].strOrNull()?.takeIf { it.isNotEmpty() }?.let { call.name = it }
                fn["arguments"].strOrNull()?.let { call.arguments.append(it) }
            }
        }
    }

    fun toResponse(): ModelResponse = ModelResponse(
        parts = if (text.isEmpty()) emptyList() else listOf(ContentPart.Text(text.toString())),
        toolCalls = calls.entries.sortedBy { it.key }.mapNotNull { (_, call) ->
            if (call.name.isEmpty()) null
            else ToolCall(
                id = call.id.ifEmpty { "call_${call.name.hashCode()}" },
                name = call.name,
                arguments = call.arguments.toString().ifEmpty { "{}" },
                step = ToolCall.extractStep(call.arguments.toString()),
            )
        },
        finishReason = finishReason,
        usage = Usage(promptTokens, completionTokens),
    )
}
