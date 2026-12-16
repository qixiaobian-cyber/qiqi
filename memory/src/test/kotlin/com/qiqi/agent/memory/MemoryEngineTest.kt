package com.qiqi.agent.memory

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MemoryEngineTest {

    private val dir = File(System.getProperty("java.io.tmpdir"), "mem-engine-test-${System.nanoTime()}")
    private val bot = MemoryScope.Bot("bot1")
    private val group = MemoryScope.Group("grp1")
    private val conv = MemoryScope.Conversation("s1")

    private fun engine(clock: () -> Long = { 1_700_000_000_000L }) = MemoryEngine(dir, clock)

    @After
    fun clean() {
        dir.deleteRecursively()
    }

    @Test
    fun `写入后能按作用域读回`() {
        val e = engine()
        e.remember(bot, "用户叫小林，在做安卓开发")
        assertEquals(1, e.items(bot).size)
        // 层与层之间互不可见
        assertTrue(e.items(conv).isEmpty())
        assertTrue(e.items(group).isEmpty())
    }

    @Test
    fun `相似内容合并成一条并强化`() {
        val e = engine()
        e.remember(bot, "用户在做安卓开发，主语言 Kotlin")
        val again = e.remember(bot, "用户在做安卓开发 主语言 Kotlin")
        assertTrue(again.merged)
        assertEquals(1, e.items(bot).size)
        assertEquals(1, e.items(bot).single().hits)
    }

    @Test
    fun `不同内容不会误合并`() {
        val e = engine()
        e.remember(bot, "用户喜欢喝黑咖啡")
        val second = e.remember(bot, "用户的猫叫团子")
        assertFalse(second.merged)
        assertEquals(2, e.items(bot).size)
    }

    @Test
    fun `中文按二元组检索`() {
        val e = engine()
        e.remember(bot, "用户周末常去爬香山")
        val hits = e.search(listOf(bot), "香山")
        assertEquals(1, hits.size)
        assertTrue(hits.single().item.text.contains("香山"))
    }

    @Test
    fun `检索可以跨层，但只覆盖传入的那些层`() {
        val e = engine()
        e.remember(conv, "这次对话在选键盘")
        e.remember(bot, "用户偏好青轴键盘")
        e.remember(group, "群里聊过键盘团购")

        assertEquals(2, e.search(listOf(conv, bot), "键盘").size)
        assertEquals(3, e.search(listOf(conv, bot, group), "键盘").size)
        // 只给对话层时看不到 Bot 层的记忆
        assertEquals(1, e.search(listOf(conv), "键盘").size)
    }

    @Test
    fun `敏感内容不写进记忆`() {
        val e = engine()
        var failed = false
        runCatching { e.remember(bot, "用户银行卡密码是 123456") }.onFailure { failed = true }
        assertTrue(failed)
        assertTrue(e.items(bot).isEmpty())
    }

    @Test
    fun `什么都没搜到时返回空而不是瞎猜`() {
        val e = engine()
        e.remember(bot, "用户喜欢喝黑咖啡")
        assertTrue(e.search(listOf(bot), "量子力学").isEmpty())
    }

    @Test
    fun `久未命中的记忆留存会下降，固定条目不掉`() {
        var clock = 1_700_000_000_000L
        val e = engine { clock }
        e.remember(bot, "用户住在杭州", heat = 2)
        e.remember(bot, "用户的生日是 3 月 2 日", heat = 3, pinned = true)

        val fresh = e.items(bot).associateBy { it.text }
        val before = fresh.getValue("用户住在杭州").let { e.retention(it, clock) }
        assertEquals(1.0, before, 0.001)

        clock += 30L * 24 * 60 * 60 * 1000
        val after = fresh.getValue("用户住在杭州").let { e.retention(it, clock) }
        assertTrue("30 天后应明显衰减，实际 $after", after < 0.1)
        // 固定的那条不受影响
        val pinned = fresh.getValue("用户的生日是 3 月 2 日")
        assertEquals(1.0, e.retention(pinned, clock), 0.001)
    }

    @Test
    fun `注入块只带当前可见层且按预算截断`() {
        var clock = 1_700_000_000_000L
        val e = engine { clock }
        e.remember(conv, "本对话在挑显示器")
        e.remember(bot, "用户偏好 27 寸 4K")
        e.remember(group, "群里约了下周聚餐")

        val block = e.promptBlock(listOf(conv to "本对话", bot to "关于用户"), budget = 400)
        assertTrue(block.contains("【记忆·本对话】"))
        assertTrue(block.contains("显示器"))
        assertTrue(block.contains("27 寸"))
        // 群层没传进来，所以不该出现
        assertFalse(block.contains("聚餐"))
    }

    @Test
    fun `忘记是软删除，条目不再出现`() {
        val e = engine()
        val item = e.remember(bot, "用户以前用 iPhone").item
        assertTrue(e.forget(bot, item.id))
        assertTrue(e.items(bot).isEmpty())
        assertTrue(e.items(bot, includeRetired = true).single().retired)
    }

    @Test
    fun `作用域文件名可逆向解析`() {
        val e = engine()
        e.remember(conv, "这条只在当前对话可见")
        assertEquals(1, e.stats()["conv:s1"])
    }
}
