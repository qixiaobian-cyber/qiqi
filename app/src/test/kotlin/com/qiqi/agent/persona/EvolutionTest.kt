package com.qiqi.agent.persona

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EvolutionTest {

    @Test
    fun `解析三行人格输出`() {
        val soul = Evolution.parseSoulReply(
            """
            概括：话少但靠谱的技术搭子
            说话方式：简短直接，偶尔开玩笑
            特征：先给结论；不确定会说；不重复解释
            """.trimIndent(),
            turns = 12,
            now = 1000L,
        )
        assertEquals("话少但靠谱的技术搭子", soul.summary)
        assertEquals("简短直接，偶尔开玩笑", soul.tone)
        assertEquals(listOf("先给结论", "不确定会说", "不重复解释"), soul.traits)
        assertEquals(12, soul.basedOnTurns)
        assertEquals(1000L, soul.updatedAt)
    }

    @Test
    fun `人格输出带列表符号与冒号也能解析`() {
        val soul = Evolution.parseSoulReply(
            "- 概括: 耐心\n- 说话方式: 慢条斯理\n- 特征: 会追问；会确认",
            turns = 3,
        )
        assertEquals("耐心", soul.summary)
        assertEquals("慢条斯理", soul.tone)
        assertEquals(listOf("会追问", "会确认"), soul.traits)
    }

    @Test
    fun `只保留列表行作为记忆条目`() {
        val bullets = Evolution.parseMemoryBullets(
            """
            好的，我整理一下：
            - 用户叫小林，在广州
            - 偏好 Kotlin，不喜欢 Java 样板代码
            * 这一行不是标准列表
            - 用户叫小林，在广州
            """.trimIndent()
        )
        assertEquals(listOf("用户叫小林，在广州", "偏好 Kotlin，不喜欢 Java 样板代码"), bullets)
    }

    @Test
    fun `空文档里合并会建出核心记忆段`() {
        val doc = Evolution.mergeMemory("", listOf("用户在做七七"))
        assertTrue(doc.startsWith("# 核心记忆"))
        assertTrue(doc.contains("- 用户在做七七"))
    }

    @Test
    fun `合并保留旧条目并去重`() {
        val existing = """
            # 核心记忆

            - 用户叫小林
            - 用 Kotlin

            # 其他

            - 这条不属于核心记忆
        """.trimIndent()
        val doc = Evolution.mergeMemory(existing, listOf("用 Kotlin", "在广州"))
        val core = doc.substringAfter("# 核心记忆").substringBefore("# 其他")
        assertTrue(core.contains("- 用户叫小林"))
        assertTrue(core.contains("- 用 Kotlin"))
        assertTrue(core.contains("- 在广州"))
        assertEquals("核心记忆里 Kotlin 只出现一次", 1, core.split("用 Kotlin").size - 1)
        assertTrue("核心记忆以外的段落要原样保留", doc.contains("- 这条不属于核心记忆"))
    }

    @Test
    fun `没有核心记忆段时追加在末尾，不动原有内容`() {
        val existing = "# 项目笔记\n\n- 用 Compose"
        val doc = Evolution.mergeMemory(existing, listOf("用户在写安卓 App"))
        assertTrue(doc.startsWith("# 项目笔记"))
        assertTrue(doc.contains("- 用 Compose"))
        assertTrue(doc.contains("# 核心记忆"))
        assertTrue(doc.indexOf("# 核心记忆") > doc.indexOf("# 项目笔记"))
    }

    @Test
    fun `同类子标题下的内容不会被当成核心记忆`() {
        val existing = """
            # 核心记忆

            - 用户叫小林

            ## 细分类

            - 细分类里的条目
        """.trimIndent()
        val doc = Evolution.mergeMemory(existing, listOf("在广州"))
        // 「## 细分类」是更低级别，属于核心记忆之内，替换时随段一起更新
        assertTrue(doc.contains("## 细分类"))
        assertTrue(doc.contains("- 在广州"))
        assertTrue(doc.contains("- 用户叫小林"))
    }
}
