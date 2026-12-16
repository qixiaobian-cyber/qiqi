package com.qiqi.agent.dream

import com.qiqi.agent.data.StoredMessage
import com.qiqi.agent.data.StoredPart
import com.qiqi.agent.data.StoredSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class DreamTextTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = LocalDateTime.of(2026, 11, 11, 9, 30)
        .atZone(zone).toInstant().toEpochMilli()

    private fun line(role: String, text: String, at: Long = 0) = StoredMessage(
        role = role,
        parts = listOf(StoredPart("text", text = text)),
        at = at,
    )

    private fun session(
        id: String,
        botId: String?,
        updatedAt: Long,
        messages: List<StoredMessage>,
        title: String = "会话 $id",
    ) = StoredSession(id, title, updatedAt, updatedAt, messages, botId = botId)

    private fun millis(day: Int, hour: Int = 0): Long =
        LocalDateTime.of(2026, 11, day, hour, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `昨天窗口按本地自然日切分`() {
        val window = DreamText.dayWindow(now, zone)
        assertEquals(millis(10), window.first)
        assertEquals(millis(11) - 1, window.last)
        assertEquals("11月10日", DreamText.label(window.first, zone))
        assertEquals("2026-11-11", DreamText.dayKey(now, zone))
    }

    @Test
    fun `下一个凌晨用日历推算而不是固定加二十四小时`() {
        val before = LocalDateTime.of(2026, 11, 11, 2, 0).atZone(zone).toInstant().toEpochMilli()
        val after = LocalDateTime.of(2026, 11, 11, 4, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(3_600_000L, DreamText.nextRunDelay(before, zone))
        assertEquals(23 * 3_600_000L, DreamText.nextRunDelay(after, zone))
    }

    @Test
    fun `群聊会话按成员分发到各自的复盘里`() {
        val groupSession = StoredSession(
            id = "g1",
            title = "周末计划",
            createdAt = millis(10, 10),
            updatedAt = millis(10, 10),
            messages = listOf(
                StoredMessage(
                    role = "user",
                    parts = listOf(StoredPart("text", text = "去哪玩")),
                    at = millis(10, 10),
                ),
                StoredMessage(
                    role = "assistant",
                    parts = listOf(StoredPart("text", text = "去海边")),
                    at = millis(10, 11),
                    author = "bot2",
                ),
            ),
            groupId = "grp",
        )
        val groups = DreamText.groupSessions(
            sessions = listOf(groupSession),
            window = DreamText.dayWindow(now, zone),
            membersOfGroup = { if (it == "grp") listOf("bot1", "bot2") else emptyList() },
            nameOf = { if (it == "bot2") "小八" else "小七" },
        )

        // 两个成员各拿到一份，而不是各自只看到自己说的那半段
        assertEquals(setOf("bot1", "bot2"), groups.mapNotNull { it.botId }.toSet())
        assertEquals(2, groups.size)
        val second = groups.first { it.botId == "bot2" }.lines
        assertTrue(second.any { it.startsWith("小八：去海边") })
        assertTrue(second.any { it.startsWith("用户：去哪玩") })
        assertEquals(listOf("周末计划"), groups.first { it.botId == "bot1" }.sessionTitles)
    }

    @Test
    fun `按 Bot 分组且只收窗口内的可见文本`() {
        val sessions = listOf(
            session("a", "bot1", millis(10, 12), listOf(
                line("user", "早上改了首页", millis(10, 8)),
                line("assistant", "好的", millis(10, 8)),
                line("tool", "不该出现"),
                line("user", "前天的", millis(9, 8)),
            )),
            session("b", "bot1", millis(10, 13), listOf(line("user", "又改了配色", millis(10, 9)))),
            session("c", null, millis(10, 14), listOf(line("user", "全局聊了一句", millis(10, 10)))),
            session(DreamText.RECAP_SESSION_ID, "bot1", millis(10, 15), listOf(
                line("assistant", "昨天的回顾", millis(10, 11)),
            )),
        )
        val groups = DreamText.groupSessions(sessions, DreamText.dayWindow(now, zone))
        assertEquals(2, groups.size)
        assertEquals("bot1", groups[0].botId)
        assertEquals(listOf("用户：早上改了首页", "七七：好的", "用户：又改了配色"), groups[0].lines)
        assertEquals(listOf("会话 a", "会话 b"), groups[0].sessionTitles)
        assertEquals(null, groups[1].botId)
        assertEquals(listOf("用户：全局聊了一句"), groups[1].lines)
    }

    @Test
    fun `老消息没有时间时退回会话更新时间`() {
        val sessions = listOf(
            session("a", null, millis(10, 12), listOf(line("user", "旧数据"))),
            session("b", null, millis(9, 12), listOf(line("user", "更早的旧数据"))),
        )
        val groups = DreamText.groupSessions(sessions, DreamText.dayWindow(now, zone))
        assertEquals(listOf("用户：旧数据"), groups.single().lines)
    }

    @Test
    fun `只保留最近四十行并从尾部截字符`() {
        val lines = (1..80).map { "用户：第 $it 条" }
        assertEquals(40, DreamText.transcriptLines(lines).size)
        assertTrue(DreamText.transcriptLines(lines).last().contains("第 80 条"))
        val long = lines.map { it + "x".repeat(500) }
        val transcript = DreamText.transcript(long)
        assertEquals(DreamText.TRANSCRIPT_LIMIT, transcript.length)
        assertTrue(transcript.contains("第 80 条"))
        assertFalse(transcript.contains("第 10 条"))
    }

    @Test
    fun `复盘文本解析只留列表行并去重`() {
        val text = """
            好的，整理如下：
            - 主要聊了首页改版
            • 还差一份验收清单
            - 主要聊了首页改版
            - （无）
            代码块里的 - 不是要点
            - ${"很长".repeat(100)}
        """.trimIndent()
        val clean = DreamText.cleanReview(text)
        assertEquals(3, clean.size)
        assertTrue(clean[0].contains("首页改版"))
        assertTrue(clean[2].endsWith("…"))
    }

    @Test
    fun `回顾消息带日期 身份 条数与更新状态`() {
        val body = DreamText.recapBody(
            "11月10日",
            listOf(
                DreamText.RecapEntry("七七", listOf("聊了首页", "待验收"), 3, true, true),
                DreamText.RecapEntry("小助手", emptyList(), 1, false, false),
            ),
        )
        assertTrue(body.startsWith("11月10日 · 梦境复盘"))
        assertTrue(body.contains("【七七】3 条对话"))
        assertTrue(body.contains("- 聊了首页"))
        assertTrue(body.contains("人格已更新 · 记忆已更新"))
        assertTrue(body.contains("- 这次没有整理出要点"))
    }

    @Test
    fun `无对话时回顾与通知都给明确回执`() {
        val body = DreamText.recapBody("11月10日", emptyList())
        assertTrue(body.contains("没有新的对话"))
        assertTrue(DreamText.notificationSummary(emptyList()).contains("没有新的对话"))
        assertEquals(
            "复盘了 2 个身份、共 5 条对话，结果已写进「梦境复盘」会话。",
            DreamText.notificationSummary(
                listOf(
                    DreamText.RecapEntry("a", emptyList(), 2, false, false),
                    DreamText.RecapEntry("b", emptyList(), 3, false, false),
                )
            ),
        )
    }

    @Test
    fun `滚动窗口与提示词不依赖设备语言`() {
        val window = DreamText.rollingWindow(now, 24)
        assertEquals(now - 24 * 3_600_000L, window.first)
        assertEquals(now - 1, window.last)
        assertTrue(DreamText.reviewPrompt("用户：你好").contains("2-4 条短句"))
        assertTrue(DreamText.reviewPrompt("用户：你好").contains("用户：你好"))
        assertEquals(LocalDate.of(2026, 11, 10), LocalDate.parse(DreamText.dayKey(millis(10, 8), zone)))
    }
}
