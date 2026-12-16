package com.qiqi.agent.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentDetectorTest {

    private val existing = mapOf(
        "minis://attachments/report.pdf" to "/data/files/attachments/report.pdf",
        "minis://attachments/pic.png" to "/data/files/attachments/pic.png",
        "minis://attachments/a.txt" to "/data/files/attachments/a.txt",
    )

    private fun resolve(source: String): String? = existing[source]

    @Test
    fun `markdown link with label becomes attachment`() {
        val scan = AttachmentDetector.scan("给你：[季度报告](minis://attachments/report.pdf)", ::resolve)
        assertEquals(1, scan.items.size)
        assertEquals("季度报告", scan.items[0].name)
        assertEquals("/data/files/attachments/report.pdf", scan.items[0].path)
        assertEquals("给你：", scan.text)
    }

    @Test
    fun `image markup is recognized as image and stripped`() {
        val scan = AttachmentDetector.scan("图在这 ![截图](minis://attachments/pic.png)", ::resolve)
        assertEquals(1, scan.items.size)
        assertTrue(scan.items[0].isImage)
        assertFalse(scan.text.contains("minis://"))
    }

    @Test
    fun `bare and backticked links are recognized`() {
        val raw = "路径 minis://attachments/a.txt 和 `minis://attachments/a.txt`"
        val scan = AttachmentDetector.scan(raw, ::resolve)
        assertEquals(1, scan.items.size)
        assertEquals("路径  和", scan.text.trim())
    }

    @Test
    fun `missing file keeps original text`() {
        val raw = "[没了](minis://attachments/gone.zip)"
        val scan = AttachmentDetector.scan(raw, ::resolve)
        assertTrue(scan.items.isEmpty())
        assertEquals(raw, scan.text)
    }

    @Test
    fun `plain text is untouched`() {
        val scan = AttachmentDetector.scan("就一句话", ::resolve)
        assertTrue(scan.items.isEmpty())
        assertEquals("就一句话", scan.text)
    }

    @Test
    fun `label falls back to file name`() {
        val scan = AttachmentDetector.scan("[ ](minis://attachments/a.txt)", ::resolve)
        assertEquals("a.txt", scan.items[0].name)
    }

    @Test
    fun `extension label is uppercase and capped`() {
        assertEquals("PDF", extensionLabel("季度报告.pdf"))
        assertEquals("FILE", extensionLabel("noext"))
        assertEquals("FILE", extensionLabel("a.longext"))
    }
}
