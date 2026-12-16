package com.qiqi.agent.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlViewportTest {

    @Test
    fun `没有 viewport 时插到 head 里`() {
        val html = "<html><head><title>t</title></head><body>x</body></html>"
        val out = HtmlViewport.ensureViewport(html)
        assertTrue(out.contains("""<meta name="viewport" content="width=device-width, initial-scale=1">"""))
        assertTrue(out.indexOf("viewport") < out.indexOf("<title>"))
        assertTrue(out.startsWith("<html><head>"))
    }

    @Test
    fun `已经有 viewport 就一个字符都不改`() {
        val html = """<html><head><meta name="viewport" content="width=device-width, initial-scale=0.5"></head></html>"""
        assertEquals(html, HtmlViewport.ensureViewport(html))
    }

    @Test
    fun `属性顺序与大小写不同的 viewport 也认`() {
        val html = """<HTML><HEAD><META CONTENT="width=device-width" NAME='viewport'></HEAD></HTML>"""
        assertEquals(html, HtmlViewport.ensureViewport(html))
    }

    @Test
    fun `没有 head 时把 viewport 放最前面`() {
        val out = HtmlViewport.ensureViewport("<div>片段</div>")
        assertTrue(out.startsWith("""<meta name="viewport""""))
        assertTrue(out.endsWith("<div>片段</div>"))
    }

    @Test
    fun `空字符串也只多一行 viewport`() {
        val out = HtmlViewport.ensureViewport("")
        assertFalse(out.isEmpty())
        assertTrue(out.contains("device-width"))
    }
}
