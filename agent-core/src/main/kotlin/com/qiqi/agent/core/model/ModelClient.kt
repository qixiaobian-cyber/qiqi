package com.qiqi.agent.core.model

import kotlinx.serialization.json.JsonObject

/** 一次模型调用的结果。 */
data class ModelResponse(
    val parts: List<ContentPart>,
    val toolCalls: List<ToolCall>,
    val finishReason: FinishReason,
    val usage: Usage = Usage(),
)

/** 流式回调。delta 只用于展示，不进入历史。 */
interface StreamSink {
    fun onTextDelta(delta: String) {}
    fun onReasoningDelta(delta: String) {}
}

/**
 * 模型接入层。实现方负责协议细节（OpenAI / Anthropic / Gemini / 本地 llama.cpp），
 * 调用方只关心 [ModelResponse]。
 */
interface ModelClient {
    /**
     * @param tools 本轮可用的工具；空列表表示不开放工具。
     * @throws ModelException 网络、鉴权或协议错误
     */
    suspend fun complete(
        messages: List<Message>,
        tools: List<ToolSpec>,
        params: ModelParams,
        sink: StreamSink? = null,
    ): ModelResponse
}

data class ModelParams(
    val model: String,
    val temperature: Double? = null,
    val topP: Double? = null,
    val maxTokens: Int? = null,
    /** 部分模型支持；不支持时由实现方忽略。 */
    val reasoningEffort: String? = null,
    val extra: JsonObject? = null,
)

class ModelException(
    message: String,
    val retryable: Boolean = false,
    cause: Throwable? = null,
    /** HTTP 状态码；网络层失败时为 null。多 Key 轮换靠它判断该不该换 Key。 */
    val statusCode: Int? = null,
) : Exception(message, cause)
