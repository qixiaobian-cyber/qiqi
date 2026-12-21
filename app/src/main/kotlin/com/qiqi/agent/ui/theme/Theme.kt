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
    val glass: Boolean get() =
        widgetStyle == WidgetStyle.GLASS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
}

val LocalAppearance = staticCompositionLocalOf { Appearance() }

/** 浅色方案。冷白底色保持干净，强调色由用户选择。 */
private fun lightColors(accent: Color) = lightColorScheme(
    primary = accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEAEAEA),
    onPrimaryContainer = Color(0xFF1C1C1C),
    background = Color(0xFFF2F2F2),
    onBackground = Color(0xFF1C1C1C),
    surface = Color.White,
    onSurface = Color(0xFF1C1C1C),
    surfaceVariant = Color(0xFFF5F5F5),
    onSurfaceVariant = Color(0xFF595959),
    secondaryContainer = Color(0xFFF2F2F2),
    onSecondaryContainer = Color(0xFF1C1C1C),
    outline = Color(0xFF9E9E9E),
    outlineVariant = Color(0xFFF2F2F2),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFFDECEC),
    onErrorContainer = Color(0xFF8C1D18),
)

/** 深色方案使用偏蓝的石墨底色，与浅色界面的冷色体系对应。 */
private fun darkColors(accent: Color) = darkColorScheme(
    primary = accent,
    onPrimary = Color(0xFF101010),
    primaryContainer = Color(0xFF303030),
    onPrimaryContainer = Color(0xFFF1F1F1),
    background = Color(0xFF101010),
    onBackground = Color(0xFFF1F1F1),
    surface = Color(0xFF191919),
    onSurface = Color(0xFFF1F1F1),
    surfaceVariant = Color(0xFF242424),
    onSurfaceVariant = Color(0xFFB8B8B8),
    secondaryContainer = Color(0xFF2B2B2B),
    onSecondaryContainer = Color(0xFFF1F1F1),
    outline = Color(0xFF777777),
    outlineVariant = Color(0xFF303030),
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
            // 动态配色只取主色，底色保持冷白，避免整页被壁纸色调带跑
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
            // 全局关掉点击涟漪，点击反馈统一由页面状态与按下态呈现
            CompositionLocalProvider(
                LocalIndication provides NoIndication,
                LocalRippleConfiguration provides null,
            ) {
                content()
            }
        }
    }
}
