package com.qiqi.agent.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryGraphTest {

    private fun item(text: String, heat: Int = 2, id: String = text.hashCode().toString()) =
        MemoryItem(
            id = id,
            text = text,
            heat = heat,
            createdAt = 1_700_000_000_000L,
            updatedAt = 1_700_000_000_000L,
            lastAccessAt = 1_700_000_000_000L,
        )

    @Test
    fun `空记忆不出图`() {
        val graph = MemoryGraphLayout.build(emptyList()) { 1.0 }
        assertTrue(graph.nodes.isEmpty())
        assertTrue(graph.links.isEmpty())
    }

    @Test
    fun `语音层落在内圈，全局落在最外圈`() {
        val conv = MemoryScope.Conversation("s1")
        val bot = MemoryScope.Bot("b1")
        val global = MemoryScope.Global
        val graph = MemoryGraphLayout.build(
            listOf(
                conv to item("对话里的记忆"),
                bot to item("Bot 的记忆"),
                global to item("全局记忆"),
            ),
        ) { 1.0 }

        fun radius(scopePrefix: String): Double {
            val node = graph.nodes.first { it.scopeKey.startsWith(scopePrefix) }
            val dx = node.x - 0.5
            val dy = node.y - 0.5
            return kotlin.math.sqrt((dx * dx + dy * dy).toDouble())
        }

        assertTrue("对话应比 Bot 靠里", radius("conv:") < radius("bot:"))
        assertTrue("Bot 应比全局靠里", radius("bot:") < radius("global"))
    }

    @Test
    fun `共享关键词的两条记忆会连起来，无关的不连`() {
        val scope = MemoryScope.Bot("b1")
        val graph = MemoryGraphLayout.build(
            listOf(
                scope to item("用户偏好青轴键盘", id = "a"),
                scope to item("用户买了一副青轴键盘", id = "b"),
                scope to item("用户的猫叫团子", id = "c"),
            ),
        ) { 1.0 }

        assertEquals(1, graph.links.size)
        val link = graph.links.single()
        assertEquals(setOf("bot:b1/a", "bot:b1/b"), setOf(link.from, link.to))
    }

    @Test
    fun `跨层不连线`() {
        val graph = MemoryGraphLayout.build(
            listOf(
                MemoryScope.Conversation("s1") to item("用户偏好青轴键盘", id = "a"),
                MemoryScope.Bot("b1") to item("用户偏好青轴键盘", id = "b"),
            ),
        ) { 1.0 }
        assertTrue(graph.links.isEmpty())
    }

    @Test
    fun `点选能命中附近的点，远处返回空`() {
        val graph = MemoryGraphLayout.build(
            listOf(MemoryScope.Bot("b1") to item("用户偏好青轴键盘")),
        ) { 1.0 }
        val node = graph.nodes.single()
        assertNotNull(MemoryGraphLayout.pick(graph, node.x, node.y))
        assertNull(MemoryGraphLayout.pick(graph, node.x + 0.5f, node.y + 0.5f))
    }

    @Test
    fun `节点大小随重要度增长`() {
        val scope = MemoryScope.Bot("b1")
        val graph = MemoryGraphLayout.build(
            listOf(
                scope to item("不重要的事", heat = 1, id = "low"),
                scope to item("很重要的事", heat = 3, id = "high"),
            ),
        ) { 1.0 }
        val low = graph.nodes.first { it.id.endsWith("low") }
        val high = graph.nodes.first { it.id.endsWith("high") }
        assertTrue(high.size > low.size)
    }
}
