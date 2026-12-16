package com.qiqi.agent.core.loop

import com.qiqi.agent.core.model.FinishReason
import com.qiqi.agent.core.model.Message
import com.qiqi.agent.core.model.ToolCall
import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.Usage

/** 一次运行中对外可见的事件。UI 只消费事件，不持有循环状态。 */
sealed interface LoopEvent {
    data class AssistantText(val delta: String) : LoopEvent

    data class ReasoningText(val delta: String) : LoopEvent

    data class ToolStarted(val call: ToolCall) : LoopEvent

    data class ToolFinished(val call: ToolCall, val result: ToolResult) : LoopEvent

    /** 需要用户审批后才能执行。 */
    data class ApprovalRequired(val call: ToolCall, val assessment: CallAssessment? = null) : LoopEvent

    /**
     * 屏幕已交给用户：密码、验证码、支付确认由用户亲自完成。
     * 循环挂起等待，UI 显示「该你了」卡片与「完成」按钮。
     */
    data class HandOverRequired(val call: ToolCall) : LoopEvent

    data class TurnFinished(val usage: Usage, val durationMs: Long = 0) : LoopEvent

    data class Failed(val message: String, val retryable: Boolean) : LoopEvent

    data object Cancelled : LoopEvent

    /** 已暂停，停在轮次边界等待继续。 */
    data object Paused : LoopEvent
}

/** 运行预算。任一维度耗尽即终止，避免失控循环。 */
data class Budget(
    val maxSteps: Int = 40,
    val maxToolCalls: Int = 120,
    val maxTokens: Int = 400_000,
) {
    init {
        require(maxSteps > 0) { "maxSteps must be positive" }
        require(maxToolCalls > 0) { "maxToolCalls must be positive" }
        require(maxTokens > 0) { "maxTokens must be positive" }
    }
}

/** 终止原因。 */
sealed interface LoopOutcome {
    data class Completed(val finalText: String) : LoopOutcome

    data class BudgetExhausted(val dimension: String) : LoopOutcome

    data class Failed(val message: String, val retryable: Boolean) : LoopOutcome

    data object Cancelled : LoopOutcome
}

/**
 * 一次 assistant 响应 + 其工具批次的处理结果。
 *
 * 只有 [FinishReason.TOOL_CALLS] 才允许进入工具执行；其余终止原因即使携带了
 * 工具调用也视为协议矛盾，写入结构化错误让模型重新规划。
 */
internal fun resolveToolCalls(
    reason: FinishReason,
    calls: List<ToolCall>,
): ToolBatchDecision = when {
    calls.isEmpty() -> ToolBatchDecision.NoCalls
    reason == FinishReason.TOOL_CALLS -> ToolBatchDecision.Execute(calls)
    reason == FinishReason.LENGTH -> ToolBatchDecision.Reject(
        calls = calls,
        reason = "响应因达到输出长度上限被截断，工具参数可能不完整，本次调用未执行。请重新规划并只输出必要的参数。",
    )
    else -> ToolBatchDecision.Reject(
        calls = calls,
        reason = "响应以 $reason 结束却携带了工具调用，属于协议矛盾，本次调用未执行。",
    )
}

internal sealed interface ToolBatchDecision {
    data object NoCalls : ToolBatchDecision

    data class Execute(val calls: List<ToolCall>) : ToolBatchDecision

    data class Reject(val calls: List<ToolCall>, val reason: String) : ToolBatchDecision
}

/** 把被拒绝的调用转成工具结果，保证历史中每个 callId 都有对应结果。 */
internal fun rejectionResults(calls: List<ToolCall>, reason: String): List<ToolResult> =
    calls.map { ToolResult(callId = it.id, content = reason, isError = true) }

/** 把会话历史压平成 provider 需要的顺序，并校验 tool 结果连续性。 */
internal fun validateHistory(messages: List<Message>): List<String> {
    val problems = mutableListOf<String>()
    var pendingCallIds: Set<String> = emptySet()

    messages.forEachIndexed { index, message ->
        when (message) {
            is Message.Assistant -> {
                if (pendingCallIds.isNotEmpty()) {
                    problems += "第 $index 条 assistant 消息出现时，仍有未回填的工具结果：$pendingCallIds"
                }
                pendingCallIds = message.toolCalls.map { it.id }.toSet()
            }

            is Message.Tool -> {
                val returned = message.results.map { it.callId }.toSet()
                val missing = pendingCallIds - returned
                if (missing.isNotEmpty()) {
                    problems += "第 $index 条工具消息缺少 callId：$missing"
                }
                val unexpected = returned - pendingCallIds
                if (unexpected.isNotEmpty()) {
                    problems += "第 $index 条工具消息包含未知 callId：$unexpected"
                }
                pendingCallIds = pendingCallIds - returned
            }

            else -> {
                if (pendingCallIds.isNotEmpty()) {
                    problems += "第 $index 条消息之前仍有未回填的工具结果：$pendingCallIds"
                }
            }
        }
    }

    if (pendingCallIds.isNotEmpty()) {
        problems += "历史结束时仍有未回填的工具结果：$pendingCallIds"
    }
    return problems
}
