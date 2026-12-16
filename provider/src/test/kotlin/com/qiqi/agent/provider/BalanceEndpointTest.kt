package com.qiqi.agent.provider

import org.junit.Assert.assertEquals
import org.junit.Test

class BalanceEndpointTest {

    @Test
    fun `余额接口从根路径发起，去掉版本段`() {
        assertEquals("https://api.deepseek.com", BalanceClient.rootOf("https://api.deepseek.com/v1/"))
        assertEquals("https://openrouter.ai", BalanceClient.rootOf("https://openrouter.ai/api/v1"))
        assertEquals("https://api.siliconflow.cn", BalanceClient.rootOf("https://api.siliconflow.cn/v1"))
        assertEquals("https://example.test", BalanceClient.rootOf("https://example.test"))
    }
}
