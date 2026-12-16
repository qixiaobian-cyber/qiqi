package com.qiqi.agent.memory

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryMapExportTest {

    private fun item(text: String, id: String, heat: Int = 2) = MemoryItem(
        id = id,
        text = text,
        heat = heat,
        createdAt = 1_700_000_000_000L,
        updatedAt = 1_700_000_000_000L,
        lastAccessAt = 1_700_000_000_000L,
    )

    private val graph = MemoryGraphLayout.build(
        listOf(
            MemoryScope.Conversation("s1") to item("本对话在挑显示器", "a"),
            MemoryScope.Bot("b1") to item("用户偏好 27 寸 4K", "b"),
            MemoryScope.Global to item("用户住在杭州", "c"),
        ),
    ) { 1.0 }

    @Test
    fun `导出的 HTML 是自包含的`() {
        val html = MemoryMapExport.html(graph, "我的记忆", 1_700_000_000_000L)
        assertTrue(html.startsWith("<!DOCTYPE html>"))
        // 不引用任何外部资源，双击就能看
        assertFalse(html.contains("http://"))
        assertFalse(html.contains("https://"))
        assertFalse(html.contains("<script"))
        // 每条记忆都在 SVG 的 title 里，悬停可见
        assertTrue(html.contains("本对话在挑显示器"))
        assertTrue(html.contains("用户偏好 27 寸 4K"))
        assertTrue(html.contains("用户住在杭州"))
    }

    @Test
    fun `节点数与统计写进页面`() {
        val html = MemoryMapExport.html(graph, "我的记忆", 1_700_000_000_000L)
        assertTrue(html.contains("共 ${graph.nodes.size} 条记忆"))
        // 表格每行一条
        assertTrue(html.contains("27 寸"))
        assertTrue(html.contains("留存"))
    }

    @Test
    fun `特殊字符被转义，不会破坏结构`() {
        val tricky = MemoryGraphLayout.build(
            listOf(MemoryScope.Bot("b1") to item("<b>危险</b> & \"引号\"", "x")),
        ) { 1.0 }
        val html = MemoryMapExport.html(tricky, "记忆 <x>", 1L)
        assertFalse(html.contains("<b>危险</b>"))
        assertTrue(html.contains("&lt;b&gt;危险&lt;/b&gt;"))
        assertTrue(html.contains("记忆 &lt;x&gt;"))
    }

    @Test
    fun `空图谱也能导出成可读页面`() {
        val html = MemoryMapExport.html(MemoryGraphData(emptyList(), emptyList()), "空", 1L)
        assertTrue(html.contains("共 0 条记忆"))
        assertTrue(html.contains("</html>"))
    }
}
