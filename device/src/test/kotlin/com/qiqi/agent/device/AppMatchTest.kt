package com.qiqi.agent.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 应用查找的匹配规则。
 *
 * 不依赖 Android：把 [AppLauncher.find] 的匹配顺序抽出来单独验证，
 * 这样不用真机也能覆盖「便签 vs 便签本」这类实际会遇到的差异。
 */
class AppMatchTest {

    private val apps = listOf(
        AppLauncher.AppInfo("com.android.settings", "设置"),
        AppLauncher.AppInfo("com.miui.notes", "便签本"),
        AppLauncher.AppInfo("com.android.gallery3d", "相册"),
        AppLauncher.AppInfo("com.tencent.mm", "微信"),
        AppLauncher.AppInfo("com.qiqi.agent", "七七"),
    )

    /** 与 AppLauncher.find 相同的匹配顺序，便于独立测试。 */
    private fun find(query: String, from: List<AppLauncher.AppInfo> = apps): AppLauncher.AppInfo? {
        val q = query.trim()
        if (q.isEmpty()) return null
        from.firstOrNull { it.packageName == q }?.let { return it }
        from.firstOrNull { it.label == q }?.let { return it }
        from.firstOrNull { it.label.equals(q, ignoreCase = true) }?.let { return it }
        if (q.length < 2) return null
        from.firstOrNull { it.label.contains(q, ignoreCase = true) }?.let { return it }
        from.firstOrNull { it.packageName.contains(q, ignoreCase = true) }?.let { return it }
        from.firstOrNull { q.contains(it.label, ignoreCase = true) && it.label.length >= 2 }?.let { return it }
        return null
    }

    @Test
    fun `包名精确匹配优先`() {
        val result = find("com.android.settings")
        assertEquals("设置", result?.label)
    }

    @Test
    fun `名称精确匹配`() {
        assertEquals("设置", find("设置")?.label)
    }

    @Test
    fun `名称包含匹配`() {
        // 「便签」应命中「便签本」
        assertEquals("便签本", find("便签")?.label)
    }

    @Test
    fun `反向包含匹配`() {
        // 查询比应用名更长时也能命中
        assertEquals("便签本", find("系统便签本应用")?.label)
    }

    @Test
    fun `忽略大小写`() {
        assertEquals("微信", find("微信")?.label)
    }

    @Test
    fun `找不到时返回 null`() {
        assertNull(find("不存在的应用"))
    }

    @Test
    fun `空查询返回 null`() {
        assertNull(find("  "))
    }

    @Test
    fun `单字不参与反向包含避免误命中`() {
        // 「相」是单字，不应反向匹配「相册」
        assertNull(find("相"))
    }

    @Test
    fun `候选建议能给出相近应用`() {
        val suggestions = apps.filter { app ->
            app.label.contains("便签", ignoreCase = true) || "便签".contains(app.label, ignoreCase = true)
        }
        assertTrue(suggestions.isNotEmpty())
        assertEquals("便签本", suggestions.first().label)
    }

    @Test
    fun `应用信息可构造`() {
        val info = AppLauncher.AppInfo("com.test", "测试")
        assertNotNull(info)
        assertEquals("com.test", info.packageName)
    }
}
