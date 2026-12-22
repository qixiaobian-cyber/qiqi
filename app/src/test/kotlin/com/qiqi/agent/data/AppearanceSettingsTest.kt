package com.qiqi.agent.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceSettingsTest {

    @Test
    fun `默认值可直接使用`() {
        val settings = AppearanceSettings()
        assertEquals(ThemeMode.SYSTEM, settings.themeMode)
        assertEquals(AccentPalette.MONOCHROME, settings.accent)
        assertEquals(1.0f, settings.fontScale)
        assertEquals(MessageStyle.BUBBLE, settings.messageStyle)
        assertEquals(WidgetStyle.DEFAULT, settings.widgetStyle)
        assertTrue(settings.backgroundImage.isEmpty())
    }

    @Test
    fun `旧的简约样式只在升级迁移时切换到气泡`() {
        val previous = AppearanceSettings(messageStyle = MessageStyle.PLAIN)
        assertEquals(MessageStyle.BUBBLE, migrateMessageStyle(previous, migrated = false).messageStyle)
        assertEquals(MessageStyle.PLAIN, migrateMessageStyle(previous, migrated = true).messageStyle)
        val currentChoice = AppearanceSettings(messageStyle = MessageStyle.PLAIN)
        assertEquals(MessageStyle.PLAIN, migrateMessageStyle(currentChoice, migrated = true).messageStyle)
    }

    @Test
    fun `每个枚举都有可读标签`() {
        ThemeMode.entries.forEach { assertTrue(it.label.isNotBlank()) }
        AccentPalette.entries.forEach { assertTrue(it.label.isNotBlank()) }
        MessageStyle.entries.forEach { assertTrue(it.label.isNotBlank()) }
        WidgetStyle.entries.forEach { assertTrue(it.label.isNotBlank()) }
    }

    @Test
    fun `强调色的深浅两套颜色不同`() {
        // 深色下必须提亮，否则在深底上看不清
        AccentPalette.entries.forEach { palette ->
            assertNotEquals(
                "${palette.label} 的深色与浅色主色相同",
                palette.lightPrimary,
                palette.darkPrimary,
            )
        }
    }

    @Test
    fun `字号范围覆盖常用档位`() {
        assertTrue(AppearanceSettings.MIN_FONT_SCALE <= 0.85f)
        assertTrue(AppearanceSettings.MAX_FONT_SCALE >= 1.3f)
    }
}
