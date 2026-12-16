package com.qiqi.agent.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryParserTest {

    private val sample = """
        # 核心记忆
        - 用户叫小林
        - 不吃香菜

        # 偏好
        - 喜欢简短回答
    """.trimIndent()

    @Test
    fun `按段落拆分条目`() {
        val entries = MemoryParser.parse(sample)
        assertEquals(3, entries.size)
        assertEquals("核心记忆", entries[0].section)
        assertEquals("用户叫小林", entries[0].text)
        assertEquals("偏好", entries[2].section)
        assertEquals("喜欢简短回答", entries[2].text)
    }

    @Test
    fun `空内容返回空列表`() {
        assertTrue(MemoryParser.parse("").isEmpty())
        assertTrue(MemoryParser.parse("# 只有标题").isEmpty())
    }

    @Test
    fun `星号列表也认`() {
        val entries = MemoryParser.parse("# 核心记忆\n* 用星号写的")
        assertEquals("用星号写的", entries.single().text)
    }

    @Test
    fun `删除一条只影响那一条`() {
        val entries = MemoryParser.parse(sample)
        val updated = MemoryParser.removeEntry(sample, entries[1])
        assertTrue(!updated.contains("不吃香菜"))
        assertTrue(updated.contains("用户叫小林"))
        assertTrue(updated.contains("喜欢简短回答"))
    }

    @Test
    fun `删除不存在的条目时原样返回`() {
        val missing = MemoryEntry("核心记忆", "不存在的内容")
        assertEquals(sample, MemoryParser.removeEntry(sample, missing))
    }

    @Test
    fun `删除后段落标题保留`() {
        val entries = MemoryParser.parse(sample)
        val updated = MemoryParser.removeEntry(sample, entries[0])
        assertTrue(updated.contains("# 核心记忆"))
        assertTrue(updated.contains("# 偏好"))
    }

    @Test
    fun `内容相同的条目只删第一条`() {
        val text = "# 核心记忆\n- 重复\n- 重复"
        val updated = MemoryParser.removeEntry(text, MemoryEntry("核心记忆", "重复"))
        // 剩一条，不是两条都没了
        assertEquals(1, updated.lines().count { it.trim() == "- 重复" })
    }
}
