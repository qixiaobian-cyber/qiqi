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
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** OpenAI Responses 接口的配置。 */
data class ResponsesConfig(
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val headers: Map<String, String> = emptyMap(),
    /** 默认 /responses；网关改写过接口时由用户指定。 */
    val path: String = DEFAULT_PATH,
    val stream: Boolean = true,
) {
    companion object {
        const val DEFAULT_PATH = "/responses"
    }
}

/**
 * OpenAI Responses 协议（`/responses`）。
 *
 * 与 Chat Completions 的区别不只是路径：历史用 `input` 列表表达，工具结果是
 * `function_call_output` 项，流式事件是 `response.*` 命名的一串事件而不是 delta 分片。
 * 网关只实现了其中一部分时，用户可以在供应商设置里切回 /chat/completions。
 */
class OpenAiResponsesClient(
    private val config: ResponsesConfig,
    client: OkHttpClient = OpenAiClient.defaultClient(),
) : ModelClient {

    private val http = client

    override suspend fun complete(
        messages: List<Message>,
        tools: List<ToolSpec>,
        params: ModelParams,
        sink: StreamSink?,
    ): ModelResponse {
        val body = buildBody(messages, tools, params)
        return if (config.stream && sink != null) completeStreaming(body, sink) else completeBlocking(body)
    }

    private suspend fun completeBlocking(body: JsonObject): ModelResponse = withContext(Dispatchers.IO) {
        val response = try {
            http.newCall(buildRequest(body)).execute()
        } catch (e: IOException) {
            throw ModelException("网络请求失败：${e.message}", retryable = true, cause = e)
        }
        response.use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw httpError(resp.code, text)
            parseResponse(Json.parseToJsonElement(text).objOrNull() ?: throw ModelException("响应不是 JSON 对象"))
        }
    }

    private suspend fun completeStreaming(body: JsonObject, sink: StreamSink): ModelResponse =
        suspendCancellableCoroutine { continuation ->
            val accumulator = ResponsesAccumulator()
            val listener = object : EventSourceListener() {
                override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                    if (data.isBlank() || data == "[DONE]") return
                    val json = runCatching { Json.parseToJsonElement(data).objOrNull() }.getOrNull() ?: return
                    try {
                        accumulator.accept(type.orEmpty(), json, sink)
                    } catch (e: ModelException) {
                        if (continuation.isActive) continuation.resumeWithException(e)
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
                        ModelException(message, retryable = code == null || code >= 500, statusCode = code),
                    )
                }

                override fun onClosed(eventSource: EventSource) {
                    if (continuation.isActive) continuation.resume(accumulator.toResponse())
                }
            }
            val source = EventSources.createFactory(http).newEventSource(buildRequest(body), listener)
            continuation.invokeOnCancellation { source.cancel() }
        }

    private fun buildRequest(body: JsonObject): Request {
        val path = config.path.trim().ifEmpty { ResponsesConfig.DEFAULT_PATH }
            .let { if (it.startsWith("/")) it else "/$it" }
        val builder = Request.Builder()
            .url(config.baseUrl.trimEnd('/') + path)
            .post(body.toString().toRequestBody(JSON_MEDIA))
            .header("Content-Type", "application/json")
        if (config.apiKey.isNotBlank()) builder.header("Authorization", "Bearer ${config.apiKey}")
        config.headers.forEach { (k, v) -> builder.header(k, v) }
        return builder.build()
    }

    private fun buildBody(
        messages: List<Message>,
        tools: List<ToolSpec>,
        params: ModelParams,
    ): JsonObject = buildJsonObject {
        put("model", params.model.ifBlank { config.model })
        val instructions = messages.filterIsInstance<Message.System>()
            .joinToString("\n\n") { it.text }
            .trim()
        if (instructions.isNotEmpty()) put("instructions", instructions)
        put("input", buildJsonArray { messages.forEach { addAll(encodeMessage(it)) } })
        if (config.stream) put("stream", true)
        params.temperature?.let { put("temperature", it) }
        params.topP?.let { put("top_p", it) }
        params.maxTokens?.let { put("max_output_tokens", it) }
        if (tools.isNotEmpty()) {
            putJsonArray("tools") {
                tools.forEach { spec ->
                    addJsonObject {
                        put("type", "function")
                        put("name", spec.name)
                        put("description", spec.description)
                        put("parameters", spec.parameters)
                    }
                }
            }
            put("tool_choice", "auto")
        }
        params.extra?.forEach { (k, v) -> put(k, v) }
    }

    /** 把一条领域消息翻译成 Responses 的 input 项。一条消息可能展开成多项。 */
    private fun encodeMessage(message: Message): List<JsonObject> = when (message) {
        is Message.System -> emptyList()

        is Message.User -> listOf(
            buildJsonObject {
                put("role", "user")
                putJsonArray("content") {
                    message.parts.forEach { part ->
                        when (part) {
                            is ContentPart.Text -> addJsonObject {
                                put("type", "input_text")
                                put("text", part.text)
                            }
                            is ContentPart.Image -> addJsonObject {
                                put("type", "input_image")
                                put("image_url", part.dataUrl)
                            }
                        }
                    }
                }
            },
        )

        is Message.Assistant -> buildList {
            val text = message.parts.filterIsInstance<ContentPart.Text>().joinToString("") { it.text }
            if (text.isNotEmpty()) add(
                buildJsonObject {
                    put("role", "assistant")
                    putJsonArray("content") {
                        addJsonObject {
                            put("type", "output_text")
                            put("text", text)
                        }
                    }
                },
            )
            message.toolCalls.forEach { call ->
                add(
                    buildJsonObject {
                        put("type", "function_call")
                        put("call_id", call.id)
                        put("name", call.name)
                        put("arguments", call.arguments)
                    },
                )
            }
        }

        is Message.Tool -> message.results.map { result ->
            buildJsonObject {
                put("type", "function_call_output")
                put("call_id", result.callId)
                put("output", result.content)
            }
        }
    }

    private fun parseResponse(json: JsonObject): ModelResponse {
        val text = StringBuilder()
        val calls = mutableListOf<ToolCall>()
        json["output"].arrOrNull()?.forEach { element ->
            val item = element.objOrNull() ?: return@forEach
            when (item["type"].strOrNull()) {
                "message" -> item["content"].arrOrNull()?.forEach { partElement ->
                    val part = partElement.objOrNull() ?: return@forEach
                    if (part["type"].strOrNull() == "output_text") {
                        part["text"].strOrNull()?.let { text.append(it) }
                    }
                }

                "function_call" -> {
                    val name = item["name"].strOrNull().orEmpty()
                    if (name.isNotEmpty()) {
                        val arguments = item["arguments"].strOrNull().orEmpty().ifEmpty { "{}" }
                        calls += ToolCall(
                            id = item["call_id"].strOrNull().orEmpty(),
                            name = name,
                            arguments = arguments,
                            step = ToolCall.extractStep(arguments),
                        )
                    }
                }
            }
        }
        val usage = json["usage"].objOrNull()
        val incomplete = json["status"].strOrNull() == "incomplete"
        return ModelResponse(
            parts = if (text.isEmpty()) emptyList() else listOf(ContentPart.Text(text.toString())),
            toolCalls = calls,
            finishReason = when {
                calls.isNotEmpty() -> FinishReason.TOOL_CALLS
                incomplete -> FinishReason.LENGTH
                else -> FinishReason.STOP
            },
            usage = Usage(
                promptTokens = usage?.get("input_tokens").intOrNull() ?: 0,
                completionTokens = usage?.get("output_tokens").intOrNull() ?: 0,
            ),
        )
    }

    private fun httpError(code: Int, body: String): ModelException {
        val detail = runCatching {
            Json.parseToJsonElement(body).objOrNull()?.get("error").objOrNull()
                ?.get("message").strOrNull()
        }.getOrNull() ?: body.take(300)
        val message = when (code) {
            401, 403 -> "鉴权失败（HTTP $code）：请检查 API Key。$detail"
            404 -> "接口或模型不存在（HTTP 404）：检查 baseUrl、路径与模型名，或改用 /chat/completions。$detail"
            429 -> "请求过于频繁或额度不足（HTTP 429）：$detail"
            in 500..599 -> "服务端错误（HTTP $code）：$detail"
            else -> "请求失败（HTTP $code）：$detail"
        }
        return ModelException(message, retryable = code == 429 || code >= 500, statusCode = code)
    }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}

/**
 * Responses 的流式事件拼接器。
 *
 * 事件按 `response.*` 命名，参数与文本是分开下发的：function_call 先给出
 * item_id 与名字，随后用 `function_call_arguments.delta` 分片补齐参数，
 * 所以必须按 item_id 建表。
 */
internal class ResponsesAccumulator {
    private val text = StringBuilder()
    private val calls = LinkedHashMap<String, MutableCall>()
    private var promptTokens = 0
    private var completionTokens = 0
    private var finishReason: FinishReason = FinishReason.UNKNOWN

    private class MutableCall(
        var id: String = "",
        var name: String = "",
        val arguments: StringBuilder = StringBuilder(),
    )

    fun accept(type: String, payload: JsonObject, sink: StreamSink) {
        when (type) {
            "response.output_text.delta" -> payload["delta"].strOrNull()?.takeIf { it.isNotEmpty() }?.let {
                text.append(it)
                sink.onTextDelta(it)
            }

            "response.reasoning_summary_text.delta", "response.reasoning_text.delta" ->
                payload["delta"].strOrNull()?.takeIf { it.isNotEmpty() }?.let { sink.onReasoningDelta(it) }

            "response.output_item.added" -> {
                val item = payload["item"].objOrNull() ?: return
                if (item["type"].strOrNull() == "function_call") {
                    val key = item["id"].strOrNull().orEmpty()
                    val call = calls.getOrPut(key) { MutableCall() }
                    call.id = item["call_id"].strOrNull().orEmpty()
                    call.name = item["name"].strOrNull().orEmpty()
                    item["arguments"].strOrNull()?.let { call.arguments.append(it) }
                }
            }

            "response.function_call_arguments.delta" -> {
                val key = payload["item_id"].strOrNull().orEmpty()
                val call = calls.getOrPut(key) { MutableCall() }
                payload["delta"].strOrNull()?.let { call.arguments.append(it) }
            }

            "response.completed" -> {
                val response = payload["response"].objOrNull() ?: payload
                response["usage"].objOrNull()?.let {
                    promptTokens = it["input_tokens"].intOrNull() ?: promptTokens
                    completionTokens = it["output_tokens"].intOrNull() ?: completionTokens
                }
                finishReason = if (calls.isNotEmpty()) FinishReason.TOOL_CALLS else FinishReason.STOP
            }

            "response.incomplete" -> {
                finishReason = FinishReason.LENGTH
                payload["response"].objOrNull()?.get("usage").objOrNull()?.let {
                    promptTokens = it["input_tokens"].intOrNull() ?: promptTokens
                    completionTokens = it["output_tokens"].intOrNull() ?: completionTokens
                }
            }

            "response.failed", "error" -> {
                val message = payload["response"].objOrNull()
                    ?.get("error").objOrNull()?.get("message").strOrNull()
                    ?: payload["error"].objOrNull()?.get("message").strOrNull()
                    ?: payload["message"].strOrNull()
                    ?: "流式响应失败"
                throw ModelException(message)
            }
        }
    }

    fun toResponse(): ModelResponse = ModelResponse(
        parts = if (text.isEmpty()) emptyList() else listOf(ContentPart.Text(text.toString())),
        toolCalls = calls.values.mapNotNull { call ->
            if (call.name.isEmpty()) null
            else {
                val arguments = call.arguments.toString().ifEmpty { "{}" }
                ToolCall(
                    id = call.id.ifEmpty { "call_${call.name.hashCode()}" },
                    name = call.name,
                    arguments = arguments,
                    step = ToolCall.extractStep(arguments),
                )
            }
        },
        finishReason = if (finishReason == FinishReason.UNKNOWN) {
            if (calls.isEmpty()) FinishReason.STOP else FinishReason.TOOL_CALLS
        } else {
            finishReason
        },
        usage = Usage(promptTokens, completionTokens),
    )
}
