package com.qiqi.agent.provider

import com.qiqi.agent.core.model.ContentPart
import com.qiqi.agent.core.model.FinishReason
import com.qiqi.agent.core.model.Message
import com.qiqi.agent.core.model.ModelParams
import com.qiqi.agent.core.model.StreamSink
import com.qiqi.agent.core.model.ToolCall
import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.core.model.ToolRisk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiProtocolTest {

    private val client = OpenAiClient(
        OpenAiConfig(baseUrl = "https://example.test/v1", apiKey = "k", model = "m", stream = false)
    )

    private fun encode(messages: List<Message>): List<String> {
        val method = OpenAiClient::class.java.getDeclaredMethod(
            "buildRequestBody",
            List::class.java,
            List::class.java,
            ModelParams::class.java,
        )
        method.isAccessible = true
        val body = method.invoke(client, messages, emptyList<ToolSpec>(), ModelParams(model = "m"))
                as kotlinx.serialization.json.JsonObject
        return body["messages"]!!.jsonArray.map { it.jsonObject["role"]!!.jsonPrimitive.content }
    }

    @Test
    fun `每个工具结果单独编码为一条 tool 消息`() {
        val messages = listOf(
            Message.User("go"),
            Message.Assistant(
                parts = emptyList(),
                toolCalls = listOf(ToolCall("a", "t", "{}"), ToolCall("b", "t", "{}")),
            ),
            Message.Tool(
                listOf(
                    ToolResult("a", "r1"),
                    ToolResult("b", "r2"),
                )
            ),
        )
        val roles = encode(messages)
        assertEquals(listOf("user", "assistant", "tool", "tool"), roles)
    }

    @Test
    fun `assistant 消息携带工具调用时保留 tool_calls 字段`() {
        val method = OpenAiClient::class.java.getDeclaredMethod(
            "buildRequestBody",
            List::class.java,
            List::class.java,
            ModelParams::class.java,
        )
        method.isAccessible = true
        val messages = listOf(
            Message.Assistant(parts = emptyList(), toolCalls = listOf(ToolCall("a", "shell", "{\"cmd\":\"ls\"}")))
        )
        val body = method.invoke(client, messages, emptyList<ToolSpec>(), ModelParams(model = "m"))
                as kotlinx.serialization.json.JsonObject
        val assistant = body["messages"]!!.jsonArray.first().jsonObject
        val call = assistant["tool_calls"]!!.jsonArray.first().jsonObject
        assertEquals("a", call["id"]!!.jsonPrimitive.content)
        assertEquals("shell", call["function"]!!.jsonObject["name"]!!.jsonPrimitive.content)
    }

    @Test
    fun `工具声明编码为 function 类型`() {
        val method = OpenAiClient::class.java.getDeclaredMethod(
            "buildRequestBody",
            List::class.java,
            List::class.java,
            ModelParams::class.java,
        )
        method.isAccessible = true
        val spec = ToolSpec(
            name = "read_file",
            description = "读文件",
            parameters = buildJsonObject { },
            risk = ToolRisk.READ_ONLY,
        )
        val body = method.invoke(client, listOf(Message.User("x")), listOf(spec), ModelParams(model = "m"))
                as kotlinx.serialization.json.JsonObject
        val tool = body["tools"]!!.jsonArray.first().jsonObject
        assertEquals("function", tool["type"]!!.jsonPrimitive.content)
    }

    @Test
    fun `终止原因映射覆盖常见取值`() {
        assertEquals(FinishReason.STOP, OpenAiClient.mapFinishReason("stop"))
        assertEquals(FinishReason.TOOL_CALLS, OpenAiClient.mapFinishReason("tool_calls"))
        assertEquals(FinishReason.LENGTH, OpenAiClient.mapFinishReason("length"))
        assertEquals(FinishReason.CONTENT_FILTER, OpenAiClient.mapFinishReason("content_filter"))
        assertEquals(FinishReason.UNKNOWN, OpenAiClient.mapFinishReason("weird"))
    }

    @Test
    fun `流式分片的工具参数按 index 拼接`() {
        val acc = StreamAccumulator()
        val sink = object : StreamSink {}
        acc.accept(
            Json.parseToJsonElement(
                """{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","function":{"name":"shell","arguments":"{\"cmd\":"}}]},"finish_reason":null}]}"""
            ).jsonObject, sink
        )
        acc.accept(
            Json.parseToJsonElement(
                """{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\"ls\"}"}}]},"finish_reason":"tool_calls"}]}"""
            ).jsonObject, sink
        )
        val response = acc.toResponse()
        assertEquals(FinishReason.TOOL_CALLS, response.finishReason)
        val call = response.toolCalls.single()
        assertEquals("c1", call.id)
        assertEquals("shell", call.name)
        assertEquals("{\"cmd\":\"ls\"}", call.arguments)
    }

    @Test
    fun `流式文本增量被累积`() {
        val acc = StreamAccumulator()
        val sink = object : StreamSink {}
        acc.accept(
            Json.parseToJsonElement("""{"choices":[{"delta":{"content":"你"},"finish_reason":null}]}""").jsonObject,
            sink,
        )
        acc.accept(
            Json.parseToJsonElement("""{"choices":[{"delta":{"content":"好"},"finish_reason":"stop"}]}""").jsonObject,
            sink,
        )
        val response = acc.toResponse()
        assertEquals("你好", (response.parts.single() as ContentPart.Text).text)
        assertEquals(FinishReason.STOP, response.finishReason)
    }

    @Test
    fun `流式 usage 被记录`() {
        val acc = StreamAccumulator()
        val sink = object : StreamSink {}
        acc.accept(
            Json.parseToJsonElement(
                """{"choices":[{"delta":{"content":"x"},"finish_reason":"stop"}],"usage":{"prompt_tokens":12,"completion_tokens":3}}"""
            ).jsonObject, sink
        )
        val response = acc.toResponse()
        assertEquals(12, response.usage.promptTokens)
        assertEquals(3, response.usage.completionTokens)
        assertEquals(15, response.usage.totalTokens)
    }

    // 以下为真实网关的宽容度回归：可选字段显式给 null 而不是省略

    @Test
    fun `usage 为 null 时不抛异常`() {
        val acc = StreamAccumulator()
        acc.accept(
            Json.parseToJsonElement(
                """{"choices":[{"delta":{"content":"hi"},"finish_reason":null}],"usage":null}"""
            ).jsonObject, object : StreamSink {}
        )
        assertEquals("hi", (acc.toResponse().parts.single() as ContentPart.Text).text)
    }

    @Test
    fun `delta 为 null 时不抛异常`() {
        val acc = StreamAccumulator()
        acc.accept(
            Json.parseToJsonElement(
                """{"choices":[{"delta":null,"finish_reason":"stop"}]}"""
            ).jsonObject, object : StreamSink {}
        )
        assertEquals(FinishReason.STOP, acc.toResponse().finishReason)
    }

    @Test
    fun `choices 为空数组时不抛异常`() {
        val acc = StreamAccumulator()
        acc.accept(
            Json.parseToJsonElement("""{"choices":[]}""").jsonObject,
            object : StreamSink {},
        )
        assertEquals(FinishReason.UNKNOWN, acc.toResponse().finishReason)
    }

    @Test
    fun `content 与 tool_calls 为 null 时不抛异常`() {
        val acc = StreamAccumulator()
        acc.accept(
            Json.parseToJsonElement(
                """{"choices":[{"delta":{"content":null,"tool_calls":null},"finish_reason":null}]}"""
            ).jsonObject, object : StreamSink {}
        )
        assertEquals(emptyList<Any>(), acc.toResponse().toolCalls)
    }

    @Test
    fun `非流式响应字段为 null 时也能解析`() {
        val method = OpenAiClient::class.java.getDeclaredMethod("parseCompletion", kotlinx.serialization.json.JsonObject::class.java)
        method.isAccessible = true
        val body = Json.parseToJsonElement(
            """{"choices":[{"message":{"content":"ok","tool_calls":null},"finish_reason":null}],"usage":null}"""
        ).jsonObject
        val response = method.invoke(client, body) as com.qiqi.agent.core.model.ModelResponse
        assertEquals("ok", (response.parts.single() as ContentPart.Text).text)
        assertEquals(0, response.usage.totalTokens)
    }
}

class ReasoningResendTest {

    private fun body(resend: Boolean, messages: List<Message>): kotlinx.serialization.json.JsonObject {
        val client = OpenAiClient(
            OpenAiConfig(
                baseUrl = "https://example.test/v1",
                apiKey = "k",
                model = "m",
                stream = false,
                resendReasoning = resend,
            ),
        )
        val method = OpenAiClient::class.java.getDeclaredMethod(
            "buildRequestBody",
            List::class.java,
            List::class.java,
            ModelParams::class.java,
        )
        method.isAccessible = true
        return method.invoke(client, messages, emptyList<ToolSpec>(), ModelParams(model = "m"))
                as kotlinx.serialization.json.JsonObject
    }

    private val history = listOf(
        Message.User("1+1 等于几"),
        Message.Assistant(parts = listOf(ContentPart.Text("2")), reasoning = "这是加法"),
    )

    @Test
    fun `关闭回传时请求里没有 reasoning_content`() {
        val json = body(false, history)
        val assistant = json["messages"]!!.jsonArray[1].jsonObject
        assertTrue(assistant["reasoning_content"] == null)
    }

    @Test
    fun `开启回传时带上历史思考过程`() {
        val json = body(true, history)
        val assistant = json["messages"]!!.jsonArray[1].jsonObject
        assertEquals("这是加法", assistant["reasoning_content"]!!.jsonPrimitive.content)
    }
}
