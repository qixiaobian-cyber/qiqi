package com.qiqi.agent.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchConfigTest {

    @Test
    fun `内置 Bing 无需配置即可用`() {
        val config = SearchConfig()
        assertTrue(config.isUsable)
        assertTrue(config.describe().contains("内置"))
    }

    @Test
    fun `SearXNG 缺地址不可用`() {
        assertFalse(SearchProviderProfile.searxng().isUsable)
        assertFalse(SearchProviderProfile.searxng().copy(baseUrl = "searx.local").isUsable)
        assertTrue(SearchProviderProfile.searxng().copy(baseUrl = "https://s.example.com").isUsable)
    }

    @Test
    fun `Keenable 填了地址就可用，Key 可留空`() {
        val profile = SearchProviderProfile.keenable()
        assertTrue(profile.isUsable)
        assertFalse(profile.copy(baseUrl = "").isUsable)
        assertEquals("X-API-Key", profile.apiKeyHeader)
    }

    @Test
    fun `Tavily 缺地址不可用`() {
        assertFalse(SearchProviderProfile.tavily().copy(baseUrl = "").isUsable)
        assertTrue(SearchProviderProfile.tavily().isUsable)
    }

    @Test
    fun `缺配置时说明缺什么`() {
        val text = SearchProviderProfile.searxng().describe()
        assertTrue(text.contains("还缺配置"))
    }

    @Test
    fun `未知协议退回 JSON`() {
        assertEquals(SearchApiProtocol.JSON, SearchApiProtocol.from("不存在"))
        assertEquals(SearchApiProtocol.SEARXNG, SearchApiProtocol.from("searxng"))
        assertEquals(SearchApiProtocol.JSON, SearchApiProtocol.from(null))
    }

    @Test
    fun `切换协议会补默认路径和请求方式`() {
        val json = SearchProviderProfile.keenable()
        val searx = json.withProtocol(SearchApiProtocol.SEARXNG)
        assertEquals("/search", searx.searchPath)
        assertEquals("GET", searx.method)
        val back = searx.withProtocol(SearchApiProtocol.JSON)
        assertEquals("/v1/search", back.searchPath)
        assertEquals("POST", back.method)
    }

    @Test
    fun `结果条数被限制在合理范围`() {
        val config = SearchConfig(limit = 10)
        assertEquals(10, config.limit)
    }

    @Test
    fun `当前供应商找不到时退回第一家`() {
        val config = SearchConfig(
            providers = listOf(SearchProviderProfile.bing(), SearchProviderProfile.keenable()),
            activeProviderId = "不存在",
        )
        assertEquals("builtin-bing", config.activeProvider.id)
    }
}
