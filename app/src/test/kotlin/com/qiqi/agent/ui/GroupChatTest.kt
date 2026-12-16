package com.qiqi.agent.ui

import com.qiqi.agent.core.model.ContentPart
import com.qiqi.agent.core.model.Message
import com.qiqi.agent.core.model.ToolCall
import com.qiqi.agent.core.model.ToolResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupChatTest {

    @Test
    fun `全员模式按成员顺序都发言且不动游标`() {
        val plan = planTurn(GroupReplyMode.ALL, listOf("a", "b", "c"), "随便说点什么", 1)
        assertEquals(listOf("a", "b", "c"), plan.speakers)
        assertEquals(1, plan.nextCursor)
    }

    @Test
    fun `只回被 at 到的成员`() {
        val names = mapOf("a" to "小七", "b" to "小八")
        val plan = planTurn(GroupReplyMode.MENTION, listOf("a", "b"), "@小八 你怎么看", 0, names)
        assertEquals(listOf("b"), plan.speakers)
    }

    @Test
    fun `没有 at 任何人时没人发言`() {
        val names = mapOf("a" to "小七")
        val plan = planTurn(GroupReplyMode.MENTION, listOf("a", "b"), "大家好", 0, names)
        assertTrue(plan.speakers.isEmpty())
    }

    @Test
    fun `@ 到多个就按成员顺序依次回`() {
        val names = mapOf("a" to "小七", "b" to "小八")
        val plan = planTurn(GroupReplyMode.MENTION, listOf("a", "b"), "@小八 @小七 都说说", 0, names)
        assertEquals(listOf("a", "b"), plan.speakers)
    }

    @Test
    fun `改名后仍可用 id 点到人`() {
        val plan = planTurn(GroupReplyMode.MENTION, listOf("a"), "@a 在吗", 0, emptyMap())
        assertEquals(listOf("a"), plan.speakers)
    }

    @Test
    fun `轮流模式每次只回一个人并推进游标`() {
        val first = planTurn(GroupReplyMode.ROTATE, listOf("a", "b", "c"), "1", 0)
        assertEquals(listOf("a"), first.speakers)
        assertEquals(1, first.nextCursor)

        val second = planTurn(GroupReplyMode.ROTATE, listOf("a", "b", "c"), "2", first.nextCursor)
        assertEquals(listOf("b"), second.speakers)
        assertEquals(2, second.nextCursor)

        val third = planTurn(GroupReplyMode.ROTATE, listOf("a", "b", "c"), "3", second.nextCursor)
        assertEquals(listOf("c"), third.speakers)
        // 转完一圈回到第一个
        assertEquals(0, third.nextCursor)
    }

    @Test
    fun `游标越界也能夹回范围内`() {
        val plan = planTurn(GroupReplyMode.ROTATE, listOf("a", "b"), "x", 7)
        assertEquals(listOf("b"), plan.speakers)
        assertEquals(0, plan.nextCursor)
    }

    @Test
    fun `没有成员时不发言`() {
        assertTrue(planTurn(GroupReplyMode.ALL, emptyList(), "x", 0).speakers.isEmpty())
    }

    @Test
    fun `群聊历史里别人说的话降为用户消息并带名字`() {
        val history = listOf(
            Message.User("大家好"),
            Message.Assistant(parts = listOf(ContentPart.Text("我是小八")), authorId = "b"),
            Message.Assistant(parts = listOf(ContentPart.Text("我是小七")), authorId = "a"),
        )

        val view = groupHistoryFor(history, selfId = "a") { id -> if (id == "b") "小八" else "小七" }

        assertEquals(3, view.size)
        assertTrue(view[0] is Message.User)
        val others = view[1] as Message.User
        assertEquals("【小八】我是小八", (others.parts.single() as ContentPart.Text).text)
        // 自己的话保持 assistant，模型才知道那是自己说过的
        assertTrue(view[2] is Message.Assistant)
    }

    @Test
    fun `别人发起的工具调用与结果不会进我的上下文`() {
        val history = listOf(
            Message.User("查一下天气"),
            Message.Assistant(
                parts = listOf(ContentPart.Text("我来看天气")),
                toolCalls = listOf(ToolCall("c1", "web_fetch", "{}")),
                authorId = "b",
            ),
            Message.Tool(ToolResult("c1", "晴 25 度")),
            Message.Assistant(parts = listOf(ContentPart.Text("今天晴")), authorId = "b"),
        )

        val view = groupHistoryFor(history, selfId = "a") { "小八" }

        // 工具消息被丢掉，只剩下两条降级的用户消息和最早的提问
        assertTrue(view.none { it is Message.Tool })
        assertEquals(3, view.size)
        assertEquals(
            "【小八】今天晴",
            (view.last().let { it as Message.User }.parts.single() as ContentPart.Text).text,
        )
    }

    @Test
    fun `单聊历史原样返回`() {
        val history = listOf(
            Message.User("你好"),
            Message.Assistant(parts = listOf(ContentPart.Text("你好呀"))),
        )
        val view = groupHistoryFor(history, selfId = null) { "谁" }
        assertEquals(history, view)
    }

    @Test
    fun `发言方式 id 解析未知值回到全员`() {
        assertEquals(GroupReplyMode.ALL, GroupReplyMode.of(null))
        assertEquals(GroupReplyMode.ALL, GroupReplyMode.of("whatever"))
        assertEquals(GroupReplyMode.ROTATE, GroupReplyMode.of("rotate"))
    }
}
