package com.qiqi.agent.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipPreviewTest {

    @Test
    fun `拒绝越界和绝对路径的压缩包条目`() {
        assertNull(ZipPreview.safeEntryName("../secret.txt"))
        assertNull(ZipPreview.safeEntryName("dir/../../secret.txt"))
        assertNull(ZipPreview.safeEntryName("/etc/passwd"))
        assertNull(ZipPreview.safeEntryName("..\\secret.txt"))
        assertEquals("docs/readme.md", ZipPreview.safeEntryName("./docs/readme.md"))
    }

    @Test
    fun `列出并解出安全条目`() {
        val dir = Files.createTempDirectory("qiqi-zip-test").toFile()
        try {
            val zip = File(dir, "sample.zip")
            ZipOutputStream(zip.outputStream()).use { out ->
                out.putNextEntry(ZipEntry("docs/hello.html"))
                out.write("<h1>hello</h1>".toByteArray())
                out.closeEntry()
                out.putNextEntry(ZipEntry("../evil.txt"))
                out.write("bad".toByteArray())
                out.closeEntry()
                out.putNextEntry(ZipEntry("empty/"))
                out.closeEntry()
            }
            val entries = ZipPreview.list(zip).getOrThrow()
            assertEquals(listOf("docs/hello.html"), entries.map { it.name })
            assertEquals(14L, entries.single().size)

            val outDir = File(dir, "out")
            val extracted = ZipPreview.extractPreview(zip, "docs/hello.html", outDir).getOrThrow()
            assertEquals("<h1>hello</h1>", extracted.readText())
            assertTrue(extracted.canonicalPath.startsWith(outDir.canonicalPath))

            val bad = ZipPreview.extractPreview(zip, "../evil.txt", outDir)
            assertTrue(bad.isFailure)
            assertFalse(File(dir, "evil.txt").exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
