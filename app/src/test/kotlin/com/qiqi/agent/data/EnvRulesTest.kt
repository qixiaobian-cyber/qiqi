package com.qiqi.agent.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnvRulesTest {

    @Test
    fun `合法变量名通过`() {
        assertNull(EnvRules.checkName("API_KEY"))
        assertNull(EnvRules.checkName("_private"))
        assertNull(EnvRules.checkName("a1"))
    }

    @Test
    fun `非法变量名被拒`() {
        assertTrue(EnvRules.checkName("") != null)
        assertTrue(EnvRules.checkName("1abc") != null)
        assertTrue(EnvRules.checkName("has space") != null)
        assertTrue(EnvRules.checkName("has-dash") != null)
    }

    @Test
    fun `拒绝会改变加载行为的变量`() {
        // 这些能借一次「无害配置」绕过 shell 的逐次审批
        listOf("LD_PRELOAD", "LD_LIBRARY_PATH", "PATH", "IFS").forEach { name ->
            assertTrue("$name 应被拒绝", EnvRules.checkName(name) != null)
        }
    }

    @Test
    fun `拒绝时大小写不敏感`() {
        assertTrue(EnvRules.checkName("ld_preload") != null)
        assertTrue(EnvRules.checkName("Path") != null)
    }

    @Test
    fun `值里的空字符被拒`() {
        assertNull(EnvRules.checkValue("normal"))
        assertTrue(EnvRules.checkValue("a\u0000b") != null)
    }

    @Test
    fun `过长的值被拒`() {
        assertTrue(EnvRules.checkValue("x".repeat(8193)) != null)
    }

    @Test
    fun `只导出启用的变量`() {
        val map = EnvRules.toMap(
            listOf(
                EnvVar("A", "1"),
                EnvVar("B", "2", enabled = false),
                EnvVar("C", "3"),
            )
        )
        assertEquals(mapOf("A" to "1", "C" to "3"), map)
    }

    @Test
    fun `非法项不进入导出结果`() {
        val map = EnvRules.toMap(
            listOf(
                EnvVar("OK", "1"),
                EnvVar("LD_PRELOAD", "/tmp/evil.so"),
                EnvVar("bad name", "2"),
            )
        )
        assertEquals(mapOf("OK" to "1"), map)
    }
}
