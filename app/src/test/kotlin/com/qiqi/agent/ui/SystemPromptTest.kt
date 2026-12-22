package com.qiqi.agent.ui

import com.qiqi.agent.device.DeviceCapabilities
import com.qiqi.agent.memory.MemoryStore
import com.qiqi.agent.skill.SkillStore
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SystemPromptTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun build(
        planMode: Boolean = false,
        goal: String? = null,
        bubbleReplies: Boolean = false,
    ): String {
        val root: File = tmp.newFolder()
        return SystemPrompt.build(
            memory = MemoryStore(File(root, "MEMORY.md")),
            skills = SkillStore(File(root, "skills")),
            capabilities = DeviceCapabilities(),
            deviceControlEnabled = false,
            planMode = planMode,
            goal = goal,
            bubbleReplies = bubbleReplies,
        )
    }

    @Test
    fun `气泡回复提示仅在聊天页请求时注入`() {
        assertFalse(build().contains("气泡聊天回复"))
        val prompt = build(bubbleReplies = true)
        assertTrue(prompt.contains("每个独立的发言、动作或旁白单独写在一行"))
        assertTrue(prompt.contains("代码块必须保持内部结构与换行"))
    }

    @Test
    fun `plan mode adds read only instruction`() {
        assertFalse(build(planMode = false).contains("当前是计划模式"))
        assertTrue(build(planMode = true).contains("当前是计划模式"))
        assertTrue(build(planMode = true).contains("只做只读调研"))
    }

    @Test
    fun `plan mode explains missing write tools are not a permission problem`() {
        val prompt = build(planMode = true)
        // 写工具被裁掉时，模型得能说清是计划模式，而不是声称缺权限
        assertTrue(prompt.contains("不是权限没开"))
        assertTrue(prompt.contains("计划模式挡住了"))
    }

    @Test
    fun `goal is written into prompt`() {
        assertFalse(build().contains("本会话目标"))
        val prompt = build(goal = "把 v1.9.36 发出去")
        assertTrue(prompt.contains("本会话目标：把 v1.9.36 发出去"))
        assertTrue(prompt.contains("围绕这个目标推进"))
    }

    @Test
    fun `blank goal is ignored`() {
        assertFalse(build(goal = "   ").contains("本会话目标"))
    }

    @Test
    fun `goal and plan mode can coexist`() {
        val prompt = build(planMode = true, goal = "整理输入栏")
        val goalAt = prompt.indexOf("本会话目标")
        val planAt = prompt.indexOf("当前是计划模式")
        assertTrue(goalAt > 0)
        assertTrue(planAt > goalAt)
    }
}
