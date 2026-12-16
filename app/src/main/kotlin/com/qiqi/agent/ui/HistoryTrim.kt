package com.qiqi.agent.ui

import com.qiqi.agent.core.model.ContentPart
import com.qiqi.agent.core.model.Message
import com.qiqi.agent.core.model.ToolCall
import com.qiqi.agent.core.model.ToolResult

/**
 * 按上限裁剪送进模型的历史。
 *
 * 系统提示始终保留；从末尾往前数够 limit 条。截断点落在 tool 消息上时
 * 继续往前扩——tool 消息必须紧跟带 tool_calls 的 assistant 消息，
 * 单独留下它会让 OpenAI 协议报错。
 */
fun trimHistory(source: List<Message>, limit: Int): List<Message> {
    val system = source.filterIsInstance<Message.System>()
    val rest = source.filterNot { it is Message.System }
    if (limit <= 0 || rest.size <= limit) return system + rest

    var start = rest.size - limit
    while (start > 0 && rest[start] is Message.Tool) start--
    // 截断点前一条若带着 tool_calls，它自己也该进来，否则 tool 消息没有归属
    if (start > 0) {
        val before = rest[start - 1]
        if (before is Message.Assistant && before.toolCalls.isNotEmpty()) start--
    }
    return system + rest.subList(start, rest.size)
}

/** 构造一条带工具调用的 assistant 消息，测试用。 */
internal fun assistantWithToolCall(id: String, text: String = ""): Message.Assistant =
    Message.Assistant(
        parts = if (text.isEmpty()) emptyList() else listOf(ContentPart.Text(text)),
        toolCalls = listOf(
            ToolCall(id = id, name = "sandbox_run", arguments = "{}"),
        ),
    )

/** 构造一条工具结果消息，测试用。 */
internal fun toolMessage(callId: String): Message.Tool =
    Message.Tool(
        ToolResult(callId = callId, content = "ok"),
    )
