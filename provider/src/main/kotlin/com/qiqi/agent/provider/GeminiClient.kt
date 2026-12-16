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

/**
 * Gemini generateContent API。
 *
 * 差异点：角色只有 user/model；system 用 systemInstruction；工具声明是
 * functionDeclarations；函数调用与结果分别用 functionCall / functionResponse。
 */
class GeminiClient(
    private val config: ProviderEndpoint,
    private val http: OkHttpClient = AnthropicClient.defaultHttp(),
) : ModelClient {

    override suspend fun complete(
        messages: List<Message>,
        tools: List<ToolSpec>,
        params: ModelParams,
        sink: StreamSink?,
    ): ModelResponse = withContext(Dispatchers.IO) {
        val model = params.model.ifBlank { config.model }
        val body = buildBody(messages, tools, params)
        val request = try {
            Request.Builder()
                .url("${config.baseUrl.trimEnd('/')}/models/$model:generateContent")
                .header("x-goog-api-key", config.apiKey)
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
        val systemText = messages.filterIsInstance<Message.System>().joinToString("\n\n") { it.text }
        if (systemText.isNotBlank()) {
            putJsonObject("systemInstruction") {
                putJsonArray("parts") { add(buildJsonObject { put("text", systemText) }) }
            }
        }

        putJsonArray("contents") {
            messages.filterNot { it is Message.System }.forEach { message ->
                when (message) {
                    is Message.User -> add(buildJsonObject {
                        put("role", "user")
                        putJsonArray("parts") {
                            message.parts.forEach { part ->
                                when (part) {
                                    is ContentPart.Text -> add(buildJsonObject { put("text", part.text) })
                                    is ContentPart.Image -> add(buildJsonObject {
                                        putJsonObject("inlineData") {
                                            put("mimeType", "image/png")
                                            put("data", part.dataUrl.substringAfter("base64,", ""))
                                        }
                                    })
                                }
                            }
                        }
                    })

                    is Message.Assistant -> add(buildJsonObject {
                        put("role", "model")
                        putJsonArray("parts") {
                            message.parts.filterIsInstance<ContentPart.Text>().forEach { part ->
                                add(buildJsonObject { put("text", part.text) })
                            }
                            message.toolCalls.forEach { call ->
                                add(buildJsonObject {
                                    putJsonObject("functionCall") {
                                        put("name", call.name)
                                        put("args", parseObject(call.arguments))
                                    }
                                })
                            }
                        }
                    })

                    is Message.Tool -> add(buildJsonObject {
                        put("role", "user")
                        putJsonArray("parts") {
                            message.results.forEach { result ->
                                add(buildJsonObject {
                                    putJsonObject("functionResponse") {
                                        put("name", result.callId)
                                        putJsonObject("response") {
                                            put("content", result.content)
                                        }
                                    }
                                })
                            }
                        }
                    })

                    is Message.System -> Unit
                }
            }
        }

        if (tools.isNotEmpty()) {
            putJsonArray("tools") {
                add(buildJsonObject {
                    putJsonArray("functionDeclarations") {
                        tools.forEach { spec ->
                            add(buildJsonObject {
                                put("name", spec.name)
                                put("description", spec.description)
                                put("parameters", spec.parameters)
                            })
                        }
                    }
                })
            }
        }

        putJsonObject("generationConfig") {
            params.temperature?.let { put("temperature", it) }
            params.topP?.let { put("topP", it) }
            params.maxTokens?.let { put("maxOutputTokens", it) }
        }
    }

    private fun parse(text: String): ModelResponse {
        val root = runCatching { Json.parseToJsonElement(text) }.getOrNull().objOrNull()
            ?: throw ModelException("响应不是合法 JSON")
        val candidate = root["candidates"].arrOrNull()?.firstOrNull().objOrNull()
            ?: throw ModelException("响应缺少 candidates，可能被内容策略拦截")
        val parts = candidate["content"].objOrNull()?.get("parts").arrOrNull() ?: JsonArray(emptyList())

        val texts = parts.mapNotNull { element ->
            element.objOrNull()?.get("text").strOrNull()?.takeIf { it.isNotBlank() }
        }
        val calls = parts.mapNotNull { element ->
            element.objOrNull()?.get("functionCall").objOrNull()?.let { fn ->
                ToolCall(
                    id = "call_${fn["name"].strOrNull().orEmpty()}",
                    name = fn["name"].strOrNull().orEmpty(),
                    arguments = fn["args"]?.toString() ?: "{}",
                    step = ToolCall.extractStep(fn["args"]?.toString() ?: "{}"),
                )
            }
        }

        val usage = root["usageMetadata"].objOrNull()
        return ModelResponse(
            parts = texts.map { ContentPart.Text(it) },
            toolCalls = calls,
            finishReason = if (calls.isNotEmpty()) FinishReason.TOOL_CALLS else FinishReason.STOP,
            usage = Usage(
                promptTokens = usage?.get("promptTokenCount").intOrNull() ?: 0,
                completionTokens = usage?.get("candidatesTokenCount").intOrNull() ?: 0,
            ),
        )
    }

    private fun parseObject(raw: String): JsonObject =
        runCatching { Json.parseToJsonElement(raw).objOrNull() }.getOrNull() ?: buildJsonObject { }

    private fun describeError(code: Int, body: String): String {
        val message = runCatching {
            Json.parseToJsonElement(body).objOrNull()?.get("error").objOrNull()
                ?.get("message").strOrNull()
        }.getOrNull() ?: body.take(200)
        return when (code) {
            400 -> "请求被拒绝（HTTP 400）：$message"
            401, 403 -> "鉴权失败（HTTP $code）：Key 无效。$message"
            404 -> "模型不存在（HTTP 404）：$message"
            429 -> "限流或额度不足（HTTP 429）：$message"
            else -> "请求失败（HTTP $code）：$message"
        }
    }

    private companion object {
        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}
