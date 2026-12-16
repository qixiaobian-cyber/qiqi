package com.qiqi.agent.provider

import com.qiqi.agent.core.model.ContentPart
import com.qiqi.agent.core.model.FinishReason
import com.qiqi.agent.core.model.Message
import com.qiqi.agent.core.model.ModelParams
import com.qiqi.agent.core.model.StreamSink
import com.qiqi.agent.core.model.ToolCall
import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolSpec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResponsesProtocolTest {

    private val client = OpenAiResponsesClient(
        ResponsesConfig(baseUrl = "https://example.test/v1", apiKey = "k", model = "m", stream = false),
    )

    private fun body(messages: List<Message>, tools: List<ToolSpec> = emptyList()): JsonObject {
        val method = OpenAiResponsesClient::class.java.getDeclaredMethod(
            "buildBody",
            List::class.java,
            List::class.java,
            ModelParams::class.java,
        )
        method.isAccessible = true
        return method.invoke(client, messages, tools, ModelParams(model = "m")) as JsonObject
    }

    private fun parse(json: String) = Json.parseToJsonElement(json).jsonObject.let { obj ->
        val method = OpenAiResponsesClient::class.java.getDeclaredMethod("parseResponse", JsonObject::class.java)
        method.isAccessible = true
        method.invoke(client, obj) as com.qiqi.agent.core.model.ModelResponse
    }

    @Test
    fun `system 走 instructions，其余消息进 input`() {
        val json = body(
            listOf(
                Message.System("你是七七"),
                Message.User("你好"),
                Message.Assistant(parts = listOf(ContentPart.Text("在的"))),
                Message.Assistant(
                    parts = emptyList(),
                    toolCalls = listOf(ToolCall("call_1", "sandbox_run", "{\"cmd\":\"ls\"}")),
                ),
                Message.Tool(ToolResult("call_1", "ok")),
            ),
        )
        assertEquals("你是七七", json["instructions"]!!.jsonPrimitive.content)
        val input = json["input"]!!.jsonArray
        assertEquals(4, input.size)
        assertEquals("user", input[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals(
            "output_text",
            input[1].jsonObject["content"]!!.jsonArray[0].jsonObject["type"]!!.jsonPrimitive.content,
        )
        assertEquals("function_call", input[2].jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("call_1", input[2].jsonObject["call_id"]!!.jsonPrimitive.content)
        assertEquals("function_call_output", input[3].jsonObject["type"]!!.jsonPrimitive.content)
    }

    @Test
    fun `工具声明用扁平的 name 与 parameters`() {
        val json = body(
            listOf(Message.User("hi")),
            listOf(
                ToolSpec(
                    name = "sandbox_run",
                    description = "跑命令",
                    parameters = buildJsonObject { put("type", "object") },
                    risk = ToolRisk.READ_ONLY,
                ),
            ),
        )
        val tool = json["tools"]!!.jsonArray[0].jsonObject
        assertEquals("function", tool["type"]!!.jsonPrimitive.content)
        assertEquals("sandbox_run", tool["name"]!!.jsonPrimitive.content)
        assertTrue(tool["function"] == null)
    }

    @Test
    fun `非流式响应解析文本与工具调用`() {
        val response = parse(
            """
            {
              "status": "completed",
              "output": [
                {"type": "message", "content": [{"type": "output_text", "text": "你好"}]},
                {"type": "function_call", "call_id": "c1", "name": "sandbox_run", "arguments": "{\"cmd\":\"ls\"}"}
              ],
              "usage": {"input_tokens": 11, "output_tokens": 5}
            }
            """.trimIndent(),
        )
        assertEquals(FinishReason.TOOL_CALLS, response.finishReason)
        assertEquals("你好", (response.parts.single() as ContentPart.Text).text)
        assertEquals("c1", response.toolCalls.single().id)
        assertEquals(11, response.usage.promptTokens)
        assertEquals(5, response.usage.completionTokens)
    }

    @Test
    fun `流式事件拼出文本与分段参数`() {
        val accumulator = ResponsesAccumulator()
        var text = ""
        var reasoning = ""
        val sink = object : StreamSink {
            override fun onTextDelta(delta: String) {
                text += delta
            }

            override fun onReasoningDelta(delta: String) {
                reasoning += delta
            }
        }
        val events = listOf(
            "response.reasoning_summary_text.delta" to """{"delta":"先看看"}""",
            "response.output_text.delta" to """{"delta":"你"}""",
            "response.output_text.delta" to """{"delta":"好"}""",
            "response.output_item.added" to
                """{"item":{"id":"item_1","type":"function_call","call_id":"call_9","name":"sandbox_run","arguments":""}}""",
            "response.function_call_arguments.delta" to """{"item_id":"item_1","delta":"{\"cmd\":"}""",
            "response.function_call_arguments.delta" to """{"item_id":"item_1","delta":"\"ls\"}"}""",
            "response.completed" to """{"response":{"usage":{"input_tokens":7,"output_tokens":3}}}""",
        )
        events.forEach { (type, payload) ->
            accumulator.accept(type, Json.parseToJsonElement(payload).jsonObject, sink)
        }
        val response = accumulator.toResponse()
        assertEquals("你好", text)
        assertEquals("先看看", reasoning)
        assertEquals("你好", (response.parts.single() as ContentPart.Text).text)
        assertEquals("call_9", response.toolCalls.single().id)
        assertEquals("{\"cmd\":\"ls\"}", response.toolCalls.single().arguments)
        assertEquals(7, response.usage.promptTokens)
        assertEquals(FinishReason.TOOL_CALLS, response.finishReason)
    }
}
