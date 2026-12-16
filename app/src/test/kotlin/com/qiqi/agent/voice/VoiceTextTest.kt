package com.qiqi.agent.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceTextTest {

    @Test
    fun `去掉加粗与斜体标记`() {
        assertEquals("重要提醒", VoiceText.prepare("**重要**提醒"))
        assertEquals("强调一下", VoiceText.prepare("*强调*一下"))
        assertEquals("下划线", VoiceText.prepare("__下划线__"))
    }

    @Test
    fun `去掉标题与列表前缀`() {
        val text = """
            # 今日安排
            - 上午写代码
            - 下午开会
            1. 先吃饭
        """.trimIndent()
        assertEquals(
            "今日安排\n上午写代码\n下午开会\n先吃饭",
            VoiceText.prepare(text),
        )
    }

    @Test
    fun `链接只留文字不留地址`() {
        assertEquals(
            "打开官网看看",
            VoiceText.prepare("打开[官网](https://example.com/a/b)看看"),
        )
    }

    @Test
    fun `图片整体去掉`() {
        assertEquals("看这张", VoiceText.prepare("看这张![](https://example.com/x.png)"))
    }

    @Test
    fun `代码块换成一句提示而不是删掉`() {
        val result = VoiceText.prepare("先运行\n```kotlin\nfun main() {}\n```\n再告诉我")
        assertTrue(result.contains("（这里有一段代码，略过）"))
        assertFalse(result.contains("fun main"))
    }

    @Test
    fun `行内代码只留内容`() {
        assertEquals("执行 gradlew 就行", VoiceText.prepare("执行 `gradlew` 就行"))
    }

    @Test
    fun `引用块与分隔线不念`() {
        val text = "> 引用一句\n---\n正文"
        assertEquals("引用一句\n正文", VoiceText.prepare(text))
    }

    @Test
    fun `表格竖线变成停顿`() {
        assertEquals("名称，值", VoiceText.prepare("| 名称 | 值 |").replace(Regex("\\s+"), " "))
    }

    @Test
    fun `短文本不切块`() {
        assertEquals(listOf("你好。"), VoiceText.chunk("你好。"))
    }

    @Test
    fun `长文本按句子切块且不超上限`() {
        val sentence = "这是一句用来测试切块的句子。"
        val text = sentence.repeat(60)
        val chunks = VoiceText.chunk(text, max = 100)
        assertTrue(chunks.size > 1)
        chunks.forEach { assertTrue("块过长: ${it.length}", it.length <= 100) }
        assertEquals(text.replace("。", "。").trim(), chunks.joinToString(""))
    }

    @Test
    fun `单句超长时硬切`() {
        val text = "字".repeat(500)
        val chunks = VoiceText.chunk(text, max = 100)
        assertTrue(chunks.all { it.length <= 100 })
        assertEquals(500, chunks.joinToString("").length)
    }

    @Test
    fun `纯代码回复念出来是一句提示而不是空白`() {
        val result = VoiceText.prepare("```\nval a = 1\n```")
        assertEquals("（这里有一段代码，略过）", result)
    }
}
