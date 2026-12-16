package com.qiqi.agent.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionTitleTest {

    @Test
    fun `去掉引号和结尾句号`() {
        assertEquals("写一个排序算法", SessionTitle.clean("\"写一个排序算法。\""))
    }

    @Test
    fun `去掉标题前缀`() {
        assertEquals("旅行计划", SessionTitle.clean("标题：旅行计划"))
        assertEquals("旅行计划", SessionTitle.clean("标题:旅行计划"))
    }

    @Test
    fun `只取第一行`() {
        assertEquals(
            "调试崩溃",
            SessionTitle.clean("调试崩溃\n\n这个标题概括了用户的问题。"),
        )
    }

    @Test
    fun `去掉代码块与加粗`() {
        assertEquals("重构登录页", SessionTitle.clean("```\n**重构登录页**\n```"))
    }

    @Test
    fun `去掉中文书名号`() {
        assertEquals("读书笔记", SessionTitle.clean("《读书笔记》"))
    }

    @Test
    fun `超长标题按码点截断`() {
        val raw = "一".repeat(30)
        assertEquals(20, SessionTitle.clean(raw).length)
    }

    @Test
    fun `emoji 不会被切成半个`() {
        val raw = "😀".repeat(25)
        val cleaned = SessionTitle.clean(raw)
        assertEquals(20, cleaned.codePointCount(0, cleaned.length))
        assertEquals(40, cleaned.length)
    }

    @Test
    fun `空白输入返回空串`() {
        assertEquals("", SessionTitle.clean("   \n  "))
        assertEquals("", SessionTitle.clean("。"))
    }
}
