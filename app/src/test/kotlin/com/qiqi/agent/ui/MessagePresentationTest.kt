package com.qiqi.agent.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class MessagePresentationTest {

    @Test
    fun `普通聊天每次换行都拆成独立气泡`() {
        assertEquals(
            listOf("第一句", "第二句", "第三句"),
            assistantParagraphs("第一句\n第二句\n\n第三句"),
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

    @Test
    fun `截图中的两句回复各自成泡`() {
        assertEquals(
            listOf("（抬头看你 眼睛弯起来）嗯 怎么了宝宝", "过来一点 别站那么远"),
            assistantParagraphs("（抬头看你 眼睛弯起来）嗯 怎么了宝宝\n过来一点 别站那么远"),
        )
    }

    @Test
    fun `代码块的空行缩进和换行保持原样`() {
        val code = "```kotlin\nval first = 1\n\n    println(first)\n```"
        assertEquals(
            listOf("运行这段", code, "再告诉我结果"),
            assistantParagraphs("运行这段\n$code\n再告诉我结果"),
        )
    }

    @Test
    fun `流式中尚未闭合的代码块仍是一条`() {
        val code = "```kotlin\nval first = 1\n\n    println(first)"
        assertEquals(listOf("示例", code), assistantParagraphs("示例\n$code"))
    }

    @Test
    fun `波浪线代码围栏内的反引号不会提前结束代码块`() {
        val code = "~~~markdown\n```text\n示例\n```\n~~~"
        assertEquals(listOf(code, "好了"), assistantParagraphs("$code\n好了"))
    }

    @Test
    fun `较短围栏不会结束较长围栏`() {
        val code = "````markdown\n```\n示例\n```\n````"
        assertEquals(listOf(code, "好了"), assistantParagraphs("$code\n好了"))
    }

    @Test
    fun `列表前后的聊天独立而列表和续行保持完整`() {
        val list = "1. 第一项\n   第一项说明\n2. 第二项"
        assertEquals(listOf("选一个", list, "你喜欢哪个"), assistantParagraphs("选一个\n$list\n你喜欢哪个"))
    }

    @Test
    fun `缩进代码块保持整块`() {
        val code = "    val answer = 42\n    println(answer)"
        assertEquals(listOf("说明", code, "结束"), assistantParagraphs("说明\n$code\n结束"))
    }

    @Test
    fun `缩进代码块里的空行也保持整块`() {
        val code = "    val answer = 42\n\n        println(answer)"
        assertEquals(listOf("说明", code, "结束"), assistantParagraphs("说明\n$code\n结束"))
    }

    @Test
    fun `表格和引用各自保持完整`() {
        val table = "| 名称 | 数量 |\n| --- | --- |\n| 苹果 | 2 |"
        val quote = "> 第一行\n> 第二行"
        assertEquals(listOf("清单", table, quote, "完毕"), assistantParagraphs("清单\n$table\n$quote\n完毕"))
    }

    @Test
    fun `兼容不同换行符且忽略空白消息`() {
        assertEquals(
            listOf("第一句", "第二句", "第三句", "第四句", "第五句"),
            assistantParagraphs(" 第一句 \r\n第二句\r第三句\u2028第四句\u2029第五句\n  \n"),
        )
        assertEquals(emptyList<String>(), assistantParagraphs(" \r\n\t\n"))
    }

    @Test
    fun `单行内容不按视觉宽度或空格硬拆`() {
        val text = "hello world （笑着看你）要早点休息"
        assertEquals(listOf(text), assistantParagraphs(text))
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
