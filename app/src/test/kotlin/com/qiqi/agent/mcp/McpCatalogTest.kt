package com.qiqi.agent.mcp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 应用目录数据的基本约束：分类存在、登录方式合法、地址完整。 */
class McpCatalogTest {

    @Test
    fun `目录里每条应用的分类都在分类表里`() {
        val known = McpCatalog.categories.map { it.first }.toSet()
        McpCatalog.entries.forEach { entry ->
            assertTrue("${entry.id} 分类未知：${entry.category}", entry.category in known)
        }
    }

    @Test
    fun `每条应用都有说明、地址与图标`() {
        McpCatalog.entries.forEach { entry ->
            assertTrue("${entry.id} 缺少说明", entry.summary.isNotBlank())
            assertTrue("${entry.id} 缺少详情", entry.about.isNotBlank())
            assertTrue("${entry.id} 地址不是 http", entry.url.startsWith("http"))
            assertTrue("${entry.id} 缺少图标", entry.icon.isNotBlank())
            assertTrue(
                "${entry.id} 登录方式未知：${entry.signIn}",
                entry.signIn in setOf("none", "apiKey", "oauth"),
            )
        }
    }

    @Test
    fun `填 Key 的应用都给了输入框标签与说明`() {
        McpCatalog.entries.filter { it.signIn == "apiKey" }.forEach { entry ->
            assertTrue("${entry.id} 缺少 Key 标签", entry.keyLabel.isNotBlank())
            assertTrue("${entry.id} 缺少 Key 说明", entry.keyHelp.isNotBlank())
            assertTrue("${entry.id} Key 位置未知：${entry.keyIn}", entry.keyIn in setOf("header", "query"))
        }
    }

    @Test
    fun `每个分类都有应用，id 不重复`() {
        val ids = McpCatalog.entries.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        McpCatalog.categories.forEach { (id, _) ->
            assertTrue("分类 $id 是空的", McpCatalog.inCategory(id).isNotEmpty())
        }
        assertNotNull(McpCatalog.byId("notion"))
        assertNotNull(McpCatalog.byId("didi"))
    }

    @Test
    fun `滴滴出行是填 Key 的应用且默认走查询参数`() {
        val didi = McpCatalog.byId("didi")!!
        assertEquals("apiKey", didi.signIn)
        assertEquals("https://mcp.didichuxing.com/mcp-servers", didi.url)
        assertEquals("query", didi.keyIn)
        assertEquals("key", didi.keyName)
    }
}
