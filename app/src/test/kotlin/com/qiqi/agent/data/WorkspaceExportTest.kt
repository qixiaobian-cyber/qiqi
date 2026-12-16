package com.qiqi.agent.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipInputStream

class WorkspaceExportTest {

    @get:Rule
    val temp = TemporaryFolder()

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
    fun `目录按前缀展开`() {
        val root = File(temp.root, "workspace")
        File(root, "notes").mkdirs()
        File(root, "notes/todo.md").writeText("todo")
        File(root, "readme.md").writeText("hi")

        val zip = File(temp.root, "out.zip")
        val count = WorkspaceExport.zip(
            listOf(WorkspaceExport.Source("workspace", root)),
            zip,
        )

        assertEquals(2, count)
        val names = entries(zip)
        assertTrue(names.contains("workspace/readme.md"))
        assertTrue(names.contains("workspace/notes/todo.md"))
    }

    @Test
    fun `单个文件用自身路径作为条目名`() {
        val memory = File(temp.root, "MEMORY.md")
        memory.writeText("记忆")

        val zip = File(temp.root, "out.zip")
        WorkspaceExport.zip(listOf(WorkspaceExport.Source("MEMORY.md", memory)), zip)

        assertEquals(listOf("MEMORY.md"), entries(zip))
    }

    @Test
    fun `不存在的来源被跳过`() {
        val zip = File(temp.root, "out.zip")
        val count = WorkspaceExport.zip(
            listOf(WorkspaceExport.Source("gone", File(temp.root, "nope"))),
            zip,
        )
        assertEquals(0, count)
        assertTrue(entries(zip).isEmpty())
    }

    @Test
    fun `多个来源合并到一个包`() {
        val workspace = File(temp.root, "workspace")
        workspace.mkdirs()
        File(workspace, "a.txt").writeText("a")
        val skills = File(temp.root, "skills/writer")
        skills.mkdirs()
        File(skills, "SKILL.md").writeText("---\nname: 写手\ndescription: x\n---\n正文")

        val zip = File(temp.root, "out.zip")
        WorkspaceExport.zip(
            listOf(
                WorkspaceExport.Source("workspace", workspace),
                WorkspaceExport.Source("skills", File(temp.root, "skills")),
            ),
            zip,
        )

        val names = entries(zip)
        assertTrue(names.contains("workspace/a.txt"))
        assertTrue(names.contains("skills/writer/SKILL.md"))
    }

    @Test
    fun `输出文件在多层目录里会自动建目录`() {
        val workspace = File(temp.root, "workspace")
        workspace.mkdirs()
        File(workspace, "a.txt").writeText("a")

        val zip = File(temp.root, "exports/deep/out.zip")
        WorkspaceExport.zip(listOf(WorkspaceExport.Source("workspace", workspace)), zip)
        assertTrue(zip.isFile)
    }
}
