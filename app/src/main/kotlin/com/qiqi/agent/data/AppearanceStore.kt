package com.qiqi.agent.data

import android.content.Context
import androidx.compose.ui.graphics.Color
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** 主题模式。跟随系统之外，允许手动指定明暗。 */
enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色"),
}

/**
 * 强调色方案。
 *
 * 每个方案给出一组浅色与深色下的主色，具体配色由 Theme 展开。
 * 名字沿用外观页上的叫法，避免界面和数据两套词汇。
 */
enum class AccentPalette(val label: String, val lightPrimary: Long, val darkPrimary: Long) {
    /** 动态取色，Android 12+ 从壁纸取；低版本退回素白。 */
    DYNAMIC("动态配色", 0xFF111111, 0xFFEDEDED),
    MONOCHROME("黑白", 0xFF1C1C1C, 0xFFF1F1F1),
    COBALT("钴蓝", 0xFF3159D9, 0xFFA9BCFF),
    OLIVE("橄榄", 0xFF44563A, 0xFFA8B79A),
    PLAIN("素白", 0xFF111111, 0xFFEDEDED),
    SAKURA("暮樱", 0xFFC2185B, 0xFFF8BBD0),
    MOSS("苔野", 0xFF2E7D32, 0xFFA5D6A7),
    AMBER("琥珀", 0xFFB26A00, 0xFFFFCC80),
    CLAUDE("Claude", 0xFFC15F3C, 0xFFE8A87C),
}

/** AI 消息的展示方式。 */
enum class MessageStyle(val label: String) {
    /** 不套气泡，直接排在背景上。 */
    PLAIN("简约"),

    /** 套一层浅色气泡。 */
    BUBBLE("气泡"),
}

internal fun migrateMessageStyle(settings: AppearanceSettings, migrated: Boolean): AppearanceSettings =
    if (!migrated && settings.messageStyle == MessageStyle.PLAIN) {
        settings.copy(messageStyle = MessageStyle.BUBBLE)
    } else {
        settings
    }

/** 对话列表里是否显示头像，以及显示哪一方。 */
enum class ChatLayout(val label: String) {
    /** 不显示任何头像，消息直接排列。 */
    NONE("默认"),

    /** 助手消息左侧显示当前 Bot 头像。 */
    BOT("显示 BOT 头像"),

    /** 用户消息右侧显示本机用户头像。 */
    USER("显示用户头像"),

    /** 双方消息都带各自头像。 */
    BOTH("显示对话双方头像"),
}

/** 控件样式。 */
enum class WidgetStyle(val label: String) {
    DEFAULT("默认"),

    /** 半透明磨砂。 */
    GLASS("液态玻璃"),
}

/**
 * 外观设置。
 *
 * 每一项都对应界面上的一个真实变化，没有只存不用的字段。
 */
@Serializable
data class AppearanceSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accent: AccentPalette = AccentPalette.MONOCHROME,
    /** 聊天字号缩放，0.85 ~ 1.4。 */
    val fontScale: Float = 1.0f,
    val messageStyle: MessageStyle = MessageStyle.BUBBLE,
    val widgetStyle: WidgetStyle = WidgetStyle.DEFAULT,
    /** 对话头像布局。 */
    val chatLayout: ChatLayout = ChatLayout.NONE,
    val backgroundImage: String = "",
    /** 背景遮罩强度，0 ~ 1。越大字越清楚。 */
    val backgroundDim: Float = 0f,
    /** 背景模糊半径，0 ~ 25。 */
    val backgroundBlur: Float = 0f,
) {
    companion object {
        const val MIN_FONT_SCALE = 0.85f
        const val MAX_FONT_SCALE = 1.4f
        const val MAX_BLUR = 25f
    }
}

class AppearanceStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("qiqi_appearance", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** 背景图存放目录。 */
    fun backgroundDir() = java.io.File(appContext.filesDir, "background").apply { mkdirs() }

    fun load(): AppearanceSettings {
        val raw = prefs.getString(KEY, null) ?: return AppearanceSettings().also {
            prefs.edit()
                .putBoolean(KEY_ACCENT_MIGRATED, true)
                .putBoolean(KEY_COLD_THEME_MIGRATED, true)
                .putBoolean(KEY_MESSAGE_STYLE_MIGRATED, true)
                .apply()
        }
        return runCatching {
            json.decodeFromString(AppearanceSettings.serializer(), raw)
        }.getOrElse { AppearanceSettings() }.let { settings ->
            settings.copy(
                fontScale = settings.fontScale
                    .coerceIn(AppearanceSettings.MIN_FONT_SCALE, AppearanceSettings.MAX_FONT_SCALE),
                backgroundDim = settings.backgroundDim.coerceIn(0f, 1f),
                backgroundBlur = settings.backgroundBlur.coerceIn(0f, AppearanceSettings.MAX_BLUR),
            ).let(::migrateAccent)
        }
    }

    private fun migrateAccent(settings: AppearanceSettings): AppearanceSettings {
        var migrated = settings
        if (!prefs.getBoolean(KEY_ACCENT_MIGRATED, false)) {
            prefs.edit().putBoolean(KEY_ACCENT_MIGRATED, true).apply()
            if (migrated.accent == AccentPalette.PLAIN) {
                migrated = migrated.copy(accent = AccentPalette.OLIVE)
            }
        }
        if (!prefs.getBoolean(KEY_COLD_THEME_MIGRATED, false)) {
            prefs.edit().putBoolean(KEY_COLD_THEME_MIGRATED, true).apply()
            if (migrated.accent == AccentPalette.OLIVE) {
                migrated = migrated.copy(accent = AccentPalette.COBALT)
            }
        }
        if (!prefs.getBoolean(KEY_BOTHUB_THEME_MIGRATED, false)) {
            prefs.edit().putBoolean(KEY_BOTHUB_THEME_MIGRATED, true).apply()
            if (migrated.accent == AccentPalette.COBALT) {
                migrated = migrated.copy(accent = AccentPalette.MONOCHROME)
            }
        }
        val messageStyleMigrated = prefs.getBoolean(KEY_MESSAGE_STYLE_MIGRATED, false)
        if (!messageStyleMigrated) {
            prefs.edit().putBoolean(KEY_MESSAGE_STYLE_MIGRATED, true).apply()
            migrated = migrateMessageStyle(migrated, migrated = false)
        }
        return migrated.takeIf { it != settings }?.also(::save) ?: settings
    }

    fun save(settings: AppearanceSettings) {
        prefs.edit()
            .putString(KEY, json.encodeToString(AppearanceSettings.serializer(), settings))
            .apply()
    }

    private companion object {
        const val KEY = "settings"
        const val KEY_ACCENT_MIGRATED = "accent_migrated"
        const val KEY_COLD_THEME_MIGRATED = "cold_theme_migrated"
        const val KEY_BOTHUB_THEME_MIGRATED = "bothub_theme_migrated"
        const val KEY_MESSAGE_STYLE_MIGRATED = "message_style_migrated"
    }
}

/** 强调色展开成具体颜色，供 Theme 使用。 */
fun AccentPalette.primary(dark: Boolean): Color =
    Color(if (dark) darkPrimary else lightPrimary)
