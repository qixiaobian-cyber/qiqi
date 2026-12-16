package com.qiqi.agent.ui

import com.qiqi.agent.core.model.Message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryTrimTest {

    private fun user(text: String) = Message.User(text)
    private fun reply(text: String) = Message.Assistant(text)

    @Test
    fun `未超过上限时原样返回`() {
        val source = listOf(user("a"), reply("b"), user("c"))
        assertEquals(source, trimHistory(source, 10))
    }

    @Test
    fun `系统提示始终保留`() {
        val source = listOf(
            Message.System("sys"),
            user("a"), reply("b"), user("c"), reply("d"),
        )
        val result = trimHistory(source, 2)

        assertTrue(result.first() is Message.System)
        assertEquals(3, result.size)
        assertEquals(listOf(user("c"), reply("d")), result.drop(1))
    }

    @Test
    fun `只保留最后 limit 条`() {
        val source = (1..10).flatMap { listOf(user("u$it"), reply("a$it")) }
        val result = trimHistory(source, 4)

        assertEquals(4, result.size)
        assertEquals(user("u9"), result.first())
        assertEquals(reply("a10"), result.last())
    }

    /**
     * 关键回归：截断点落在 tool 消息上时，它前面那条带 tool_calls 的
     * assistant 必须一起保留，否则历史非法。
     */
    @Test
    fun `截断点落在工具消息时向前扩到发起调用的助手消息`() {
        val source = listOf(
            user("查一下"),
            assistantWithToolCall("c1"),
            toolMessage("c1"),
            reply("查完了"),
            user("再查"),
            assistantWithToolCall("c2"),
            toolMessage("c2"),
        )
        // 只留 1 条会把 c2 的 tool 消息当成第一条，必须扩到它的 assistant
        val result = trimHistory(source, 1)

        assertTrue(result.first() is Message.Assistant)
        assertEquals(2, result.size)
        assertTrue(result[1] is Message.Tool)
    }

    @Test
    fun `上限小于等于零时不裁剪内容只保留系统提示`() {
        val source = listOf(Message.System("sys"), user("a"), reply("b"))
        val result = trimHistory(source, 0)

        assertEquals(listOf(Message.System("sys"), user("a"), reply("b")), result)
    }

    @Test
    fun `全是工具消息时不越界`() {
        val source = listOf(toolMessage("c1"), toolMessage("c2"))
        val result = trimHistory(source, 1)

        assertTrue(result.isNotEmpty())
    }
}
