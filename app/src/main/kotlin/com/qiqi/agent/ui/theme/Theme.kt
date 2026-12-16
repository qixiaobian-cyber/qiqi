@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.qiqi.agent.ui.theme

import android.os.Build
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.qiqi.agent.data.AccentPalette
import com.qiqi.agent.data.primary
import com.qiqi.agent.data.AppearanceSettings
import com.qiqi.agent.data.ChatLayout
import com.qiqi.agent.data.MessageStyle
import com.qiqi.agent.data.ThemeMode
import com.qiqi.agent.data.WidgetStyle

/**
 * 界面外观的运行时参数。
 *
 * 字号缩放和控件样式不适合塞进 ColorScheme，单独用 CompositionLocal 下发，
 * 让聊天页等地方不必层层传参。
 */
data class Appearance(
    val fontScale: Float = 1.0f,
    val messageStyle: MessageStyle = MessageStyle.PLAIN,
    val widgetStyle: WidgetStyle = WidgetStyle.DEFAULT,
    val chatLayout: ChatLayout = ChatLayout.NONE,
) {
    /** 按缩放比例换算字号。 */
    fun sp(base: Float): androidx.compose.ui.unit.TextUnit =
        (base * fontScale).sp

    /** 控件是否用磨砂样式。 */
    val glass: Boolean get() = widgetStyle == WidgetStyle.GLASS
}

val LocalAppearance = staticCompositionLocalOf { Appearance() }

/** 浅色方案。背景固定为暖米色，强调色只替换 primary 与容器色。 */
private fun lightColors(accent: Color) = lightColorScheme(
    primary = accent,
    onPrimary = Color.White,
    primaryContainer = accent,
    onPrimaryContainer = Color.White,
    background = Color(0xFFF6F1E4),
    onBackground = Color(0xFF23231C),
    surface = Color(0xFFFFFDF7),
    onSurface = Color(0xFF23231C),
    // 比 surface 深一档的暖色，给时间签、工具卡这类次级元素垫底
    surfaceVariant = Color(0xFFF3ECDB),
    // 辅助文字要够深，浅灰写在米色底上对比度不足
    onSurfaceVariant = Color(0xFF6F6858),
    secondaryContainer = Color(0xFFF0E4C3),
    onSecondaryContainer = Color(0xFF3B3729),
    outline = Color(0xFFD9D0BA),
    outlineVariant = Color(0xFFE4DBC4),
    // 4.03:1 在米色底上偏低，压深到 5.0:1
    error = Color(0xFFC22E2E),
    onError = Color.White,
    errorContainer = Color(0xFFFDECEC),
    onErrorContainer = Color(0xFFB3261E),
)

/** 深色方案。深色下强调色要提亮，底色也走暖黑，否则和浅色的米色调性割裂。 */
private fun darkColors(accent: Color) = darkColorScheme(
    primary = accent,
    onPrimary = Color(0xFF111111),
    primaryContainer = accent,
    onPrimaryContainer = Color(0xFF111111),
    background = Color(0xFF161310),
    onBackground = Color(0xFFF2EEE6),
    surface = Color(0xFF211D17),
    onSurface = Color(0xFFF2EEE6),
    surfaceVariant = Color(0xFF2A251E),
    onSurfaceVariant = Color(0xFFA8A294),
    secondaryContainer = Color(0xFF332E24),
    onSecondaryContainer = Color(0xFFEDE8DC),
    outline = Color(0xFF3B362C),
    outlineVariant = Color(0xFF2C2820),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2A0A0A),
    errorContainer = Color(0xFF3A1A1A),
    onErrorContainer = Color(0xFFFFB4AB),
)

/** 是否用深色。跟随系统时看系统设置，否则看用户选择。 */
@Composable
fun AppearanceSettings.isDark(): Boolean = when (themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun QiQiTheme(
    settings: AppearanceSettings = AppearanceSettings(),
    content: @Composable () -> Unit,
) {
    val dark = settings.isDark()
    val context = LocalContext.current

    val scheme = remember(settings.accent, dark) {
        when {
            // 动态配色只取主色，底色仍走暖米色，否则整页会被壁纸色调带跑
            settings.accent == AccentPalette.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                if (dark) dynamicDarkColorScheme(context)
                else lightColors(dynamicLightColorScheme(context).primary)
            }
            dark -> darkColors(settings.accent.primary(true))
            else -> lightColors(settings.accent.primary(false))
        }
    }

    val appearance = remember(settings) {
        Appearance(
            fontScale = settings.fontScale,
            messageStyle = settings.messageStyle,
            widgetStyle = settings.widgetStyle,
            chatLayout = settings.chatLayout,
        )
    }

    CompositionLocalProvider(LocalAppearance provides appearance) {
        MaterialTheme(colorScheme = scheme) {
            // 全局关掉点击涟漪：暖米色底上那层灰会把界面压脏
            CompositionLocalProvider(
                LocalIndication provides NoIndication,
                LocalRippleConfiguration provides null,
            ) {
                content()
            }
        }
    }
}
