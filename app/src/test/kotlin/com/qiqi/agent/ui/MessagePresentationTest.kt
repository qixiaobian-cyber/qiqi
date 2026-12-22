package com.qiqi.agent.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class MessagePresentationTest {

    @Test
    fun `助手段落气泡按空行拆分并合并普通换行`() {
        assertEquals(
            listOf("第一段 第一段续句", "第二段"),
            assistantParagraphs("第一段\n第一段续句\n\n第二段"),
        )
    }

    @Test
    fun `列表段落保留项目符号换行`() {
        assertEquals(
            listOf("说明", "- 选项一\n- 选项二"),
            assistantParagraphs("说明\n\n- 选项一\n- 选项二"),
        )
    }

    @Test
    fun `空白段落会被丢弃`() {
        assertEquals(listOf("内容"), assistantParagraphs("\n内容\n\n  \n"))
    }

    private fun at(hour: Int, minute: Int): Long =
        LocalDateTime.of(2026, 10, 30, hour, minute)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

    @Test
    fun `时间分隔按时段显示中文前缀`() {
        assertEquals("凌晨 3:05", formatClock(at(3, 5)))
        assertEquals("上午 9:00", formatClock(at(9, 0)))
        assertEquals("中午 12:30", formatClock(at(12, 30)))
        assertEquals("下午 2:10", formatClock(at(14, 10)))
        assertEquals("晚上 8:24", formatClock(at(20, 24)))
    }

    @Test
    fun `零点显示为十二点而不是零点`() {
        assertEquals("凌晨 12:00", formatClock(at(0, 0)))
    }

    @Test
    fun `分钟补零`() {
        assertEquals("上午 8:05", formatClock(at(8, 5)))
    }

    @Test
    fun `工具参数摘要优先取命令`() {
        val message = UiMessage(
            role = UiMessage.Role.TOOL,
            toolName = "sandbox_run",
            toolArguments = """{"command":"ls -la /root","timeout":30}""",
        )
        assertEquals("ls -la /root", message.argumentSummary)
    }

    @Test
    fun `没有命令时取路径`() {
        val message = UiMessage(
            role = UiMessage.Role.TOOL,
            toolArguments = """{"path":"/sdcard/a.txt"}""",
        )
        assertEquals("/sdcard/a.txt", message.argumentSummary)
    }

    @Test
    fun `参数不是 JSON 时退回原文`() {
        val message = UiMessage(
            role = UiMessage.Role.TOOL,
            toolArguments = "not json at all",
        )
        assertEquals("not json at all", message.argumentSummary)
    }

    @Test
    fun `参数为空时摘要为空`() {
        val message = UiMessage(role = UiMessage.Role.TOOL, toolArguments = "")
        assertEquals("", message.argumentSummary)
    }

    @Test
    fun `多行命令压成一行`() {
        val message = UiMessage(
            role = UiMessage.Role.TOOL,
            toolArguments = """{"command":"echo a\necho b"}""",
        )
        assertEquals("echo a echo b", message.argumentSummary)
    }

    @Test
    fun `摘要过长被截断`() {
        val message = UiMessage(
            role = UiMessage.Role.TOOL,
            toolArguments = """{"command":"${"x".repeat(200)}"}""",
        )
        assertEquals(60, message.argumentSummary.length)
    }

    @Test
    fun `token 数按千缩写`() {
        // 千位以下显示原数，到一千才开始缩写
        assertEquals("1.0K tokens", formatTokens(1_000))
        assertEquals("11.9K tokens", formatTokens(11_900))
        assertEquals("100.0K tokens", formatTokens(100_000))
    }

    @Test
    fun `不足一千显示原数`() {
        assertEquals("512 tokens", formatTokens(512))
        assertEquals("900 tokens", formatTokens(900))
        assertEquals("0 tokens", formatTokens(0))
    }
}
