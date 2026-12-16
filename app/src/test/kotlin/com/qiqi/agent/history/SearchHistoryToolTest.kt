package com.qiqi.agent.history

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchHistoryToolTest {

    /** 内存版检索：模拟索引的过滤与排序，用来测工具的格式化与参数处理。 */
    private fun tool(hits: List<HistoryIndex.Hit>) = SearchHistoryTool { query, limit ->
        hits.filter { it.text.contains(query, ignoreCase = true) }.take(limit)
    }

    private fun hit(title: String, role: String, text: String, sessionId: String = "s1") =
        HistoryIndex.Hit(sessionId, title, role, text, 0L)

    @Test
    fun `找到匹配时带上会话标题和说话人`() = runBlocking {
        val result = tool(listOf(hit("周杰伦", "user", "帮我点一首周杰伦的歌")))
            .execute("""{"query":"周杰伦"}""")
        assertFalse(result.isError)
        assertTrue(result.content.contains("《周杰伦》"))
        assertTrue(result.content.contains("用户"))
    }

    @Test
    fun `搜不到时明确说没有`() = runBlocking {
        val result = tool(listOf(hit("闲聊", "user", "今天天气不错")))
            .execute("""{"query":"编译报错"}""")
        assertFalse(result.isError)
        assertTrue(result.content.contains("没有找到"))
    }

    @Test
    fun `limit 生效`() = runBlocking {
        val hits = (1..5).map { hit("会话$it", "user", "关键词 第${it}条", "s$it") }
        val result = tool(hits).execute("""{"query":"关键词","limit":2}""")
        assertEquals(2, result.content.lines().size)
    }

    @Test
    fun `limit 会被夹到 1 到 20`() = runBlocking {
        val hits = (1..30).map { hit("会话$it", "user", "关键词 第${it}条", "s$it") }
        val result = tool(hits).execute("""{"query":"关键词","limit":99}""")
        assertEquals(20, result.content.lines().size)
    }

    @Test
    fun `缺少 query 时报错`() = runBlocking {
        val result = tool(emptyList()).execute("{}")
        assertTrue(result.isError)
    }

    @Test
    fun `大小写不敏感`() = runBlocking {
        val result = tool(listOf(hit("代码", "assistant", "用了 Gradle 构建")))
            .execute("""{"query":"gradle"}""")
        assertTrue(result.content.contains("Gradle"))
    }

    @Test
    fun `工具类说话人归到工具`() = runBlocking {
        val result = tool(listOf(hit("跑测试", "tool", "BUILD SUCCESSFUL")))
            .execute("""{"query":"BUILD"}""")
        assertTrue(result.content.contains("工具"))
    }
}

class HistorySearchTest {

    @Test
    fun `LIKE 模式转义通配符`() {
        assertEquals("%a\\%b%", HistorySearch.likePattern("a%b"))
        assertEquals("%50\\%\\_off%", HistorySearch.likePattern("50%_off"))
        // 反斜杠本身要双写，否则 ESCAPE 会把后面的字符当成转义
        assertEquals("%c:\\\\dir%", HistorySearch.likePattern("c:\\dir"))
    }

    @Test
    fun `LIKE 模式统一转小写`() {
        assertEquals("%gradle%", HistorySearch.likePattern("Gradle"))
    }

    @Test
    fun `片段前后留出上下文并标出截断`() {
        val text = "前".repeat(100) + "关键词" + "后".repeat(200)
        val snippet = HistorySearch.snippet(text, "关键词")
        assertTrue(snippet.startsWith("…"))
        assertTrue(snippet.endsWith("…"))
        assertTrue(snippet.contains("关键词"))
        assertTrue("片段不应过长", snippet.length < 120)
    }

    @Test
    fun `短文本不做截断`() {
        assertEquals("今天天气不错", HistorySearch.snippet("今天天气不错\n", "天气"))
    }

    @Test
    fun `命中在开头时前面不加省略号`() {
        val snippet = HistorySearch.snippet("关键词在后" + "尾".repeat(200), "关键词")
        assertFalse(snippet.startsWith("…"))
        assertTrue(snippet.endsWith("…"))
    }

    @Test
    fun `换行被压成空格`() {
        assertEquals("第一行 第二行", HistorySearch.snippet("第一行\n第二行", "第二行"))
    }

    @Test
    fun `说话人映射`() {
        assertEquals("用户", HistorySearch.speaker("user"))
        assertEquals("Bot", HistorySearch.speaker("assistant"))
        assertEquals("工具", HistorySearch.speaker("tool"))
    }
}
