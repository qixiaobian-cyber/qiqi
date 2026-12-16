package com.qiqi.agent.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class BotPromptTest {

    private val zone: ZoneId = ZoneId.systemDefault()
    private val now = Instant.parse("2026-03-05T02:30:00Z").toEpochMilli()

    private fun stamp(): String =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm EEEE")
            .format(Instant.ofEpochMilli(now).atZone(zone))

    @Test
    fun `替换当前时间`() {
        val out = BotPrompt.render("现在是 ${BotPrompt.DATETIME}", now, "手机")
        assertEquals("现在是 ${stamp()}（${zone.id}）", out)
        assertFalse(out.contains(BotPrompt.DATETIME))
    }

    @Test
    fun `替换设备信息`() {
        val out = BotPrompt.render("设备：${BotPrompt.DEVICE}。", now, "Android 16，Pixel")
        assertEquals("设备：Android 16，Pixel。", out)
    }

    @Test
    fun `两个变量一起替换`() {
        val out = BotPrompt.render(
            "${BotPrompt.DATETIME} / ${BotPrompt.DEVICE}",
            now,
            "手机",
        )
        assertFalse(out.contains(BotPrompt.DATETIME))
        assertFalse(out.contains(BotPrompt.DEVICE))
        assertTrue(out.endsWith("/ 手机"))
    }

    @Test
    fun `不认识的变量原样保留`() {
        val text = "位置：{{location}}"
        assertEquals(text, BotPrompt.render(text, now, "手机"))
    }

    @Test
    fun `空文本返回空`() {
        assertEquals("", BotPrompt.render("", now, "手机"))
    }
}
