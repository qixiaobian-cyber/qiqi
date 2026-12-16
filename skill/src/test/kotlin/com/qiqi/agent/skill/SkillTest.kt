package com.qiqi.agent.skill

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SkillParserTest {

    @Test
    fun `解析标准 frontmatter`() {
        val content = """
            ---
            name: 写周报
            description: 把一周的工作整理成周报
            ---
            # 步骤
            1. 收集信息
        """.trimIndent()

        val parsed = SkillParser.parse(content, "fallback")!!
        assertEquals("写周报", parsed.name)
        assertEquals("把一周的工作整理成周报", parsed.description)
        assertTrue(parsed.body.contains("收集信息"))
    }

    @Test
    fun `没有 frontmatter 时用目录名兜底`() {
        val content = "# 我的技能\n这是描述"
        val parsed = SkillParser.parse(content, "my-skill")!!
        assertEquals("my-skill", parsed.name)
        assertTrue(parsed.body.contains("我的技能"))
    }

    @Test
    fun `去除引号`() {
        val content = """
            ---
            name: "带引号的名字"
            description: '单引号'
            ---
            正文
        """.trimIndent()
        val parsed = SkillParser.parse(content, "x")!!
        assertEquals("带引号的名字", parsed.name)
        assertEquals("单引号", parsed.description)
    }

    @Test
    fun `缺少 description 不崩`() {
        val content = "---\nname: 只有名字\n---\n正文"
        val parsed = SkillParser.parse(content, "x")!!
        assertEquals("只有名字", parsed.name)
        assertEquals("", parsed.description)
    }
}

class SkillStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun store(): SkillStore = SkillStore(File(temp.root, "skills"))

    private fun writeSkill(root: File, id: String, name: String, description: String) {
        val dir = File(root, id)
        dir.mkdirs()
        File(dir, "SKILL.md").writeText(
            """
            ---
            name: $name
            description: $description
            ---
            # $name 的正文
            """.trimIndent()
        )
    }

    @Test
    fun `扫描技能目录`() {
        val store = store()
        writeSkill(temp.root, "skills/a", "技能A", "描述A")
        writeSkill(temp.root, "skills/b", "技能B", "描述B")

        val skills = store.list()
        assertEquals(2, skills.size)
    }

    @Test
    fun `没有 SKILL_md 的目录被跳过`() {
        val store = store()
        File(temp.root, "skills/empty").mkdirs()
        writeSkill(temp.root, "skills/ok", "OK", "ok")
        assertEquals(1, store.list().size)
    }

    @Test
    fun `按 id 查找`() {
        val store = store()
        writeSkill(temp.root, "skills/writer", "写手", "写东西")
        assertNotNull(store.find("writer"))
        assertNull(store.find("nope"))
    }

    @Test
    fun `索引只含名称与描述不含正文`() {
        val store = store()
        writeSkill(temp.root, "skills/a", "技能A", "描述A")
        val index = store.promptIndex()
        assertTrue(index.contains("技能A"))
        assertTrue(index.contains("描述A"))
        assertTrue("正文不应进索引", !index.contains("的正文"))
    }

    @Test
    fun `空仓库索引为空字符串`() {
        assertEquals("", store().promptIndex())
    }

    @Test
    fun `卸载技能`() {
        val store = store()
        writeSkill(temp.root, "skills/a", "A", "a")
        assertTrue(store.uninstall("a"))
        assertEquals(0, store.list().size)
    }

    @Test
    fun `从 ZIP 安装技能`() {
        val store = store()
        val zip = File(temp.root, "skill.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("myskill/SKILL.md"))
            out.write("---\nname: 压缩包技能\ndescription: 来自 zip\n---\n正文".toByteArray())
            out.closeEntry()
        }

        val result = store.installZip(zip)
        assertTrue(result.isSuccess)
        val skills = store.list()
        assertEquals(1, skills.size)
        assertEquals("压缩包技能", skills.single().name)
    }

    @Test
    fun `ZIP 没有 SKILL_md 时报错`() {
        val store = store()
        val zip = File(temp.root, "bad.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("readme.txt"))
            out.write("no skill".toByteArray())
            out.closeEntry()
        }
        assertTrue(store.installZip(zip).isFailure)
    }

    @Test
    fun `拒绝 zip slip 越界路径`() {
        val store = store()
        val zip = File(temp.root, "evil.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("../../escape.txt"))
            out.write("x".toByteArray())
            out.closeEntry()
        }
        val result = store.installZip(zip)
        assertTrue("越界路径必须被拒绝", result.isFailure)
    }
}

class ReadSkillToolTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun store(): SkillStore = SkillStore(File(temp.root, "skills"))

    @Test
    fun `读取技能正文`() = runTest {
        val store = store()
        val dir = File(temp.root, "skills/writer")
        dir.mkdirs()
        File(dir, "SKILL.md").writeText("---\nname: 写手\ndescription: 写东西\n---\n具体步骤在这里")

        val result = ReadSkillTool(store).execute("""{"name":"写手"}""")
        assertTrue(!result.isError)
        assertTrue(result.content.contains("具体步骤在这里"))
    }

    @Test
    fun `找不到时列出可用技能`() = runTest {
        val store = store()
        val dir = File(temp.root, "skills/a")
        dir.mkdirs()
        File(dir, "SKILL.md").writeText("---\nname: 技能A\ndescription: x\n---\n正文")

        val result = ReadSkillTool(store).execute("""{"name":"不存在"}""")
        assertTrue(result.isError)
        assertTrue(result.content.contains("技能A"))
    }
}

class SkillManageTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun store(): SkillStore = SkillStore(File(temp.root, "skills"))

    private val sample = """
        ---
        name: 写周报
        description: 把一周的工作整理成周报
        ---
        # 步骤
        1. 收集信息
    """.trimIndent()

    @Test
    fun `从文本安装后能扫到`() {
        val store = store()
        val id = store.installText(sample).getOrThrow()
        assertEquals("写周报", store.find(id)?.name)
        assertEquals(1, store.list().size)
    }

    @Test
    fun `安装时目录名被规范化`() {
        val store = store()
        val content = """
            ---
            name: My Skill / 带斜杠
            description: d
            ---
            body
        """.trimIndent()
        val id = store.installText(content).getOrThrow()
        // 不能带路径分隔符，否则会写到技能根目录外面
        assertTrue(!id.contains("/"))
        assertTrue(!id.contains("\\"))
        assertEquals(id, store.list().single().id)
    }

    @Test
    fun `重复安装同名技能是覆盖不是新增`() {
        val store = store()
        val first = store.installText(sample).getOrThrow()
        val second = store.installText(sample.replace("收集信息", "整理要点")).getOrThrow()
        assertEquals(first, second)
        assertEquals(1, store.list().size)
        assertTrue(store.find(second)!!.body.contains("整理要点"))
    }

    @Test
    fun `停用的技能不出现在系统提示索引里`() {
        val store = store()
        val id = store.installText(sample).getOrThrow()
        assertTrue(store.promptIndex().contains("写周报"))

        store.setEnabled(id, false)
        assertEquals(false, store.list().single().enabled)
        assertTrue(!store.promptIndex().contains("写周报"))
    }

    @Test
    fun `重新启用后回到索引`() {
        val store = store()
        val id = store.installText(sample).getOrThrow()
        store.setEnabled(id, false)
        store.setEnabled(id, true)
        assertTrue(store.list().single().enabled)
        assertTrue(store.promptIndex().contains("写周报"))
    }

    @Test
    fun `停用记录只写一次且可跨实例读取`() {
        val store = store()
        val id = store.installText(sample).getOrThrow()
        store.setEnabled(id, false)
        // 新建实例模拟应用重启
        val reopened = SkillStore(File(temp.root, "skills"))
        assertEquals(false, reopened.find(id)!!.enabled)
    }

    @Test
    fun `卸载后从列表消失且清掉停用记录`() {
        val store = store()
        val id = store.installText(sample).getOrThrow()
        store.setEnabled(id, false)
        assertTrue(store.uninstall(id))
        assertTrue(store.list().isEmpty())
        assertTrue(store.disabledIds().isEmpty())

        // 同名再装一次应当是启用状态
        val again = store.installText(sample).getOrThrow()
        assertEquals(true, store.find(again)!!.enabled)
    }

    @Test
    fun `卸载不存在的技能返回 false`() {
        assertEquals(false, store().uninstall("nope"))
    }

    @Test
    fun `文本里没有 name 时用目录名兜底也能装`() {
        val store = store()
        val id = store.installText("# 没有 frontmatter\n正文", fallbackName = "fallback").getOrThrow()
        assertEquals("fallback", id)
        assertEquals(1, store.list().size)
    }
}
