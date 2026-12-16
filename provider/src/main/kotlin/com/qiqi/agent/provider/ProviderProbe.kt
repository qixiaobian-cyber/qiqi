package com.qiqi.agent.provider

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** 一次探测的结果，直接用于界面展示。 */
sealed interface ProbeResult {
    data class Success(val detail: String) : ProbeResult

    data class Failure(val message: String) : ProbeResult
}

/**
 * 供应商连通性探测：拉模型列表、发一次最小对话。
 *
 * 这两个动作都在真正开始聊天前发生，所以错误信息要尽量指向具体原因
 * （地址错 / Key 错 / 该地址不提供 models 接口），而不是抛一个 IOException。
 */
class ProviderProbe(
    private val client: OkHttpClient = defaultClient(),
) {

    /** 拉取模型列表。部分兼容端点不实现 /models，此时退回空列表并说明原因。 */
    suspend fun fetchModels(profile: ProviderProfile): Result<List<String>> = withContext(Dispatchers.IO) {
        val url = when (profile.protocol) {
            ProviderProtocol.OPENAI -> "${profile.baseUrl.trimEnd('/')}/models"
            ProviderProtocol.ANTHROPIC -> "${profile.baseUrl.trimEnd('/')}/models"
            ProviderProtocol.GEMINI -> "${profile.baseUrl.trimEnd('/')}/models"
        }

        val request = try {
            Request.Builder()
                .url(url)
                .applyAuth(profile)
                .get()
                .build()
        } catch (e: IllegalArgumentException) {
            return@withContext Result.failure(IllegalArgumentException("地址格式不正确：${profile.baseUrl}"))
        }

        try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException(describeHttpError(response.code, body))
                    )
                }
                val models = parseModels(profile.protocol, body)
                if (models.isEmpty()) {
                    Result.failure(IllegalStateException("该地址没有返回可用模型，请手动填写模型名"))
                } else {
                    Result.success(models)
                }
            }
        } catch (e: IOException) {
            Result.failure(IllegalStateException("连接失败：${e.message}"))
        }
    }

    /** 发一次最小对话，验证 Key 与模型名都真的可用。 */
    suspend fun testConnection(profile: ProviderProfile, model: String): ProbeResult =
        withContext(Dispatchers.IO) {
            if (profile.apiKey.isBlank()) return@withContext ProbeResult.Failure("请先填写 API Key")
            if (model.isBlank()) return@withContext ProbeResult.Failure("请先选择或填写模型")

            val (url, body) = when (profile.protocol) {
                ProviderProtocol.OPENAI -> "${profile.baseUrl.trimEnd('/')}${profile.effectiveApiPath}" to
                    buildJsonObject {
                        put("model", model)
                        put("max_tokens", 16)
                        put("messages", buildJsonArray {
                            add(buildJsonObject {
                                put("role", "user")
                                put("content", "ping")
                            })
                        })
                    }

                ProviderProtocol.ANTHROPIC -> "${profile.baseUrl.trimEnd('/')}/messages" to
                    buildJsonObject {
                        put("model", model)
                        put("max_tokens", 16)
                        put("messages", buildJsonArray {
                            add(buildJsonObject {
                                put("role", "user")
                                put("content", "ping")
                            })
                        })
                    }

                ProviderProtocol.GEMINI -> "${profile.baseUrl.trimEnd('/')}/models/$model:generateContent" to
                    buildJsonObject {
                        put("contents", buildJsonArray {
                            add(buildJsonObject {
                                put("parts", buildJsonArray {
                                    add(buildJsonObject { put("text", "ping") })
                                })
                            })
                        })
                    }
            }

            val request = try {
                Request.Builder()
                    .url(url)
                    .applyAuth(profile)
                    .post(body.toString().toRequestBody(JSON_MEDIA))
                    .build()
            } catch (e: IllegalArgumentException) {
                return@withContext ProbeResult.Failure("地址格式不正确：$url")
            }

            val started = System.currentTimeMillis()
            try {
                client.newCall(request).execute().use { response ->
                    val elapsed = System.currentTimeMillis() - started
                    val text = response.body?.string().orEmpty()
                    if (response.isSuccessful) {
                        ProbeResult.Success("连接正常，耗时 ${elapsed}ms")
                    } else {
                        ProbeResult.Failure(describeHttpError(response.code, text))
                    }
                }
            } catch (e: IOException) {
                ProbeResult.Failure("连接失败：${e.message}")
            }
        }

    private fun Request.Builder.applyAuth(profile: ProviderProfile): Request.Builder {
        val key = profile.apiKey.trim()
        when (profile.protocol) {
            ProviderProtocol.OPENAI -> header("Authorization", "Bearer $key")
            ProviderProtocol.ANTHROPIC -> header("x-api-key", key)
                .header("anthropic-version", "2023-06-01")
            ProviderProtocol.GEMINI -> header("x-goog-api-key", key)
        }
        profile.headers.forEach { (k, v) -> header(k, v) }
        return this
    }

    private fun parseModels(protocol: ProviderProtocol, body: String): List<String> {
        val root = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
        return when (protocol) {
            // OpenAI: {"data":[{"id":"..."}]}
            ProviderProtocol.OPENAI -> root["data"]?.jsonArray
                ?.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull }
                .orEmpty()

            // Anthropic: {"data":[{"id":"..."}]}
            ProviderProtocol.ANTHROPIC -> root["data"]?.jsonArray
                ?.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull }
                .orEmpty()

            // Gemini: {"models":[{"name":"models/gemini-1.5-pro"}]}
            ProviderProtocol.GEMINI -> root["models"]?.jsonArray
                ?.mapNotNull {
                    it.jsonObject["name"]?.jsonPrimitive?.contentOrNull
                        ?.removePrefix("models/")
                }
                .orEmpty()
        }.distinct().sorted()
    }

    private fun describeHttpError(code: Int, body: String): String {
        val detail = extractMessage(body)
        return when (code) {
            401, 403 -> "鉴权失败（HTTP $code）：Key 无效或无权限。$detail"
            404 -> "地址不存在（HTTP 404）：请检查 baseUrl 是否需要带 /v1。$detail"
            429 -> "限流或额度不足（HTTP 429）：$detail"
            in 500..599 -> "服务端错误（HTTP $code）：$detail"
            else -> "请求失败（HTTP $code）：$detail"
        }
    }

    private fun extractMessage(body: String): String {
        if (body.isBlank()) return ""
        val root = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull()
        val message = root?.get("error")?.let { error ->
            when (error) {
                is JsonObject -> error["message"]?.jsonPrimitive?.contentOrNull
                else -> error.jsonPrimitive.contentOrNull
            }
        } ?: root?.get("message")?.jsonPrimitive?.contentOrNull
        return (message ?: body).take(200)
    }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
