package com.qiqi.agent.core.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** 一条消息里的内容片段。 */
sealed interface ContentPart {
    data class Text(val text: String) : ContentPart

    data class Image(val dataUrl: String) : ContentPart
}

/** 模型请求的一次工具调用。arguments 保持原始 JSON 字符串，由执行器自行解析。 */
data class ToolCall(
    val id: String,
    val name: String,
    val arguments: String,
    /**
     * 模型用一句人话说明这次调用在做什么（「打开携程网站」）。
     *
     * 状态行只显示它，不显示原始工具名——用户看得懂，也不会泄露命令内容。
     * 从 arguments 的 step 键提取；缺失时退回工具名。
     */
    val step: String = "",
) {
    companion object {
        /** 从 arguments JSON 提取 step 字段，与三家 provider 的解析共用。 */
        fun extractStep(arguments: String): String = runCatching {
            kotlinx.serialization.json.Json.parseToJsonElement(arguments)
                .jsonObject["step"]?.jsonPrimitive?.content.orEmpty()
        }.getOrDefault("")
    }
}

data class ToolResult(
    val callId: String,
    val content: String,
    val isError: Boolean = false,
    /**
     * 工具产出的图片（data URL）。
     *
     * 不能直接塞进 tool 消息——OpenAI 协议里 tool 消息只允许文本。循环会把它们
     * 作为紧随其后的一条 user 消息追加，模型才能真正「看见」截图。
     */
    val images: List<String> = emptyList(),
)

/**
 * 会话历史的一条消息。
 *
 * 一次 assistant 响应携带的全部 [Message.Tool.result] 必须作为一个连续的
 * [Message.Tool] 消息写入历史，否则后续 provider 会拒绝请求。
 */
sealed interface Message {
    data class System(val text: String) : Message

    data class User(val parts: List<ContentPart>) : Message {
        constructor(text: String) : this(listOf(ContentPart.Text(text)))
    }

    data class Assistant(
        val parts: List<ContentPart>,
        val toolCalls: List<ToolCall> = emptyList(),
        /** 群聊里是哪个 Bot 说的；单聊为 null。仅用于界面区分发言人与整理历史，不影响协议。 */
        val authorId: String? = null,
        /** 思考过程。只有开启了「回传历史思考」的供应商才会把它写进请求。 */
        val reasoning: String? = null,
    ) : Message {
        constructor(text: String) : this(listOf(ContentPart.Text(text)))
    }

    data class Tool(val results: List<ToolResult>) : Message {
        constructor(result: ToolResult) : this(listOf(result))
    }
}

/** 响应的终止原因。只有 [TOOL_CALLS] 允许执行工具。 */
enum class FinishReason {
    STOP,
    TOOL_CALLS,
    LENGTH,
    CONTENT_FILTER,
    ERROR,
    UNKNOWN,
}

data class Usage(
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
) {
    val totalTokens: Int get() = promptTokens + completionTokens
}

/** 工具对用户的影响等级，决定是否需要审批。 */
enum class ToolRisk {
    READ_ONLY,
    SENSITIVE_READ,
    SENSITIVE_WRITE,

    /** 发送、支付、删除等不可撤销操作，必须逐次确认。 */
    IRREVERSIBLE,
}

/** 向模型声明的工具契约。parameters 是 JSON Schema 对象。 */
data class ToolSpec(
    val name: String,
    val description: String,
    val parameters: JsonObject,
    val risk: ToolRisk = ToolRisk.READ_ONLY,
)
