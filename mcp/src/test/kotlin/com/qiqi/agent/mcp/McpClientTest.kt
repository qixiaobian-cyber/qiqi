package com.qiqi.agent.mcp

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 记录请求并按脚本返回响应的假传输。 */
private class FakeTransport(
    private val handler: (method: String, params: JsonObject?) -> JsonObject,
) : McpTransport {
    val calls = mutableListOf<String>()
    val notifications = mutableListOf<String>()

    override suspend fun request(method: String, params: JsonObject?): JsonObject {
        calls += method
        return handler(method, params)
    }

    override suspend fun notify(method: String, params: JsonObject?) {
        notifications += method
    }

    override suspend fun close() = Unit
}

class McpClientTest {

    private fun initializeResult() = buildJsonObject {
        put("protocolVersion", MCP_PROTOCOL_VERSION)
        put("serverInfo", buildJsonObject {
            put("name", "test-server")
            put("version", "1.0")
        })
        put("capabilities", buildJsonObject { put("tools", buildJsonObject { }) })
    }

    private fun toolsResult() = buildJsonObject {
        put("tools", Json.parseToJsonElement(
            """
            [{"name":"search","description":"搜索","inputSchema":{"type":"object","properties":{"q":{"type":"string"}}}},
             {"name":"fetch","description":"抓取","inputSchema":{"type":"object","properties":{}}}]
            """.trimIndent()
        ))
    }

    @Test
    fun `握手后发送 initialized 通知`() = runTest {
        val transport = FakeTransport { method, _ ->
            when (method) {
                "initialize" -> initializeResult()
                else -> buildJsonObject { }
            }
        }
        McpClient(transport).initialize()

        assertEquals("initialize", transport.calls.first())
        assertTrue("必须发 initialized 通知", transport.notifications.contains("notifications/initialized"))
    }

    @Test
    fun `解析服务端信息与协议版本`() = runTest {
        val transport = FakeTransport { _, _ -> initializeResult() }
        val client = McpClient(transport)
        client.initialize()

        assertEquals("test-server 1.0", client.serverInfo)
        assertEquals(MCP_PROTOCOL_VERSION, client.protocolVersion)
    }

    @Test
    fun `列出工具`() = runTest {
        val transport = FakeTransport { method, _ ->
            if (method == "initialize") initializeResult() else toolsResult()
        }
        val tools = McpClient(transport).listTools()

        assertEquals(2, tools.size)
        assertEquals("search", tools[0].name)
        assertEquals("搜索", tools[0].description)
        assertNotNull(tools[0].inputSchema)
    }

    @Test
    fun `调用工具返回文本`() = runTest {
        val transport = FakeTransport { method, _ ->
            when (method) {
                "initialize" -> initializeResult()
                "tools/call" -> buildJsonObject {
                    put("content", Json.parseToJsonElement("""[{"type":"text","text":"结果内容"}]"""))
                }
                else -> buildJsonObject { }
            }
        }
        val result = McpClient(transport).callTool("search", buildJsonObject { put("q", "x") })

        assertEquals("结果内容", result.text)
        assertTrue(!result.isError)
    }

    @Test
    fun `工具报错时 isError 为 true`() = runTest {
        val transport = FakeTransport { method, _ ->
            when (method) {
                "initialize" -> initializeResult()
                "tools/call" -> buildJsonObject {
                    put("isError", true)
                    put("content", Json.parseToJsonElement("""[{"type":"text","text":"失败了"}]"""))
                }
                else -> buildJsonObject { }
            }
        }
        val result = McpClient(transport).callTool("x", buildJsonObject { })

        assertTrue(result.isError)
    }

    @Test
    fun `JSON-RPC 错误被抛出`() = runTest {
        // 握手成功，但 tools/list 返回 JSON-RPC 错误
        val transport = FakeTransport { method, _ ->
            when (method) {
                "initialize" -> initializeResult()
                else -> throw McpException(
                    "MCP 错误 -32601：Method not found",
                    McpError(-32601, "Method not found"),
                )
            }
        }
        val error = runCatching { McpClient(transport).listTools() }.exceptionOrNull()
        assertTrue("应抛出 McpException，实际：$error", error is McpException)
    }

    @Test
    fun `工具名带服务器前缀避免冲突`() {
        val qualified = McpToolAdapter.qualify("notion", "search")
        assertEquals("notion__search", qualified)
    }

    @Test
    fun `服务器配置有效性判断`() {
        assertTrue(McpServerConfig("a", "A", url = "https://x/mcp").isValid)
        assertTrue(McpServerConfig("b", "B", command = listOf("npx", "x")).isValid)
        assertTrue(!McpServerConfig("c", "C").isValid)
    }

    @Test
    fun `连接失败被记录且不影响其他服务器`() = runTest {
        val manager = McpManager()
        // 无效配置：既没地址也没命令
        val bad = manager.connect(McpServerConfig("bad", "Bad"))
        assertEquals(null, bad)
        assertNotNull("失败原因应被记录", manager.error("bad"))
        assertEquals(0, manager.toolCount())
    }
}

class JsonRpcTest {

    @Test
    fun `请求格式符合 JSON-RPC 2_0`() {
        val raw = JsonRpc.request(7, "tools/list", null)
        val obj = JsonRpc.parse(raw)!!
        assertEquals("2.0", obj["jsonrpc"]!!.jsonPrimitive.content)
        assertEquals(7L, JsonRpc.idOf(obj))
        assertEquals("tools/list", JsonRpc.methodOf(obj))
    }

    @Test
    fun `通知没有 id`() {
        val obj = JsonRpc.parse(JsonRpc.notification("notifications/initialized"))!!
        assertEquals(null, JsonRpc.idOf(obj))
        assertEquals("notifications/initialized", JsonRpc.methodOf(obj))
    }

    @Test
    fun `错误响应被转成异常`() {
        val obj = JsonRpc.parse(
            """{"jsonrpc":"2.0","id":1,"error":{"code":-32600,"message":"Invalid Request"}}"""
        )!!
        val error = runCatching { JsonRpc.resultOrThrow(obj) }.exceptionOrNull()
        assertTrue(error is McpException)
        assertEquals(-32600, (error as McpException).rpcError?.code)
    }

    @Test
    fun `非法 JSON 返回 null`() {
        assertEquals(null, JsonRpc.parse("not json"))
        assertEquals(null, JsonRpc.parse(""))
    }
}
