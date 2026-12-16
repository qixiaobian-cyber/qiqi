package com.qiqi.agent.skill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class SkillPackTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun store(): SkillStore = SkillStore(File(temp.root, "skills"))

    private fun writeSkill(root: File, id: String, name: String) {
        val dir = File(root, id)
        dir.mkdirs()
        File(dir, "SKILL.md").writeText("---\nname: $name\ndescription: 说明\n---\n正文")
    }

    private fun entries(zip: File): List<String> {
        val names = mutableListOf<String>()
        ZipInputStream(zip.inputStream()).use { input ->
            var entry = input.nextEntry
            while (entry != null) {
                names += entry.name
                input.closeEntry()
                entry = input.nextEntry
            }
        }
        return names
    }

    @Test
    fun `导出单个技能`() {
        val store = store()
        writeSkill(temp.root, "skills/writer", "写手")
        File(temp.root, "skills/writer/scripts").mkdirs()
        File(temp.root, "skills/writer/scripts/run.sh").writeText("echo hi")

        val zip = File(temp.root, "out.zip")
        val exported = store.exportZip(zip, listOf("writer")).getOrThrow()

        assertEquals(listOf("writer"), exported)
        val names = entries(zip)
        assertTrue("应含 SKILL.md", names.contains("writer/SKILL.md"))
        assertTrue("应含脚本", names.contains("writer/scripts/run.sh"))
    }

    @Test
    fun `导出全部技能`() {
        val store = store()
        writeSkill(temp.root, "skills/a", "A")
        writeSkill(temp.root, "skills/b", "B")

        val zip = File(temp.root, "all.zip")
        assertEquals(setOf("a", "b"), store.exportZip(zip).getOrThrow().toSet())
        assertTrue(entries(zip).contains("b/SKILL.md"))
    }

    @Test
    fun `没有技能时导出报错`() {
        val zip = File(temp.root, "empty.zip")
        assertTrue(store().exportZip(zip).isFailure)
    }

    @Test
    fun `导出的包可以再装回来`() {
        val store = store()
        writeSkill(temp.root, "skills/writer", "写手")
        val zip = File(temp.root, "out.zip")
        store.exportZip(zip, listOf("writer")).getOrThrow()
        assertTrue(store.uninstall("writer"))

        assertTrue(store.installZip(zip).isSuccess)
        assertEquals("写手", store.list().single().name)
    }

    @Test
    fun `导出时跳过来源记录文件`() {
        val store = store()
        writeSkill(temp.root, "skills/a", "A")
        store.setSource("a", "https://github.com/owner/repo")

        val zip = File(temp.root, "out.zip")
        store.exportZip(zip, listOf("a")).getOrThrow()
        assertTrue(entries(zip).none { it.endsWith(".source") })
    }

    @Test
    fun `读取 ZIP 内容但不安装`() {
        val store = store()
        val zip = File(temp.root, "pack.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("repo-main/skills/writer/SKILL.md"))
            out.write("---\nname: 写手\ndescription: x\n---\n正文".toByteArray())
            out.closeEntry()
        }

        val inspected = store.inspectZip(zip).getOrThrow()
        assertEquals(setOf("writer"), inspected.keys)
        assertEquals(0, store.list().size)
    }

    @Test
    fun `按路径前缀安装子目录`() {
        val store = store()
        val zip = File(temp.root, "repo.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            listOf("repo-main/skills/writer", "repo-main/skills/coder").forEach { dir ->
                out.putNextEntry(ZipEntry("$dir/SKILL.md"))
                out.write("---\nname: ${dir.substringAfterLast('/')}\ndescription: x\n---\n正文".toByteArray())
                out.closeEntry()
            }
        }

        val installed = store.installZip(zip, pathPrefix = "repo-main/skills/writer").getOrThrow()
        assertEquals(listOf("writer"), installed)
        assertEquals(1, store.list().size)
    }

    @Test
    fun `前缀不匹配时报错`() {
        val store = store()
        val zip = File(temp.root, "repo.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("repo-main/skills/writer/SKILL.md"))
            out.write("---\nname: 写手\ndescription: x\n---\n正文".toByteArray())
            out.closeEntry()
        }
        assertTrue(store.installZip(zip, pathPrefix = "repo-main/other").isFailure)
    }

    @Test
    fun `记录并读取来源地址`() {
        val store = store()
        writeSkill(temp.root, "skills/a", "A")
        store.setSource("a", "  https://github.com/owner/repo  ")
        assertEquals("https://github.com/owner/repo", store.sources()["a"])
    }

    @Test
    fun `没有来源的技能不出现在来源表`() {
        val store = store()
        writeSkill(temp.root, "skills/a", "A")
        assertTrue(store.sources().isEmpty())
    }
}

class GitHubRefTest {

    @Test
    fun `仓库根地址`() {
        val ref = GitHubRef.parse("https://github.com/owner/repo")!!
        assertEquals("owner", ref.owner)
        assertEquals("repo", ref.repo)
        assertNull(ref.branch)
        assertNull(ref.path)
    }

    @Test
    fun `末尾斜杠与 git 后缀`() {
        val ref = GitHubRef.parse("https://github.com/owner/repo.git/")!!
        assertEquals("repo", ref.repo)
    }

    @Test
    fun `省略协议`() {
        val ref = GitHubRef.parse("github.com/owner/repo")!!
        assertEquals("owner", ref.owner)
    }

    @Test
    fun `子目录地址`() {
        val ref = GitHubRef.parse("https://github.com/owner/repo/tree/main/skills/writer")!!
        assertEquals("main", ref.branch)
        assertEquals("skills/writer", ref.path)
    }

    @Test
    fun `子目录地址带尾部斜杠`() {
        val ref = GitHubRef.parse("https://github.com/owner/repo/tree/dev/skills/writer/")!!
        assertEquals("dev", ref.branch)
        assertEquals("skills/writer", ref.path)
    }

    @Test
    fun `分支但没有子目录`() {
        val ref = GitHubRef.parse("https://github.com/owner/repo/tree/main")!!
        assertEquals("main", ref.branch)
        assertNull(ref.path)
    }

    @Test
    fun `非 github 地址解析失败`() {
        assertNull(GitHubRef.parse("https://gitlab.com/owner/repo"))
        assertNull(GitHubRef.parse("随便一段话"))
        assertNull(GitHubRef.parse(""))
    }

    @Test
    fun `下载地址`() {
        val ref = GitHubRef.parse("https://github.com/owner/repo")!!
        assertEquals("https://codeload.github.com/owner/repo/zip/refs/heads/main", ref.zipUrl("main"))
    }
}
