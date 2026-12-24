package com.qiqi.agent.core.loop

import com.qiqi.agent.core.model.ContentPart
import com.qiqi.agent.core.model.FinishReason
import com.qiqi.agent.core.model.Message
import com.qiqi.agent.core.model.ModelClient
import com.qiqi.agent.core.model.ModelException
import com.qiqi.agent.core.model.ModelParams
import com.qiqi.agent.core.model.ModelResponse
import com.qiqi.agent.core.model.StreamSink
import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.Usage
import com.qiqi.agent.core.tool.ToolRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Agent 主循环。
 *
 * 不变量：
 * - 一轮 = 一次 assistant 响应 + 该响应的完整工具批次；
 * - 工具批次按模型给出的顺序串行执行，结果作为**一条** [Message.Tool] 连续写入；
 * - 只有 [FinishReason.TOOL_CALLS] 允许执行工具，其余原因携带的调用一律转成错误结果；
 * - cancel / pause / steering 是三种不同信号：cancel 终止，pause 在检查点阻塞，steering 作为下一轮输入。
 */
/** 同一动作连续失败多少次时给模型提示换策略。 */
private const val WARN_SAME_ACTION = 3

/** 同一动作最多尝试多少次，超过直接终止。 */
private const val MAX_SAME_ACTION = 6

class AgentLoop(
    private val model: ModelClient,
    private val registry: ToolRegistry,
    private val params: ModelParams,
    private val budget: Budget = Budget(),
    private val approval: ApprovalGate = AlwaysAllow,
    private val assessor: CallAssessor = StaticCallAssessor,
) {
    /**
     * 同一动作的连续失败计数。
     *
     * 键是「工具名 + 参数」。模型陷入死循环时（例如反复回桌面找图标），
     * 每轮都会发出完全相同的调用；靠这个计数在第三次时插话提示换策略，
     * 第六次直接终止，而不是一直烧 token。
     */
    private val repeatCounts = mutableMapOf<String, Int>()

    /**
     * 会话是否被污染：读过邮件、联系人、私密文件之后，后续任何「把数据
     * 发出去」的操作都强制逐次审批，无论静态档位——这是防提示注入的闸门：
     * 一个恶意网页不能指挥 agent 把刚读到的隐私外传而不被看见。
     */
    private var tainted = false

    private val steeringQueue = ArrayDeque<String>()
    private val steeringLock = Mutex()
    private var paused = false

    /** 用户发了新消息，要求中止当前轮。 */
    @Volatile
    private var aborted = false

    /** 本轮是否已经通过流式增量把文字发出去了，避免结尾重复一遍全文。 */
    private var streamedThisTurn = false

    /** 本轮已收到的正文增量，暂停时用它拼出已经生成的部分。 */
    private val streamedText = StringBuilder()

    private fun partialText(): String = streamedText.toString()

    /** 暂停信号。用异常而不是返回值，是为了能从嵌套的等待里直接跳出来。 */
    private class PauseSignal : Exception()

    /** 侧向发送的事件缓冲。流式回调在别的线程，不能直接 emit。 */
    private val pending = java.util.concurrent.ConcurrentLinkedQueue<LoopEvent>()

    private fun trySend(event: LoopEvent) {
        pending.add(event)
        if (event is LoopEvent.AssistantText) {
            streamedThisTurn = true
            streamedText.append(event.delta)
        }
    }

    /** 取出缓冲的事件并 emit。 */
    private suspend fun FlowCollector<LoopEvent>.flushPending() {
        while (true) {
            val event = pending.poll() ?: return
            emit(event)
        }
    }

    /**
     * 中止当前轮：用户发来新消息时用。
     *
     * 与 steer 区分开：steer 是「在下一轮补一句话」，不打断当前轮；
     * 这里是「别跑了，我要说别的」。两者行为不同，不能共用一个队列。
     */
    fun abort() {
        aborted = true
        paused = false
    }

    private fun isAborted(): Boolean = aborted

    /** 追加一条插话，在当前轮完整结束后作为下一轮输入。 */
    suspend fun steer(text: String) {
        steeringLock.withLock { steeringQueue.addLast(text) }
    }

    /** 暂停：中断当前请求，停在轮次边界等待继续。 */
    fun pause() {
        paused = true
    }

    fun resume() {
        paused = false
    }

    /**
     * 运行到自然结束、预算耗尽或被取消。
     *
     * @param history 会被就地追加新消息；调用方需自行持久化
     */
    fun run(history: MutableList<Message>): Flow<LoopEvent> = flow {
        var steps = 0
        var toolCalls = 0
        var tokens = 0
        val lastText = StringBuilder()

        while (true) {
            if (!currentCoroutineContext().isActive) {
                emit(LoopEvent.Cancelled)
                return@flow
            }

            // 暂停检查点：只在轮次边界，不打断进行中的请求
            while (paused) {
                if (isAborted()) {
                    emit(LoopEvent.Cancelled)
                    return@flow
                }
                delay(50)
                if (!currentCoroutineContext().isActive) {
                    emit(LoopEvent.Cancelled)
                    return@flow
                }
            }

            if (isAborted()) {
                emit(LoopEvent.Cancelled)
                return@flow
            }

            drainSteering(history)

            if (steps >= budget.maxSteps) {
                // 这是防失控的保护，不是错误。提示要说人话，否则用户看不懂「步数达上限 40」是什么。
                emit(
                    LoopEvent.Failed(
                        "这次任务跑了 ${budget.maxSteps} 轮还没结束，已自动停下以免一直消耗额度。" +
                            "可以再发一句让它接着做，或把要求拆小一点。",
                        retryable = false,
                    ),
                )
                return@flow
            }
            // token 上限不再自动暂停：长任务（多轮工具调用、大量上下文）很容易撞线，
            // 而暂停只会打断工作流，用户还得手动「继续」。步数上限仍然保留——那是防失控的保护。
            steps++

            streamedText.clear()
            streamedThisTurn = false
            val turnReasoning = StringBuilder()

            var interrupted = false
            // 只计模型生成本身的时间，工具执行与等待审批不算进去，速度才准
            val turnStartedAt = System.currentTimeMillis()
            val response = try {
                // 流式回调在别的线程往 pending 里塞事件，这里边等边转出去；
                // 否则用户在模型思考期间什么都看不到。
                kotlinx.coroutines.coroutineScope {
                    val request = async(kotlinx.coroutines.Dispatchers.IO) {
                        model.complete(
                            messages = history.toList(),
                            tools = registry.specs,
                            params = params,
                            sink = object : StreamSink {
                                override fun onTextDelta(delta: String) {
                                    if (delta.isNotEmpty()) trySend(LoopEvent.AssistantText(delta))
                                }

                                override fun onReasoningDelta(delta: String) {
                                    if (delta.isNotEmpty()) {
                                        turnReasoning.append(delta)
                                        trySend(LoopEvent.ReasoningText(delta))
                                    }
                                }
                            },
                        )
                    }
                    while (!request.isCompleted) {
                        flushPending()
                        if (isAborted()) {
                            request.cancel()
                            throw CancellationException("aborted")
                        }
                        // 暂停要能打断进行中的请求：只设标志的话，模型还在一直吐字，
                        // 界面看起来跟没暂停一样。
                        if (paused) {
                            interrupted = true
                            request.cancel()
                            break
                        }
                        delay(40)
                    }
                    if (interrupted) null else {
                        flushPending()
                        request.await()
                    }
                }
            } catch (e: CancellationException) {
                emit(LoopEvent.Cancelled)
                return@flow
            } catch (e: ModelException) {
                emit(LoopEvent.Failed(e.message ?: "模型调用失败", e.retryable))
                return@flow
            }

            // 暂停：把已收到的增量落成一条助手消息，然后回到顶部等 resume。
            // 放在 try 外面，避免取消异常被当成整轮结束。
            if (interrupted || paused) {
                flushPending()
                val partial = partialText()
                if (partial.isNotEmpty()) {
                    history += Message.Assistant(listOf(ContentPart.Text(partial)), emptyList())
                }
                emit(LoopEvent.Paused)
                continue
            }
            val result = response ?: continue
            // 在工具执行前就定下耗时，否则长工具会把速度拖得没法看
            val modelDurationMs = System.currentTimeMillis() - turnStartedAt

            tokens += result.usage.totalTokens

            val assistantText = result.parts.filterIsInstance<ContentPart.Text>()
                .joinToString("") { it.text }
            if (assistantText.isNotEmpty()) {
                lastText.clear()
                lastText.append(assistantText)
                // 流式增量已经实时发过了，这里只在没有增量（非流式响应）时补一次全文
                if (!streamedThisTurn) emit(LoopEvent.AssistantText(assistantText))
            }
            streamedThisTurn = false

            history += Message.Assistant(
                parts = result.parts,
                toolCalls = result.toolCalls,
                reasoning = turnReasoning.toString().takeIf { it.isNotEmpty() },
            )

            when (val decision = resolveToolCalls(result.finishReason, result.toolCalls)) {
                ToolBatchDecision.NoCalls -> {
                    emit(LoopEvent.TurnFinished(result.usage, modelDurationMs))
                    return@flow
                }

                is ToolBatchDecision.Reject -> {
                    history += Message.Tool(rejectionResults(decision.calls, decision.reason))
                    emit(LoopEvent.TurnFinished(result.usage, modelDurationMs))
                }

                is ToolBatchDecision.Execute -> {
                    val results = mutableListOf<ToolResult>()
                    for (call in decision.calls) {
                        if (!currentCoroutineContext().isActive) {
                            emit(LoopEvent.Cancelled)
                            return@flow
                        }
                        if (toolCalls >= budget.maxToolCalls) {
                            results += ToolResult(
                                callId = call.id,
                                content = "已达到工具调用上限 ${budget.maxToolCalls}",
                                isError = true,
                            )
                            continue
                        }
                        toolCalls++
                        results += executeOne(call) { event -> emit(event) }
                    }
                    history += Message.Tool(results)

                    // 工具产出的图片不能放进 tool 消息（协议只允许文本），
                    // 作为紧随其后的一条 user 消息追加，模型才能看到。
                    val images = results.flatMap { it.images }
                    if (images.isNotEmpty()) {
                        history += Message.User(
                            images.map { ContentPart.Image(it) }
                        )
                    }
                    emit(LoopEvent.TurnFinished(result.usage, modelDurationMs))
                }
            }
        }
    }

    private suspend fun executeOne(
        call: com.qiqi.agent.core.model.ToolCall,
        emit: suspend (LoopEvent) -> Unit,
    ): ToolResult {
        val tool = registry.find(call.name)
            ?: return ToolResult(
                callId = call.id,
                content = "工具 ${call.name} 不在本轮可用列表中",
                isError = true,
            )

        emit(LoopEvent.ToolStarted(call))

        if (tool.spec.risk != ToolRisk.READ_ONLY) {
            val assessed = assessor.assess(call, tool.spec.risk)
            val effectiveRisk = if (tainted && tool.spec.risk >= ToolRisk.SENSITIVE_WRITE) {
                ToolRisk.IRREVERSIBLE
            } else {
                assessed.risk
            }
            // 会话已读过敏感信息时，写操作不能沿用之前的会话级放行
            val assessment = if (effectiveRisk != assessed.risk) {
                assessed.copy(
                    risk = effectiveRisk,
                    memorizable = false,
                    reason = assessed.reason ?: "本会话读取过敏感信息，写操作需逐次确认",
                )
            } else assessed
            emit(LoopEvent.ApprovalRequired(call, assessment))
            when (approval.request(call, effectiveRisk, assessment)) {
                ApprovalDecision.ALLOW_ONCE, ApprovalDecision.ALLOW_SESSION -> Unit
                ApprovalDecision.HAND_OVER -> {
                    emit(LoopEvent.HandOverRequired(call))
                    val done = approval.awaitHandOver(call)
                    if (!done) {
                        val cancelled = ToolResult(
                            callId = call.id,
                            content = "用户接管了屏幕但未完成就退出了。"
                                + "重新观察屏幕（observe_screen）确认当前状态后再继续；"
                                + "不要重复输入密码或验证码，那是用户亲自完成的部分。",
                            isError = true,
                        )
                        emit(LoopEvent.ToolFinished(call, cancelled))
                        return cancelled
                    }
                    // 用户已亲自完成敏感步骤，重新观察屏幕再继续，而不是自作主张再点一次
                    val handed = ToolResult(
                        callId = call.id,
                        content = "用户已完成亲自操作，屏幕已交还。"
                            + "请先 observe_screen 确认界面当前状态，再决定下一步。",
                    )
                    emit(LoopEvent.ToolFinished(call, handed))
                    return handed
                }
                ApprovalDecision.DENY -> {
                    val denied = ToolResult(
                        callId = call.id,
                        content = "用户拒绝执行该操作。请勿重复尝试，改为说明需要用户手动完成的部分。",
                        isError = true,
                    )
                    emit(LoopEvent.ToolFinished(call, denied))
                    return denied
                }
            }
        }

        val actionKey = call.name + ":" + call.arguments
        val attempts = (repeatCounts[actionKey] ?: 0) + 1
        repeatCounts[actionKey] = attempts

        // 同一个动作反复执行说明模型在原地打转，直接拦下来省一次执行
        if (attempts > MAX_SAME_ACTION) {
            val stuck = ToolResult(
                callId = call.id,
                content = "这个操作已经用完全相同的参数试了 $MAX_SAME_ACTION 次仍未成功，已停止。"
                    + "请换一种做法：例如改用 launch_app 直接启动应用，而不是回桌面找图标；"
                    + "或直接告诉用户需要手动完成的部分。",
                isError = true,
            )
            emit(LoopEvent.ToolFinished(call, stuck))
            return stuck
        }

        val result = try {
            // 工具无需知道自己的 callId，由循环统一回填，避免实现方漏填导致历史断裂
            tool.execute(call.arguments).copy(callId = call.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ToolResult(callId = call.id, content = "工具执行异常：${e.message}", isError = true)
        }

        // 读过敏感信息后污染本会话；从现在起外发类操作每次都要用户看着
        if (!result.isError && tool.spec.risk == ToolRisk.SENSITIVE_READ) {
            tainted = true
        }

        // 同一动作重复不等于失败：截图里的 ls 每次都“成功”但返回空，
        // 模型以为没执行又发一遍，如果只在失败时计数就永远拦不住。
        // 所以不区分成败，只看参数是否完全相同。
        if (attempts == WARN_SAME_ACTION) {
            val warned = result.copy(
                content = result.content + "\n\n提示：这个操作已经用完全相同的参数重复了 $attempts 次，"
                    + "结果不会因为再发一遍而改变。请换一种做法，或直接告诉用户当前情况。",
                isError = result.isError,
            )
            emit(LoopEvent.ToolFinished(call, warned))
            return warned
        }

        emit(LoopEvent.ToolFinished(call, result))
        return result
    }

    private suspend fun drainSteering(history: MutableList<Message>) {
        val pending = steeringLock.withLock {
            buildList {
                while (steeringQueue.isNotEmpty()) add(steeringQueue.removeFirst())
            }
        }
        pending.forEach { history += Message.User(it) }
    }
}
