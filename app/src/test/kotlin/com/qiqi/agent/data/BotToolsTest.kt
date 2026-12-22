package com.qiqi.agent.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 内置工具拆成逐项开关后的默认值与旧配置兼容。 */
class BotToolsTest {

    private fun bot(tools: Map<String, Boolean>) = Bot("a", tools = tools)

    @Test
    fun `文件与终端拆成逐项开关，默认都开`() {
        val fresh = Bot("a")
        listOf(
            BotTools.READ_FILE,
            BotTools.WRITE_FILE,
            BotTools.EDIT_FILE,
            BotTools.LIST_DIR,
            BotTools.SHELL,
            BotTools.GREP,
            BotTools.WEB_FETCH,
        ).forEach { assertTrue(it, fresh.toolEnabled(it)) }
    }

    @Test
    fun `关掉旧的工作区开关仍然关掉全部文件与终端工具`() {
        val legacy = bot(mapOf(BotTools.LEGACY_WORKSPACE to false))
        assertFalse(legacy.toolEnabled(BotTools.READ_FILE))
        assertFalse(legacy.toolEnabled(BotTools.WRITE_FILE))
        assertFalse(legacy.toolEnabled(BotTools.EDIT_FILE))
        assertFalse(legacy.toolEnabled(BotTools.LIST_DIR))
        assertFalse(legacy.toolEnabled(BotTools.SHELL))
        // 新开关自己开了也不越过旧开关
        val both = bot(
            mapOf(
                BotTools.LEGACY_WORKSPACE to false,
                BotTools.READ_FILE to true,
            ),
        )
        assertTrue(both.toolEnabled(BotTools.READ_FILE))
    }

    @Test
    fun `旧的搜索工作区开关对应到 grep`() {
        val legacy = bot(mapOf(BotTools.LEGACY_WORKSPACE_SEARCH to false))
        assertFalse(legacy.toolEnabled(BotTools.GREP))
        // 旧开关不影响其他文件工具
        assertTrue(legacy.toolEnabled(BotTools.READ_FILE))
    }

    @Test
    fun `历史对话仍可单独关闭`() {
        val legacy = bot(mapOf(BotTools.HISTORY to false))
        assertFalse(legacy.toolEnabled(BotTools.HISTORY))
        assertEquals(BotTools.LEGACY_WORKSPACE, BotTools.legacyParent(BotTools.SHELL))
        assertEquals(null, BotTools.legacyParent(BotTools.WEB_SEARCH))
    }
}
