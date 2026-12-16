package com.qiqi.agent.memory

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MemoryStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun store() = MemoryStore(File(temp.root, "MEMORY.md"))

    @Test
    fun `空记忆返回空快照`() {
        val snapshot = store().read()
        assertEquals("", snapshot.content)
        assertTrue(snapshot.revision.isNotEmpty())
    }

    @Test
    fun `写入后可读回`() {
        val store = store()
        store.write("# 核心记忆\n用户喜欢简洁的回答", null)
        assertTrue(store.read().content.contains("简洁"))
    }

    @Test
    fun `revision 随内容变化`() {
        val store = store()
        val before = store.read().revision
        store.write("新内容", null)
        assertNotEquals(before, store.read().revision)
    }

    @Test
    fun `revision 匹配时写入成功`() {
        val store = store()
        store.write("初始", null)
        val rev = store.read().revision

        val result = store.write("更新后", rev)
        assertTrue(result.isSuccess)
        assertEquals("更新后", store.read().content)
    }

    @Test
    fun `revision 不匹配时拒绝写入`() {
        val store = store()
        store.write("初始", null)
        val stale = store.read().revision
        store.write("被别人改了", null)

        val result = store.write("我的修改", stale)
        assertTrue("过期 revision 必须被拒绝", result.isFailure)
        assertEquals("别人的改动不能被覆盖", "被别人改了", store.read().content)
    }

    @Test
    fun `只注入核心记忆段`() {
        val store = store()
        store.write(
            """
            # 核心记忆
            用户叫小明，喜欢 Python

            # 其他记录
            这些不该被自动注入
            """.trimIndent(),
            null,
        )

        val context = store.promptContext()
        assertTrue(context.contains("小明"))
        assertFalse("非核心段不应注入", context.contains("不该被自动注入"))
    }

    @Test
    fun `没有核心记忆标题时不注入`() {
        val store = store()
        store.write("# 随便什么\n内容", null)
        assertEquals("", store.promptContext())
    }

    @Test
    fun `核心记忆超预算时截断`() {
        val store = store()
        val long = "# 核心记忆\n" + "x".repeat(10_000)
        store.write(long, null)

        val context = store.promptContext()
        assertTrue("应被截断", context.contains("已截断"))
        assertTrue(context.length < 6000)
    }

    @Test
    fun `子标题不会提前结束核心段`() {
        val store = store()
        store.write(
            """
            # 核心记忆
            ## 偏好
            喜欢简洁
            ## 背景
            做后端开发
            """.trimIndent(),
            null,
        )

        val context = store.promptContext()
        assertTrue(context.contains("喜欢简洁"))
        assertTrue(context.contains("做后端开发"))
    }
}

class MemoryToolsTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun store() = MemoryStore(File(temp.root, "MEMORY.md"))

    @Test
    fun `读取空记忆给出提示`() = runTest {
        val result = MemoryReadTool(store()).execute("{}")
        assertTrue(result.content.contains("空的"))
    }

    @Test
    fun `写入需要正确 revision`() = runTest {
        val store = store()
        // 空记忆时 read 只返回提示，先写入一条才有 revision
        store.write("初始内容", null)
        val read = MemoryReadTool(store).execute("{}")
        val revision = read.content.lineSequence()
            .first { it.startsWith("revision:") }
            .removePrefix("revision:")
            .trim()

        val result = MemoryWriteTool(store).execute(
            """{"content":"# 核心记忆\n测试","revision":"$revision"}"""
        )
        assertFalse(result.isError)
        assertTrue(store.read().content.contains("测试"))
    }

    @Test
    fun `错误 revision 被拒绝`() = runTest {
        val store = store()
        store.write("初始", null)
        val result = MemoryWriteTool(store).execute(
            """{"content":"覆盖","revision":"deadbeef"}"""
        )
        assertTrue(result.isError)
    }
}
