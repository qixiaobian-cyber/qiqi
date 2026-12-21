package com.qiqi.agent.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatScrollAnchorTest {
    private fun user(id: String) = UiMessage(id = id, role = UiMessage.Role.USER, text = "消息", at = 0)
    private fun assistant(id: String) = UiMessage(id = id, role = UiMessage.Role.ASSISTANT, text = "回复", at = 0)

    @Test
    fun `载入历史时从底边开始且不重复请求滚动`() {
        val messages = listOf(user("u1"), assistant("a1"))
        val anchor = ChatScrollAnchor(messages)
        assertTrue(anchor.following)
        assertFalse(anchor.onMessagesChanged(messages))
    }

    @Test
    fun `首条用户消息只请求一次跟底`() {
        val anchor = ChatScrollAnchor(emptyList())
        val messages = listOf(user("u1"))
        assertTrue(anchor.onMessagesChanged(messages))
        assertFalse(anchor.onMessagesChanged(messages))
    }

    @Test
    fun `用户查看历史时发送新消息仍回到最新一轮`() {
        val messages = listOf(user("u1"), assistant("a1"))
        val anchor = ChatScrollAnchor(messages)
        anchor.onScroll(isScrollInProgress = true, canScrollBackward = true)
        assertFalse(anchor.following)
        assertTrue(anchor.onMessagesChanged(messages + user("u2") + assistant("a2")))
        assertTrue(anchor.following)
    }

    @Test
    fun `新轮的时间签和轮头不参与是否跟底的判断`() {
        val messages = listOf(user("u1"), assistant("a1"))
        val rows = buildRows(messages + user("u2").copy(at = 120_000) + assistant("a2").copy(text = "", at = 120_001))
        val display = buildDisplay(rows, setOf("u2"), "u2", true) { false }
        assertTrue(display.size - messages.size > 2)
        assertTrue(ChatScrollAnchor(messages).onMessagesChanged(rows.map { it.message }))
    }

    @Test
    fun `连续流式文字和思考增长不发出滚动请求`() {
        val messages = listOf(user("u1"), assistant("a1"))
        val anchor = ChatScrollAnchor(messages)
        repeat(200) { length ->
            val updated = messages.dropLast(1) + messages.last().copy(
                text = "文字\n".repeat(length),
                reasoning = "思考".repeat(length),
            )
            assertFalse(anchor.onMessagesChanged(updated))
        }
        assertTrue(anchor.following)
    }

    @Test
    fun `底边锚定时新助手或工具项请求跟底`() {
        val messages = listOf(user("u1"), assistant("a1"))
        val anchor = ChatScrollAnchor(messages)
        val withTool = messages + UiMessage(id = "t1", role = UiMessage.Role.TOOL, text = "读取")
        assertTrue(anchor.onMessagesChanged(withTool))
        assertTrue(anchor.onMessagesChanged(withTool + assistant("a2")))
    }

    @Test
    fun `手动翻历史后新增助手消息不抢位置`() {
        val messages = listOf(user("u1"), assistant("a1"))
        val anchor = ChatScrollAnchor(messages)
        anchor.onScroll(isScrollInProgress = true, canScrollBackward = true)
        assertFalse(anchor.onMessagesChanged(messages + assistant("a2")))
        assertFalse(anchor.following)
    }

    @Test
    fun `一条超长回复内部滚动也会暂停跟底`() {
        val messages = listOf(assistant("a1").copy(text = "长回复\n".repeat(200)))
        val anchor = ChatScrollAnchor(messages)
        anchor.onScroll(isScrollInProgress = true, canScrollBackward = true)
        assertFalse(anchor.following)
        assertFalse(anchor.onMessagesChanged(messages + assistant("a2")))
    }

    @Test
    fun `布局变化而非用户滚动不会取消已有跟底状态`() {
        val messages = listOf(user("u1"), assistant("a1"))
        val anchor = ChatScrollAnchor(messages)
        anchor.onScroll(isScrollInProgress = false, canScrollBackward = true)
        assertTrue(anchor.following)
        assertTrue(anchor.onMessagesChanged(messages + assistant("a2")))
    }

    @Test
    fun `回到列表底边后恢复跟底`() {
        val messages = listOf(user("u1"), assistant("a1"))
        val anchor = ChatScrollAnchor(messages)
        anchor.onScroll(isScrollInProgress = true, canScrollBackward = true)
        anchor.onScroll(isScrollInProgress = false, canScrollBackward = false)
        assertTrue(anchor.onMessagesChanged(messages + assistant("a2")))
    }

    @Test
    fun `查找历史后新回复不会抢走查找位置`() {
        val messages = listOf(user("u1"), assistant("a1"))
        val anchor = ChatScrollAnchor(messages)
        anchor.pause()
        assertFalse(anchor.onMessagesChanged(messages + assistant("a2")))
    }

    @Test
    fun `回到底部按钮恢复跟底`() {
        val messages = listOf(user("u1"), assistant("a1"))
        val anchor = ChatScrollAnchor(messages)
        anchor.pause()
        anchor.follow()
        assertTrue(anchor.onMessagesChanged(messages + assistant("a2")))
    }

    @Test
    fun `切换会话使用独立锚定状态`() {
        val first = ChatScrollAnchor(listOf(user("u1"), assistant("a1")))
        first.pause()
        val second = ChatScrollAnchor(listOf(user("u2"), assistant("a2")))
        assertFalse(first.following)
        assertTrue(second.following)
        assertFalse(second.onMessagesChanged(listOf(user("u2"), assistant("a2"))))
    }

    @Test
    fun `同一条消息更新用量不会重复请求跟底`() {
        val messages = listOf(user("u1"), assistant("a1"))
        val anchor = ChatScrollAnchor(messages)
        assertFalse(anchor.onMessagesChanged(messages.dropLast(1) + messages.last().copy(tokens = 200)))
    }
}
