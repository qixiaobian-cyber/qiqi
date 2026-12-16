package com.qiqi.agent.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PendingAttachmentTest {

    private fun attachment(name: String, size: Long) =
        PendingAttachment(id = "1", name = name, path = "/tmp/$name", isImage = false, size = size)

    @Test
    fun `sizeLabel switches unit at kilobyte and megabyte`() {
        assertEquals("512 B", attachment("a.txt", 512).sizeLabel)
        assertEquals("1 KB", attachment("a.txt", 1024).sizeLabel)
        assertEquals("1023 KB", attachment("a.txt", 1024 * 1024 - 1024).sizeLabel)
        assertEquals("1.0 MB", attachment("a.txt", 1024L * 1024).sizeLabel)
        assertEquals("2.5 MB", attachment("a.txt", (2.5 * 1024 * 1024).toLong()).sizeLabel)
    }

    @Test
    fun `extensionLabel uppercases suffix and falls back to FILE`() {
        assertEquals("PNG", attachment("shot.png", 1).extensionLabel)
        assertEquals("PDF", attachment("报告.pdf", 1).extensionLabel)
        assertEquals("JPEG", attachment("a.b.jpeg", 1).extensionLabel)
        assertEquals("FILE", attachment("README", 1).extensionLabel)
    }

    @Test
    fun `extensionLabel caps at four characters`() {
        assertEquals("HTML", attachment("index.html", 1).extensionLabel)
        assertEquals("XLSX", attachment("a.xlsx", 1).extensionLabel)
    }
}
