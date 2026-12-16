package com.qiqi.agent.persona

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SoulStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun store() = SoulStore(File(temp.root, "SOUL.md"))

    @Test
    fun `保存后能读回`() {
        val store = store()
        val soul = Soul(
            summary = "话少但靠谱",
            tone = "简短直接",
            traits = listOf("不废话", "会主动补细节"),
            updatedAt = 1_700_000_000_000,
            basedOnTurns = 12,
        )
        store.save(soul)

        val loaded = store.load()
        assertEquals("话少但靠谱", loaded.summary)
        assertEquals("简短直接", loaded.tone)
        assertEquals(listOf("不废话", "会主动补细节"), loaded.traits)
        assertEquals(12, loaded.basedOnTurns)
    }

    @Test
    fun `没有文件时是空 Soul`() {
        assertTrue(store().load().isEmpty)
    }

    @Test
    fun `清空后回到空状态`() {
        val store = store()
        store.save(Soul(summary = "x"))
        store.clear()
        assertTrue(store.load().isEmpty)
    }

    @Test
    fun `生成系统提示段落`() {
        val text = Soul(summary = "话少", tone = "直接", traits = listOf("不废话"))
            .toPromptSection()
        assertTrue(text.contains("概括：话少"))
        assertTrue(text.contains("说话方式：直接"))
        assertTrue(text.contains("不废话"))
    }

    @Test
    fun `空 Soul 不生成段落`() {
        assertEquals("", Soul().toPromptSection())
    }

    @Test
    fun `空 Soul 攒够三轮才沉淀`() {
        val store = store()
        assertFalse(store.shouldDistill(2, Soul()))
        assertTrue(store.shouldDistill(3, Soul()))
    }

    @Test
    fun `已有 Soul 时按间隔沉淀`() {
        val store = store()
        val existing = Soul(summary = "x", basedOnTurns = 10)
        assertFalse(store.shouldDistill(15, existing, every = 10))
        assertTrue(store.shouldDistill(20, existing, every = 10))
    }

    @Test
    fun `文件被手改坏了也能读`() {
        val file = File(temp.root, "SOUL.md")
        file.writeText("# Soul\n随便写点\n- 概括：还是能认出来\n- 特征：a；b")
        val soul = SoulStore(file).load()
        assertEquals("还是能认出来", soul.summary)
        assertEquals(listOf("a", "b"), soul.traits)
    }
}
