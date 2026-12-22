package com.qiqi.agent.ui

import com.qiqi.agent.core.model.ContentPart
import com.qiqi.agent.core.model.Message
import com.qiqi.agent.core.model.ToolCall
import com.qiqi.agent.core.model.ToolResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextCompressTest {

    private fun user(text: String) = Message.User(text)

    private fun assistant(text: String) = Message.Assistant(text)

    private fun toolRound(name: String): List<Message> = listOf(
        Message.Assistant(
            parts = listOf(ContentPart.Text("查一下")),
            toolCalls = listOf(ToolCall("call_1", name, "{}")),
        ),
        Message.Tool(ToolResult("call_1", "结果")),
    )

    @Test
    fun `split keeps the tail and cuts on a user message`() {
        val messages = listOf(user("a")) + assistant("b") + user("c") + assistant("d") +
            user("e") + assistant("f") + user("g") + assistant("h")
        val split = ContextCompress.split(messages, keep = 4) ?: error("should split")
        assertEquals(4, split.summarized.size)
        assertEquals(4, split.kept.size)
        assertTrue(split.kept.first() is Message.User)
        assertEquals("e", (split.kept.first() as Message.User).parts
            .filterIsInstance<ContentPart.Text>().joinToString("") { it.text })
    }

    @Test
    fun `second compression starts after the existing absolute summary watermark`() {
        val firstHistory = (0 until 4).flatMap { listOf(user("u$it"), assistant("a$it")) }
        val first = ContextCompress.split(firstHistory, keep = 4) ?: error("should split")
        assertEquals(4, first.upTo)
        assertEquals(firstHistory.take(4), first.summarized)

        val fullHistory = firstHistory + (4 until 8).flatMap { listOf(user("u$it"), assistant("a$it")) }
        val second = ContextCompress.split(fullHistory, keep = 4, startIndex = first.upTo)
            ?: error("should split newly added messages")
        assertEquals(12, second.upTo)
        assertEquals(fullHistory.subList(4, 12), second.summarized)
        assertEquals(fullHistory.subList(12, 16), second.kept)

        val applied = ContextCompress.apply(fullHistory, "摘要", second.upTo)
        assertEquals(5, applied.size)
        assertEquals(fullHistory.subList(12, 16), applied.drop(1))
    }

    @Test
    fun `split backs off so a tool result stays with its assistant`() {
        // keep 正好落在发起工具调用的那条助手消息上，切点必须往前挪到 user
        val messages = listOf(user("a"), assistant("b"), user("c")) +
            toolRound("read_file") + listOf(user("e"), assistant("f"))
        val split = ContextCompress.split(messages, keep = 4) ?: error("should split")
        assertEquals(2, split.summarized.size)
        assertEquals(5, split.kept.size)
        assertEquals("c", (split.kept.first() as Message.User).parts
            .filterIsInstance<ContentPart.Text>().joinToString("") { it.text })
        assertTrue(split.kept.any { it is Message.Tool })
        assertTrue(split.summarized.none { it is Message.Tool })
    }

    @Test
    fun `split gives up when the conversation is too short`() {
        val messages = listOf(user("a"), assistant("b"), user("c"))
        assertNull(ContextCompress.split(messages))
    }

    @Test
    fun `apply puts the summary after the system prompt and keeps the tail`() {
        val system = Message.System("规则")
        val messages = listOf(system, user("a"), assistant("b"), user("c"), assistant("d"))
        val applied = ContextCompress.apply(messages, "摘要内容", upTo = 2)
        assertEquals(4, applied.size)
        assertTrue(applied[0] is Message.System)
        val summary = applied[1] as Message.User
        val text = summary.parts.filterIsInstance<ContentPart.Text>().joinToString("") { it.text }
        assertTrue(text.startsWith(ContextCompress.HEADER))
        assertTrue(text.contains("摘要内容"))
        assertEquals("c", (applied[2] as Message.User).parts
            .filterIsInstance<ContentPart.Text>().joinToString("") { it.text })
    }

    @Test
    fun `apply is a no-op without a summary`() {
        val messages = listOf(user("a"), assistant("b"))
        assertEquals(messages, ContextCompress.apply(messages, null, 1))
        assertEquals(messages, ContextCompress.apply(messages, "  ", 1))
        assertEquals(messages, ContextCompress.apply(messages, "摘要", 0))
    }

    @Test
    fun `apply ignores a stale watermark instead of dropping the full history`() {
        val messages = listOf(user("a"), assistant("b"))
        assertEquals(messages, ContextCompress.apply(messages, "摘要", upTo = 99))
    }

    @Test
    fun `restore clears a watermark that exceeds the stored history`() {
        assertEquals(ContextCompress.SummaryState("摘要", 2), ContextCompress.restore("摘要", 2, 3))
        assertEquals(ContextCompress.SummaryState(null, 0), ContextCompress.restore("摘要", 4, 3))
        assertEquals(ContextCompress.SummaryState(null, 0), ContextCompress.restore("摘要", 2, 3, watermarkVersion = 0))
        assertEquals(ContextCompress.SummaryState(null, 0), ContextCompress.restore(null, 2, 3))
    }

    @Test
    fun `transcript labels roles and notes tool calls`() {
        val text = ContextCompress.transcript(
            listOf(user("你好"), assistant("在")) + toolRound("read_file"),
        )
        assertTrue(text.contains("用户：你好"))
        assertTrue(text.contains("助手：在"))
        assertTrue(text.contains("调用工具：read_file"))
        assertTrue(text.contains("工具结果：结果"))
    }

    @Test
    fun `transcript counts images instead of dumping data urls`() {
        val message = Message.User(
            listOf(ContentPart.Text("看图"), ContentPart.Image("data:image/jpeg;base64,AAAA")),
        )
        val text = ContextCompress.transcript(listOf(message))
        assertTrue(text.contains("附图 1 张"))
        assertTrue(!text.contains("base64"))
    }

    @Test
    fun `summary prompt carries the previous summary forward`() {
        val prompt = ContextCompress.summaryPrompt("旧摘要", "用户：新问题")
        assertTrue(prompt.contains("旧摘要"))
        assertTrue(prompt.contains("用户：新问题"))
        assertTrue(prompt.contains("600 字"))
    }
}
