package com.qiqi.agent.tools

import com.qiqi.agent.core.tool.ToolRegistry
import com.qiqi.agent.tools.fs.EditFileTool
import com.qiqi.agent.tools.fs.GrepTool
import com.qiqi.agent.tools.fs.ListDirTool
import com.qiqi.agent.tools.fs.ReadFileTool
import com.qiqi.agent.tools.fs.Sandbox
import com.qiqi.agent.tools.fs.WriteFileTool
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileToolsTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun sandbox(): Sandbox = Sandbox(temp.root)

    @Test
    fun `拒绝路径穿越`() {
        val sandbox = sandbox()
        val outside = File(temp.root.parentFile, "secret.txt")
        val error = runCatching { sandbox.resolve("../${outside.name}") }.exceptionOrNull()
        assertTrue("应拒绝 .. 越界", error is SecurityException)
    }

    @Test
    fun `拒绝绝对路径越界`() {
        val sandbox = sandbox()
        val error = runCatching { sandbox.resolve("/data/data/com.qiqi.agent/files") }.exceptionOrNull()
        assertTrue(error is SecurityException)
    }

    @Test
    fun `拒绝软链越界`() {
        val sandbox = sandbox()
        // 必须建在工作区之外，否则测不到越界
        val outsideDir = createTempDir(prefix = "qiqi-outside")
        try {
            val secret = File(outsideDir, "secret.txt").apply { writeText("机密") }
            val link = File(temp.root, "link.txt")
            java.nio.file.Files.createSymbolicLink(link.toPath(), secret.toPath())

            val error = runCatching { sandbox.resolve("link.txt") }.exceptionOrNull()
            assertTrue("软链指向工作区外应被拒绝", error is SecurityException)
        } finally {
            outsideDir.deleteRecursively()
        }
    }

    @Test
    fun `允许工作区内相对路径`() {
        val sandbox = sandbox()
        File(temp.root, "a.txt").writeText("hi")
        val resolved = sandbox.resolve("a.txt")
        assertEquals("a.txt", sandbox.relative(resolved))
    }

    @Test
    fun `写入后可读回`() = runTest {
        val sandbox = sandbox()
        val write = WriteFileTool(sandbox)
        val read = ReadFileTool(sandbox)

        write.execute("""{"path":"notes/today.md","content":"你好"}""")
        val result = read.execute("""{"path":"notes/today.md"}""")

        assertFalse(result.isError)
        assertEquals("你好", result.content)
    }

    @Test
    fun `编辑要求唯一匹配`() = runTest {
        val sandbox = sandbox()
        File(temp.root, "dup.txt").writeText("a a a")
        val edit = EditFileTool(sandbox)

        val ambiguous = edit.execute("""{"path":"dup.txt","old_string":"a","new_string":"b"}""")
        assertTrue(ambiguous.isError)
        assertTrue(ambiguous.content.contains("3 次"))

        val missing = edit.execute("""{"path":"dup.txt","old_string":"zzz","new_string":"b"}""")
        assertTrue(missing.isError)
    }

    @Test
    fun `编辑成功替换唯一内容`() = runTest {
        val sandbox = sandbox()
        File(temp.root, "code.kt").writeText("val x = 1")
        val edit = EditFileTool(sandbox)

        val result = edit.execute("""{"path":"code.kt","old_string":"= 1","new_string":"= 2"}""")
        assertFalse(result.isError)
        assertEquals("val x = 2", File(temp.root, "code.kt").readText())
    }

    @Test
    fun `列目录区分文件与子目录`() = runTest {
        val sandbox = sandbox()
        temp.newFolder("sub")
        File(temp.root, "f.txt").writeText("x")
        val list = ListDirTool(sandbox)

        val result = list.execute("""{"path":"."}""")
        assertFalse(result.isError)
        assertTrue(result.content.contains("sub/"))
        assertTrue(result.content.contains("f.txt"))
    }

    @Test
    fun `搜索返回文件与行号`() = runTest {
        val sandbox = sandbox()
        File(temp.root, "a.txt").writeText("第一行\n关键字在这里\n第三行")
        val grep = GrepTool(sandbox)

        val result = grep.execute("""{"pattern":"关键字"}""")
        assertFalse(result.isError)
        assertTrue(result.content.contains("a.txt:2"))
    }

    @Test
    fun `非法正则返回错误而不是崩溃`() = runTest {
        val sandbox = sandbox()
        val grep = GrepTool(sandbox)
        val result = grep.execute("""{"pattern":"[unclosed"}""")
        assertTrue(result.isError)
    }

    @Test
    fun `注册表收窄只减不增`() {
        val registry = BuiltinTools.registry(temp.root)
        val narrowed = registry.narrowTo(setOf("read_file"))

        assertEquals(listOf("read_file"), narrowed.specs.map { it.name })
        assertTrue(registry.specs.size > narrowed.specs.size)
    }

    @Test
    fun `注册表声明与实现一致`() {
        val registry = BuiltinTools.registry(temp.root)
        registry.specs.forEach { spec ->
            assertTrue("缺少实现：${spec.name}", registry.find(spec.name) != null)
        }
    }
}
