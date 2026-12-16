package com.qiqi.agent.ui

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTextTest {

    @Test
    fun `粗体标记被吃掉并加上粗体样式`() {
        val out = MarkdownText.render("要是你想让我写的是**正文**——那种")
        assertEquals("要是你想让我写的是正文——那种", out.text)
        val bold = out.spanStyles.filter { it.item.fontWeight == FontWeight.Bold }
        assertEquals(1, bold.size)
        assertEquals("正文", out.text.substring(bold.single().start, bold.single().end))
    }

    @Test
    fun `行内代码换等宽字体`() {
        val out = MarkdownText.render("跑 `sandbox_run` 看看")
        assertEquals("跑 sandbox_run 看看", out.text)
        val mono = out.spanStyles.filter { it.item.fontFamily == FontFamily.Monospace }
        assertEquals(1, mono.size)
        assertEquals("sandbox_run", out.text.substring(mono.single().start, mono.single().end))
    }

    @Test
    fun `落单的星号与反引号原样保留`() {
        assertEquals("2 * 3 * 4", MarkdownText.render("2 * 3 * 4").text)
        assertEquals("单个 ` 反引号", MarkdownText.render("单个 ` 反引号").text)
        // 只有开头没有结尾的粗体标记也不吞字
        assertEquals("**没闭合", MarkdownText.render("**没闭合").text)
    }

    @Test
    fun `普通文本完全不变`() {
        val text = "第一段\n\n第二段，没有标记。"
        assertEquals(text, MarkdownText.render(text).text)
        assertTrue(MarkdownText.render(text).spanStyles.isEmpty())
    }
}
