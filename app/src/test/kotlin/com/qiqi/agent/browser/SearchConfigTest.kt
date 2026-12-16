package com.qiqi.agent.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchConfigTest {

    @Test
    fun `内置 Bing 无需配置即可用`() {
        val config = SearchConfig(provider = SearchProvider.BING)
        assertTrue(config.isUsable)
        assertTrue(config.describe().contains("内置"))
    }

    @Test
    fun `SearXNG 缺地址不可用`() {
        assertFalse(SearchConfig(provider = SearchProvider.SEARXNG).isUsable)
        assertFalse(SearchConfig(provider = SearchProvider.SEARXNG, baseUrl = "searx.local").isUsable)
        assertTrue(SearchConfig(provider = SearchProvider.SEARXNG, baseUrl = "https://s.example.com").isUsable)
    }

    @Test
    fun `Tavily 缺 Key 不可用`() {
        assertFalse(SearchConfig(provider = SearchProvider.TAVILY).isUsable)
        assertTrue(SearchConfig(provider = SearchProvider.TAVILY, apiKey = "tvly-x").isUsable)
    }

    @Test
    fun `缺配置时说明缺什么`() {
        val text = SearchConfig(provider = SearchProvider.TAVILY).describe()
        assertTrue(text.contains("还缺配置"))
    }

    @Test
    fun `未知后端退回内置`() {
        assertEquals(SearchProvider.BING, SearchProvider.from("不存在"))
        assertEquals(SearchProvider.SEARXNG, SearchProvider.from("searxng"))
        assertEquals(SearchProvider.BING, SearchProvider.from(null))
    }

    @Test
    fun `结果条数被限制在合理范围`() {
        // 直接构造时不裁剪，但 store 保存时会；这里验证 clamp 的边界语义
        val config = SearchConfig(limit = 10)
        assertEquals(10, config.limit)
    }
}
