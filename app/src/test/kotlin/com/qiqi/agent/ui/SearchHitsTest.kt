package com.qiqi.agent.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchHitsTest {

    @Test
    fun `解析 web_search 的文本输出`() {
        val text = """
            搜索到 2 条结果：

            1. 天秤座今日运势 - 星座屋
               https://www.xzw.com/fortune/libra/
               综合运势平稳，适合处理积压的事情。

            2. Libra Horoscope Today
               https://www.astrology.com/horoscope/libra
               今日宜沟通。
        """.trimIndent()

        val hits = parseSearchHits(text)

        assertEquals(2, hits.size)
        assertEquals("天秤座今日运势 - 星座屋", hits[0].title)
        assertEquals("https://www.xzw.com/fortune/libra/", hits[0].url)
        assertEquals("综合运势平稳，适合处理积压的事情。", hits[0].snippet)
        assertEquals("https://www.astrology.com/horoscope/libra", hits[1].url)
    }

    @Test
    fun `没有结果时不报错`() {
        assertEquals(0, parseSearchHits("没有搜到「天秤座」的结果。").size)
        assertEquals(0, parseSearchHits("").size)
    }
}
