package com.qiqi.agent.core

import com.qiqi.agent.core.model.ToolCall
import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.core.tool.Tool
import com.qiqi.agent.core.tool.ToolRegistry
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolRegistryTest {

    private fun tool(name: String, risk: ToolRisk) = object : Tool {
        override val spec = ToolSpec(
            name = name,
            description = "",
            parameters = buildJsonObject { },
            risk = risk,
        )

        override suspend fun execute(arguments: String) = ToolResult(callId = "", content = "")
    }

    @Test
    fun `readOnlyOnly keeps only read only tools`() {
        val registry = ToolRegistry(
            listOf(
                tool("read_file", ToolRisk.READ_ONLY),
                tool("grep", ToolRisk.READ_ONLY),
                tool("write_file", ToolRisk.SENSITIVE_WRITE),
                tool("shell", ToolRisk.IRREVERSIBLE),
            ),
        )

        val narrowed = registry.readOnlyOnly()

        assertEquals(listOf("read_file", "grep"), narrowed.specs.map { it.name })
        assertNotNull(narrowed.find("read_file"))
        assertNull(narrowed.find("write_file"))
        assertNull(narrowed.find("shell"))
    }

    @Test
    fun `readOnlyOnly on empty registry stays empty`() {
        assertEquals(emptyList<String>(), ToolRegistry.EMPTY.readOnlyOnly().specs.map { it.name })
    }

    @Test
    fun `mergeWith then readOnlyOnly still drops write tools`() {
        // 计划模式要收在合并之后：MCP、技能这些后加的工具也得一并降权
        val base = ToolRegistry(listOf(tool("read_file", ToolRisk.READ_ONLY)))
        val extra = ToolRegistry(
            listOf(
                tool("mcp_search", ToolRisk.READ_ONLY),
                tool("mcp_delete", ToolRisk.IRREVERSIBLE),
            ),
        )

        val merged = base.mergeWith(extra).readOnlyOnly()

        assertEquals(listOf("read_file", "mcp_search"), merged.specs.map { it.name })
    }
}

class StepParamTest {

    private val tool = object : Tool {
        override val spec = ToolSpec(
            name = "tap",
            description = "",
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("x") { put("type", "integer") }
                }
            },
        )

        override suspend fun execute(arguments: String) = ToolResult(callId = "", content = "")
    }

    @Test
    fun `每个工具声明里都注入 step 参数`() {
        val spec = ToolRegistry(listOf(tool)).specs.single()
        val properties = spec.parameters["properties"]!!.jsonObject
        assertTrue("step 应出现在 properties 里", "step" in properties)
        assertEquals("integer", properties["x"]!!.jsonObject["type"]!!.jsonPrimitive.content)
    }

    @Test
    fun `重复注入不会覆盖已有定义`() {
        val spec = ToolRegistry(listOf(tool)).specs.single()
        val again = ToolRegistry(listOf(tool)).specs.single()
        assertEquals(spec.parameters.toString(), again.parameters.toString())
    }

    @Test
    fun `从 arguments 提取 step`() {
        assertEquals("打开携程", ToolCall.extractStep("""{"step":"打开携程","name":"携程"}"""))
        assertEquals("", ToolCall.extractStep("""{"name":"携程"}"""))
        assertEquals("", ToolCall.extractStep("not json"))
    }
}
