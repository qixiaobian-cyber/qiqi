package com.qiqi.agent.provider

import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderKeysTest {

    private fun profile(apiKey: String, extra: List<String> = emptyList()) = ProviderProfile(
        name = "中转",
        baseUrl = "https://example.com/v1",
        apiKey = apiKey,
        extraKeys = extra,
        modelProfiles = listOf(ModelProfile(id = "m", name = "deepseek-chat")),
    )

    @Test
    fun `只有主 Key 时轮换列表就一条`() {
        assertEquals(listOf("sk-a"), profile("sk-a").allKeys)
    }

    @Test
    fun `备用 Key 接在主 Key 后面`() {
        assertEquals(
            listOf("sk-a", "sk-b", "sk-c"),
            profile("sk-a", listOf("sk-b", "sk-c")).allKeys,
        )
    }

    @Test
    fun `空白与重复的 Key 会被剔除`() {
        assertEquals(
            listOf("sk-a", "sk-b"),
            profile(" sk-a ", listOf("", "  ", "sk-a", "sk-b\n")).allKeys.map { it.trim() },
        )
    }

    @Test
    fun `没有主 Key 时仍能靠备用 Key 用起来`() {
        val p = profile("", listOf("sk-b")).copy(enabled = true)
        assertEquals(listOf("sk-b"), p.allKeys)
        // isUsable 仍然按主 Key 判断：界面上的那一个必须填
        assertEquals(false, p.isUsable)
    }
}
