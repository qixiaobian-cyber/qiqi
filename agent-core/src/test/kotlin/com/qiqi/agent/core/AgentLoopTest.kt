package com.qiqi.agent.core

import com.qiqi.agent.core.loop.AgentLoop
import com.qiqi.agent.core.loop.ApprovalDecision
import com.qiqi.agent.core.loop.ApprovalGate
import com.qiqi.agent.core.loop.Budget
import com.qiqi.agent.core.loop.CallAssessment
import com.qiqi.agent.core.loop.SessionApprovalGate
import com.qiqi.agent.core.loop.LoopEvent
import com.qiqi.agent.core.model.ContentPart
import com.qiqi.agent.core.model.FinishReason
import com.qiqi.agent.core.model.Message
import com.qiqi.agent.core.model.ModelClient
import com.qiqi.agent.core.model.ModelParams
import com.qiqi.agent.core.model.ModelResponse
import com.qiqi.agent.core.model.StreamSink
import com.qiqi.agent.core.model.ToolCall
import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.core.model.Usage
import com.qiqi.agent.core.tool.Tool
import com.qiqi.agent.core.tool.ToolRegistry
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 按脚本依次返回预设响应的假模型。 */
private class ScriptedModel(private val responses: List<ModelResponse>) : ModelClient {
    val received = mutableListOf<List<Message>>()
    private var index = 0

    override suspend fun complete(
        messages: List<Message>,
        tools: List<ToolSpec>,
        params: ModelParams,
        sink: StreamSink?,
    ): ModelResponse {
        received += messages
        val response = responses[minOf(index, responses.lastIndex)]
        index++
        return response
    }
}

private fun textResponse(text: String) = ModelResponse(
    parts = listOf(ContentPart.Text(text)),
    toolCalls = emptyList(),
    finishReason = FinishReason.STOP,
    usage = Usage(10, 5),
)

private fun toolResponse(vararg calls: ToolCall) = ModelResponse(
    parts = emptyList(),
    toolCalls = calls.toList(),
    finishReason = FinishReason.TOOL_CALLS,
    usage = Usage(10, 5),
)

private fun spec(name: String, risk: ToolRisk = ToolRisk.READ_ONLY) = ToolSpec(
    name = name,
    description = name,
    parameters = buildJsonObject { },
    risk = risk,
)

private class RecordingTool(
    override val spec: ToolSpec,
    private val output: String = "ok",
) : Tool {
    val invocations = mutableListOf<String>()

    override suspend fun execute(arguments: String): ToolResult {
        invocations += arguments
        return ToolResult(callId = "", content = output)
    }
}

/** 测试用固定决定审批门。 */
private open class AllowOnceDecision(
    private val decide: () -> ApprovalDecision,
) : ApprovalGate {
    override suspend fun request(
        call: ToolCall,
        risk: ToolRisk,
        assessment: CallAssessment,
    ): ApprovalDecision = decide()
}

private fun AllowOnceDecision(decision: ApprovalDecision) = AllowOnceDecision { decision }

private fun defaultAssessment(call: ToolCall): CallAssessment = CallAssessment(
    risk = ToolRisk.SENSITIVE_WRITE,
    sessionKey = call.name,
)

class AgentLoopTest {

    @Test
    fun `自然结束时不执行任何工具`() = runTest {
        val model = ScriptedModel(listOf(textResponse("你好")))
        val history = mutableListOf<Message>(Message.User("hi"))
        val loop = AgentLoop(model, ToolRegistry.EMPTY, ModelParams(model = "test"))

        val events = loop.run(history).toList()

        assertEquals(1, events.count { it is LoopEvent.TurnFinished })
        assertTrue(history.last() is Message.Assistant)
    }

    @Test
    fun `工具批次按顺序串行执行并合并为一条工具消息`() = runTest {
        val first = RecordingTool(spec("a"))
        val second = RecordingTool(spec("b"))
        val model = ScriptedModel(
            listOf(
                toolResponse(ToolCall("1", "a", "{}"), ToolCall("2", "b", "{}")),
                textResponse("完成"),
            )
        )
        val history = mutableListOf<Message>(Message.User("go"))
        val loop = AgentLoop(model, ToolRegistry(listOf(first, second)), ModelParams(model = "test"))

        loop.run(history).toList()

        assertEquals(1, first.invocations.size)
        assertEquals(1, second.invocations.size)
        val toolMessage = history.filterIsInstance<Message.Tool>().single()
        assertEquals(listOf("1", "2"), toolMessage.results.map { it.callId })
    }

    @Test
    fun `长度截断时携带的工具调用不被执行`() = runTest {
        val tool = RecordingTool(spec("a"))
        val model = ScriptedModel(
            listOf(
                ModelResponse(
                    parts = emptyList(),
                    toolCalls = listOf(ToolCall("1", "a", "{\"partial\":")),
                    finishReason = FinishReason.LENGTH,
                    usage = Usage(10, 5),
                ),
                textResponse("重新规划"),
            )
        )
        val history = mutableListOf<Message>(Message.User("go"))
        val loop = AgentLoop(model, ToolRegistry(listOf(tool)), ModelParams(model = "test"))

        loop.run(history).toList()

        assertTrue("截断的调用不得执行", tool.invocations.isEmpty())
        val toolMessage = history.filterIsInstance<Message.Tool>().single()
        assertTrue("应写入结构化错误", toolMessage.results.single().isError)
    }

    @Test
    fun `停止原因携带的工具调用视为协议矛盾`() = runTest {
        val tool = RecordingTool(spec("a"))
        val model = ScriptedModel(
            listOf(
                ModelResponse(
                    parts = listOf(ContentPart.Text("嗯")),
                    toolCalls = listOf(ToolCall("1", "a", "{}")),
                    finishReason = FinishReason.STOP,
                    usage = Usage(1, 1),
                ),
                textResponse("好"),
            )
        )
        val history = mutableListOf<Message>(Message.User("go"))
        val loop = AgentLoop(model, ToolRegistry(listOf(tool)), ModelParams(model = "test"))

        loop.run(history).toList()

        assertTrue(tool.invocations.isEmpty())
    }

    @Test
    fun `未知工具返回错误结果而不是崩溃`() = runTest {
        val model = ScriptedModel(
            listOf(toolResponse(ToolCall("1", "missing", "{}")), textResponse("好"))
        )
        val history = mutableListOf<Message>(Message.User("go"))
        val loop = AgentLoop(model, ToolRegistry.EMPTY, ModelParams(model = "test"))

        loop.run(history).toList()

        val result = history.filterIsInstance<Message.Tool>().single().results.single()
        assertTrue(result.isError)
        assertEquals("1", result.callId)
    }

    @Test
    fun `敏感工具被拒绝时把拒绝原因回给模型`() = runTest {
        val tool = RecordingTool(spec("rm", ToolRisk.IRREVERSIBLE))
        val model = ScriptedModel(
            listOf(toolResponse(ToolCall("1", "rm", "{}")), textResponse("好的"))
        )
        val denyAll = AllowOnceDecision(ApprovalDecision.DENY)
        val history = mutableListOf<Message>(Message.User("go"))
        val loop = AgentLoop(
            model = model,
            registry = ToolRegistry(listOf(tool)),
            params = ModelParams(model = "test"),
            approval = denyAll,
        )

        loop.run(history).toList()

        assertTrue("被拒绝时不得执行", tool.invocations.isEmpty())
        val result = history.filterIsInstance<Message.Tool>().single().results.single()
        assertTrue(result.isError)
        assertTrue(result.content.contains("拒绝"))
    }

    @Test
    fun `步数预算耗尽后停止`() = runTest {
        val tool = RecordingTool(spec("a"))
        val model = ScriptedModel(listOf(toolResponse(ToolCall("1", "a", "{}"))))
        val history = mutableListOf<Message>(Message.User("go"))
        val loop = AgentLoop(
            model = model,
            registry = ToolRegistry(listOf(tool)),
            params = ModelParams(model = "test"),
            budget = Budget(maxSteps = 3),
        )

        val events = loop.run(history).toList()

        val failure = events.filterIsInstance<LoopEvent.Failed>().single()
        // 提示要说人话，用户不该看到「最大步数」这种内部术语
        assertTrue(failure.message.contains("轮还没结束"))
        assertEquals(3, tool.invocations.size)
    }

    @Test
    fun `插话在下一轮作为用户消息注入`() = runTest {
        val tool = RecordingTool(spec("a"))
        val model = ScriptedModel(
            listOf(toolResponse(ToolCall("1", "a", "{}")), textResponse("收到"))
        )
        val history = mutableListOf<Message>(Message.User("go"))
        val loop = AgentLoop(model, ToolRegistry(listOf(tool)), ModelParams(model = "test"))

        loop.steer("改用另一种方式")
        loop.run(history).toList()

        assertTrue(history.any { it is Message.User && (it.parts.first() as ContentPart.Text).text == "改用另一种方式" })
    }

    @Test
    fun `本会话允许后同名工具不再询问`() = runTest {
        var askCount = 0
        val uiGate = AllowOnceDecision {
            askCount++
            ApprovalDecision.ALLOW_SESSION
        }
        val gate = SessionApprovalGate(uiGate)

        val call = ToolCall("1", "tap", "{}")
        gate.request(call, ToolRisk.SENSITIVE_WRITE, defaultAssessment(call))
        gate.request(call, ToolRisk.SENSITIVE_WRITE, defaultAssessment(call))
        gate.request(call, ToolRisk.SENSITIVE_WRITE, defaultAssessment(call))

        assertEquals("只应询问一次", 1, askCount)
    }

    @Test
    fun `允许一次不会记住`() = runTest {
        var askCount = 0
        val gate = SessionApprovalGate(
            AllowOnceDecision {
                askCount++
                ApprovalDecision.ALLOW_ONCE
            }
        )
        val call = ToolCall("1", "tap", "{}")
        gate.request(call, ToolRisk.SENSITIVE_WRITE, defaultAssessment(call))
        gate.request(call, ToolRisk.SENSITIVE_WRITE, defaultAssessment(call))

        assertEquals(2, askCount)
    }

    @Test
    fun `不同工具分别记忆`() = runTest {
        var askCount = 0
        val gate = SessionApprovalGate(
            AllowOnceDecision {
                askCount++
                ApprovalDecision.ALLOW_SESSION
            }
        )
        gate.request(ToolCall("1", "tap", "{}"), ToolRisk.SENSITIVE_WRITE, defaultAssessment(ToolCall("1", "tap", "{}")))
        gate.request(ToolCall("2", "swipe", "{}"), ToolRisk.SENSITIVE_WRITE, defaultAssessment(ToolCall("2", "swipe", "{}")))
        gate.request(ToolCall("3", "tap", "{}"), ToolRisk.SENSITIVE_WRITE, defaultAssessment(ToolCall("3", "tap", "{}")))

        assertEquals(2, askCount)
    }

    @Test
    fun `同一动作反复失败时被拦截`() = runTest {
        val failing = object : Tool {
            override val spec = spec("stuck", ToolRisk.SENSITIVE_WRITE)
            var calls = 0
            override suspend fun execute(arguments: String): ToolResult {
                calls++
                return ToolResult("", "失败了", isError = true)
            }
        }
        // 模型每轮都发同一个调用
        val model = ScriptedModel(List(10) { toolResponse(ToolCall("1", "stuck", "{\"x\":1}")) })
        val history = mutableListOf<Message>(Message.User("go"))
        val loop = AgentLoop(
            model = model,
            registry = ToolRegistry(listOf(failing)),
            params = ModelParams(model = "test"),
            approval = AllowOnceDecision(ApprovalDecision.ALLOW_SESSION),
            budget = Budget(maxSteps = 20),
        )

        loop.run(history).toList()

        assertTrue("应在 6 次左右被拦截，实际 ${failing.calls}", failing.calls <= 7)
    }

    @Test
    fun `相同参数的重复调用会被拦下`() = runTest {
        // 模型对同一个命令反复重试时，即使每次都“成功”也要拦住：
        // 返回空结果的情况下模型会以为没执行，一直重发。
        val tool = RecordingTool(spec("a"))
        val model = ScriptedModel(List(12) { toolResponse(ToolCall("1", "a", "{}")) })
        val history = mutableListOf<Message>(Message.User("go"))
        val loop = AgentLoop(
            model = model,
            registry = ToolRegistry(listOf(tool)),
            params = ModelParams(model = "test"),
            budget = Budget(maxSteps = 12),
        )

        loop.run(history).toList()

        // 第六次之后被硬拦，不应该真的跑满 12 次
        assertTrue("重复调用应被拦截，实际执行 ${tool.invocations.size} 次", tool.invocations.size <= 7)
    }

    @Test
    fun `参数不同的调用不会被当成重复`() = runTest {
        val tool = RecordingTool(spec("a"))
        val model = ScriptedModel(
            List(5) { i -> toolResponse(ToolCall("$i", "a", """{"i":$i}""")) },
        )
        val history = mutableListOf<Message>(Message.User("go"))
        val loop = AgentLoop(
            model = model,
            registry = ToolRegistry(listOf(tool)),
            params = ModelParams(model = "test"),
            budget = Budget(maxSteps = 6),
        )

        loop.run(history).toList()

        // 参数各不相同，属于正常的连续步骤，不应被拦。
        // 模型脚本只有 5 条，跑完后会重复最后一条，所以这里断言「没有被提前掐断」。
        assertTrue("参数不同的调用不应被当成重复，实际执行 ${tool.invocations.size} 次", tool.invocations.size >= 5)
    }

    @Test
    fun `历史中每个工具调用都有对应结果`() = runTest {
        val tool = RecordingTool(spec("a"))
        val model = ScriptedModel(
            listOf(
                toolResponse(ToolCall("1", "a", "{}"), ToolCall("2", "a", "{}")),
                textResponse("完成"),
            )
        )
        val history = mutableListOf<Message>(Message.User("go"))
        val loop = AgentLoop(model, ToolRegistry(listOf(tool)), ModelParams(model = "test"))

        loop.run(history).toList()

        val callIds = history.filterIsInstance<Message.Assistant>().flatMap { it.toolCalls }.map { it.id }
        val resultIds = history.filterIsInstance<Message.Tool>().flatMap { it.results }.map { it.callId }
        assertEquals(callIds, resultIds)
    }
}

/** 记录是否被要求中止，并在等待时检查。 */
private class BlockingModel(private val text: String) : ModelClient {
    @Volatile var cancelled = false

    override suspend fun complete(
        messages: List<Message>,
        tools: List<ToolSpec>,
        params: ModelParams,
        sink: StreamSink?,
    ): ModelResponse {
        sink?.onTextDelta("思考中")
        // 模拟一个慢请求，给测试留出调用 abort 的时间
        kotlinx.coroutines.delay(5_000)
        return textResponse(text)
    }
}

class AgentLoopControlTest {

    @Test
    fun `abort 中止当前轮并发出 Cancelled`() = runTest {
        val model = BlockingModel("不该到这里")
        val loop = AgentLoop(model, ToolRegistry(emptyList()), ModelParams(model = "t"))
        val history = mutableListOf<Message>(Message.User("go"))

        val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
            .launch { loop.run(history).toList() }
        kotlinx.coroutines.delay(100)
        loop.abort()
        job.join()

        // 中止后不应产生助手消息
        assertTrue(history.none { it is Message.Assistant })
    }

    @Test
    fun `steer 不中止当前轮，而是下一轮补一条用户消息`() = runTest {
        val tool = RecordingTool(spec("a"))
        val model = ScriptedModel(
            listOf(toolResponse(ToolCall("1", "a", "{}")), textResponse("收到")),
        )
        val history = mutableListOf<Message>(Message.User("go"))
        val loop = AgentLoop(model, ToolRegistry(listOf(tool)), ModelParams(model = "test"))

        loop.steer("补充一句")
        loop.run(history).toList()

        // 第一轮照常执行了工具，说明 steer 没打断它
        assertEquals(1, tool.invocations.size)
        assertTrue(history.any { it is Message.User && (it.parts.first() as ContentPart.Text).text == "补充一句" })
    }

    @Test
    fun `流式增量实时发出而不是等整轮结束`() = runTest {
        val model = object : ModelClient {
            override suspend fun complete(
                messages: List<Message>,
                tools: List<ToolSpec>,
                params: ModelParams,
                sink: StreamSink?,
            ): ModelResponse {
                sink?.onTextDelta("你")
                sink?.onTextDelta("好")
                return textResponse("你好")
            }
        }
        val loop = AgentLoop(model, ToolRegistry(emptyList()), ModelParams(model = "t"))
        val events = loop.run(mutableListOf(Message.User("go"))).toList()

        val texts = events.filterIsInstance<LoopEvent.AssistantText>().map { it.delta }
        // 两个增量都应发出，且不能因为结尾补全文而重复
        assertEquals(listOf("你", "好"), texts)
    }

    @Test
    fun `非流式响应在结尾补一次全文`() = runTest {
        val model = ScriptedModel(listOf(textResponse("完整回复")))
        val loop = AgentLoop(model, ToolRegistry(emptyList()), ModelParams(model = "t"))
        val events = loop.run(mutableListOf(Message.User("go"))).toList()

        val texts = events.filterIsInstance<LoopEvent.AssistantText>().map { it.delta }
        assertEquals(listOf("完整回复"), texts)
    }

    @Test
    fun `推理内容单独发出不混进正文`() = runTest {
        val model = object : ModelClient {
            override suspend fun complete(
                messages: List<Message>,
                tools: List<ToolSpec>,
                params: ModelParams,
                sink: StreamSink?,
            ): ModelResponse {
                sink?.onReasoningDelta("先想一下")
                sink?.onTextDelta("答案")
                return textResponse("答案")
            }
        }
        val loop = AgentLoop(model, ToolRegistry(emptyList()), ModelParams(model = "t"))
        val events = loop.run(mutableListOf(Message.User("go"))).toList()

        assertEquals(listOf("先想一下"), events.filterIsInstance<LoopEvent.ReasoningText>().map { it.delta })
        assertEquals(listOf("答案"), events.filterIsInstance<LoopEvent.AssistantText>().map { it.delta })
    }
}

/** 一直吐字直到被取消的模型，用来测暂停。 */
private class EndlessModel : ModelClient {
    override suspend fun complete(
        messages: List<Message>,
        tools: List<ToolSpec>,
        params: ModelParams,
        sink: StreamSink?,
    ): ModelResponse {
        var i = 0
        while (true) {
            sink?.onTextDelta("字")
            i++
            kotlinx.coroutines.delay(20)
        }
    }
}

class AgentLoopPauseTest {

    /**
     * 这三个测试依赖真实的墙钟时间：循环跑在 Dispatchers.Default 上，
     * runTest 的虚拟时钟不会推进它，delay 会立刻返回导致断言永远失败。
     */
    private fun realDelay(ms: Long) = Thread.sleep(ms)

    @Test
    fun `暂停能打断进行中的请求`() {
        val loop = AgentLoop(EndlessModel(), ToolRegistry.EMPTY, ModelParams(model = "t"))
        val history = mutableListOf<Message>(Message.User("go"))

        val events = mutableListOf<LoopEvent>()
        val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
            .launch { loop.run(history).toList(events) }

        realDelay(150)
        loop.pause()
        realDelay(250)

        // 发出 Paused 说明请求确实被中断并停住了，而不是一直转
        assertTrue(events.any { it is LoopEvent.Paused })
        // 已生成的内容要留住
        assertTrue(history.any { it is Message.Assistant })

        loop.resume()
        realDelay(100)
        job.cancel()
    }

    @Test
    fun `暂停后不再继续产生增量`() {
        val loop = AgentLoop(EndlessModel(), ToolRegistry.EMPTY, ModelParams(model = "t"))
        val events = mutableListOf<LoopEvent>()
        val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
            .launch { loop.run(mutableListOf(Message.User("go"))).toList(events) }

        realDelay(120)
        loop.pause()
        realDelay(250)
        val countAtPause = events.count { it is LoopEvent.AssistantText }
        realDelay(300)
        val countLater = events.count { it is LoopEvent.AssistantText }

        // 暂停后不应再有新的文字产生
        assertEquals(countAtPause, countLater)
        job.cancel()
    }

    @Test
    fun `继续之后会重新发起请求`() {
        val loop = AgentLoop(EndlessModel(), ToolRegistry.EMPTY, ModelParams(model = "t"))
        val events = mutableListOf<LoopEvent>()
        val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
            .launch { loop.run(mutableListOf(Message.User("go"))).toList(events) }

        realDelay(120)
        loop.pause()
        realDelay(200)
        val pausedAt = events.count { it is LoopEvent.AssistantText }
        loop.resume()
        realDelay(250)

        assertTrue(events.count { it is LoopEvent.AssistantText } > pausedAt)
        job.cancel()
    }
}
