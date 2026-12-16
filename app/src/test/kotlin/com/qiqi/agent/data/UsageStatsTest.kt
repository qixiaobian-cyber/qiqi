package com.qiqi.agent.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageStatsTest {

    private fun session(
        id: String,
        messages: List<StoredMessage>,
        createdAt: Long = 1000L,
        updatedAt: Long = 2000L,
    ) = StoredSession(
        id = id,
        title = id,
        createdAt = createdAt,
        updatedAt = updatedAt,
        messages = messages,
    )

    private fun msg(role: String, tokens: Int = 0, at: Long = 0, tools: List<StoredToolCall> = emptyList()) =
        StoredMessage(role = role, tokens = tokens, at = at, toolCalls = tools)

    @Test
    fun `空会话返回全零`() {
        val stats = StatsCalculator.compute(emptyList())
        assertEquals(0, stats.sessionCount)
        assertEquals(0, stats.messageCount)
        assertEquals(0, stats.tokens)
        assertTrue(stats.dailyMessages.isEmpty())
    }

    @Test
    fun `按角色统计消息数`() {
        val stats = StatsCalculator.compute(
            listOf(
                session(
                    "a",
                    listOf(
                        msg("system"),
                        msg("user"),
                        msg("assistant", tokens = 100),
                        msg("tool"),
                    ),
                )
            )
        )
        // system 是拼出来的上下文，不计入
        assertEquals(3, stats.messageCount)
        assertEquals(1, stats.userMessageCount)
        assertEquals(1, stats.assistantMessageCount)
        assertEquals(100, stats.tokens)
    }

    @Test
    fun `统计工具调用次数并排序`() {
        val stats = StatsCalculator.compute(
            listOf(
                session(
                    "a",
                    listOf(
                        msg("assistant", tools = listOf(
                            StoredToolCall("1", "read_file", "{}"),
                            StoredToolCall("2", "read_file", "{}"),
                            StoredToolCall("3", "web_fetch", "{}"),
                        )),
                    ),
                )
            )
        )
        assertEquals(3, stats.toolCallCount)
        assertEquals("read_file", stats.topTools[0].name)
        assertEquals(2, stats.topTools[0].count)
        assertEquals("web_fetch", stats.topTools[1].name)
    }

    @Test
    fun `多会话累加 token`() {
        val stats = StatsCalculator.compute(
            listOf(
                session("a", listOf(msg("assistant", tokens = 100))),
                session("b", listOf(msg("assistant", tokens = 250))),
            )
        )
        assertEquals(2, stats.sessionCount)
        assertEquals(350, stats.tokens)
        assertEquals(1, stats.averageMessagesPerSession)
    }

    @Test
    fun `近七天固定返回七个点`() {
        val stats = StatsCalculator.compute(
            listOf(session("a", listOf(msg("user")))),
            now = System.currentTimeMillis(),
        )
        assertEquals(7, stats.dailyMessages.size)
        assertEquals("今天", stats.dailyMessages.last().label)
        assertEquals("昨天", stats.dailyMessages[5].label)
    }

    @Test
    fun `今天的消息计入最后一格`() {
        val now = System.currentTimeMillis()
        val stats = StatsCalculator.compute(
            listOf(session("a", listOf(msg("user", at = now), msg("assistant", at = now)))),
            now = now,
        )
        assertEquals(2, stats.dailyMessages.last().count)
        assertEquals(1, stats.activeDays)
    }

    @Test
    fun `时间范围取所有会话的首尾`() {
        val stats = StatsCalculator.compute(
            listOf(
                session("a", listOf(msg("user")), createdAt = 500L, updatedAt = 600L),
                session("b", listOf(msg("user")), createdAt = 100L, updatedAt = 900L),
            )
        )
        assertEquals(100L, stats.firstAt)
        assertEquals(900L, stats.lastAt)
    }
}
