package com.qiqi.agent.provider

import com.qiqi.agent.core.model.Message
import com.qiqi.agent.core.model.ModelClient
import com.qiqi.agent.core.model.ModelException
import com.qiqi.agent.core.model.ModelParams
import com.qiqi.agent.core.model.ModelResponse
import com.qiqi.agent.core.model.StreamSink
import com.qiqi.agent.core.model.ToolSpec

/** 按协议分发到具体客户端。UI 只依赖这个工厂。 */
object ModelClientFactory {

    fun create(profile: ProviderProfile, model: String): ModelClient {
        val keys = profile.allKeys.ifEmpty { listOf("") }
        if (keys.size == 1) return clientFor(profile, model, keys.first())
        return RotatingClient(profile, model, keys)
    }

    private fun clientFor(profile: ProviderProfile, model: String, apiKey: String): ModelClient {
        val modelProfile = profile.modelProfile(model)
        val endpoint = ProviderEndpoint(
            baseUrl = profile.baseUrl.trim(),
            apiKey = apiKey.trim(),
            model = model,
            headers = profile.headers + modelProfile?.headers.orEmpty(),
        )
        return when (profile.protocol) {
            ProviderProtocol.OPENAI -> if (profile.responsesApi) {
                OpenAiResponsesClient(
                    ResponsesConfig(
                        baseUrl = endpoint.baseUrl,
                        apiKey = endpoint.apiKey,
                        model = endpoint.model,
                        headers = endpoint.headers,
                        // 用户没改过路径时按 Responses 的默认值，改过就尊重填的值
                        path = if (profile.effectiveApiPath == ProviderProfile.DEFAULT_API_PATH) {
                            ResponsesConfig.DEFAULT_PATH
                        } else {
                            profile.effectiveApiPath
                        },
                        stream = true,
                    ),
                )
            } else {
                OpenAiClient(
                    OpenAiConfig(
                        baseUrl = endpoint.baseUrl,
                        apiKey = endpoint.apiKey,
                        model = endpoint.model,
                        headers = endpoint.headers,
                        path = profile.effectiveApiPath,
                        stream = true,
                        resendReasoning = profile.resendReasoning,
                    ),
                )
            }

            ProviderProtocol.ANTHROPIC -> AnthropicClient(endpoint)
            ProviderProtocol.GEMINI -> GeminiClient(endpoint)
        }
    }

    /**
     * 多 Key 轮换。
     *
     * 只有「Key 本身有问题」才换：401/403（Key 无效或被封）与 429（额度/频率）。
     * 400 参数错、404 地址错、5xx 服务端错换 Key 没用，直接抛出去，免得把真正的问题掩盖成
     * 「全都试过了还是失败」。
     */
    /** 每个供应商下一次从哪把 Key 开始试，跨实例共享。 */
    private val rotations = java.util.concurrent.ConcurrentHashMap<String, Int>()

    private class RotatingClient(
        private val profile: ProviderProfile,
        private val model: String,
        private val keys: List<String>,
    ) : ModelClient {

        private var rotation: Int
            get() = rotations[profile.id] ?: 0
            set(value) {
                rotations[profile.id] = value
            }

        override suspend fun complete(
            messages: List<Message>,
            tools: List<ToolSpec>,
            params: ModelParams,
            sink: StreamSink?,
        ): ModelResponse {
            var lastError: ModelException? = null
            for (offset in keys.indices) {
                val index = (rotation + offset) % keys.size
                val key = keys[index]
                try {
                    val response = clientFor(profile, model, key).complete(messages, tools, params, sink)
                    rotation = (index + 1) % keys.size
                    return response
                } catch (error: ModelException) {
                    if (!error.usesKeyProblem()) throw error
                    lastError = error
                }
            }
            throw lastError ?: ModelException("没有可用的 API Key")
        }

        /** 401/403/429 说明这把 Key 用不了，换下一把。 */
        private fun ModelException.usesKeyProblem(): Boolean =
            statusCode == 401 || statusCode == 403 || statusCode == 429
    }

    /**
     * 按模型配置生成调用参数。
     *
     * 上下文窗口用来算单次输出上限：不显式设置时部分网关会按默认值截断，
     * 长回复会莫名断掉。
     */
    fun paramsFor(profile: ProviderProfile, model: String): com.qiqi.agent.core.model.ModelParams {
        val mp = profile.modelProfile(model)
        return com.qiqi.agent.core.model.ModelParams(
            model = model,
            maxTokens = mp?.maxOutputTokens,
            extra = mp?.extraBody
                ?.takeIf { it.isNotEmpty() }
                ?.let { map ->
                    kotlinx.serialization.json.buildJsonObject {
                        map.forEach { (k, v) ->
                            put(k, parseExtraValue(v))
                        }
                    }
                },
        )
    }

    /** 自定义请求体的值：能当 JSON 解析就按 JSON 放，否则当字符串。 */
    private fun parseExtraValue(raw: String): kotlinx.serialization.json.JsonElement =
        runCatching { kotlinx.serialization.json.Json.parseToJsonElement(raw) }
            .getOrElse { kotlinx.serialization.json.JsonPrimitive(raw) }
}
