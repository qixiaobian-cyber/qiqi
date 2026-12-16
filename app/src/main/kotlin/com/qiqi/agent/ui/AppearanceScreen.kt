package com.qiqi.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.data.AccentPalette
import com.qiqi.agent.data.AppearanceSettings
import com.qiqi.agent.data.ChatLayout
import com.qiqi.agent.data.MessageStyle
import com.qiqi.agent.data.ThemeMode
import com.qiqi.agent.data.WidgetStyle
import com.qiqi.agent.ui.theme.ScrimNone
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/**
 * 外观设置。六项都能立刻看到效果，没有只存不用的项。
 *
 * 布局照 BotHub：两张白色卡片，每行左侧图标、右侧标题与当前值，
 * 点开是底部弹出的选项列表。
 */
@Composable
fun AppearanceScreen(
    settings: AppearanceSettings,
    onChange: (AppearanceSettings) -> Unit,
    onBack: () -> Unit,
    onBackground: () -> Unit,
) {
    var picking by remember { mutableStateOf<Picker?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(50),
                modifier = Modifier.size(38.dp).clickable(onClick = onBack),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    QiIcon(QiIcon.Back, size = 17.dp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            Text(
                "外观", fontWeight = FontWeight.Medium, modifier = Modifier.align(Alignment.Center),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AppearanceCard {
                AppearanceRow(
                    icon = "◐",
                    title = "主题模式",
                    value = settings.themeMode.label,
                    onClick = { picking = Picker.THEME },
                )
                CardDivider()
                AppearanceRow(
                    icon = "◑",
                    title = "强调色",
                    value = settings.accent.label,
                    onClick = { picking = Picker.ACCENT },
                )
            }

            AppearanceCard {
                AppearanceRow(
                    icon = "Aa",
                    title = "聊天字体大小",
                    value = "当前 ${(settings.fontScale * 100).toInt()}%",
                    onClick = { picking = Picker.FONT },
                )
                CardDivider()
                AppearanceRow(
                    icon = "▥",
                    title = "AI 消息样式",
                    value = settings.messageStyle.label,
                    onClick = { picking = Picker.MESSAGE },
                )
                CardDivider()
                AppearanceRow(
                    icon = "◧",
                    title = "对话样式",
                    value = settings.chatLayout.label,
                    onClick = { picking = Picker.CHAT },
                )
                CardDivider()
                AppearanceRow(
                    icon = "◯",
                    title = "控件样式",
                    value = settings.widgetStyle.label,
                    onClick = { picking = Picker.WIDGET },
                )
                CardDivider()
                AppearanceRow(
                    icon = "▣",
                    title = "聊天背景",
                    value = if (settings.backgroundImage.isEmpty()) "选择聊天背景图片并调整遮罩、模糊"
                    else "已设置 · 遮罩 ${(settings.backgroundDim * 100).toInt()}%",
                    onClick = onBackground,
                )
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    when (picking) {
        Picker.THEME -> ChoiceSheet(
            title = "主题模式",
            options = ThemeMode.entries.map { it.label },
            selected = ThemeMode.entries.indexOf(settings.themeMode),
            onPick = { index ->
                onChange(settings.copy(themeMode = ThemeMode.entries[index]))
                picking = null
            },
            onDismiss = { picking = null },
        )

        Picker.ACCENT -> AccentSheet(
            selected = settings.accent,
            onPick = { accent ->
                onChange(settings.copy(accent = accent))
                picking = null
            },
            onDismiss = { picking = null },
        )

        Picker.FONT -> FontSheet(
            current = settings.fontScale,
            onPick = { scale ->
                onChange(settings.copy(fontScale = scale))
                picking = null
            },
            onDismiss = { picking = null },
        )

        Picker.MESSAGE -> ChoiceSheet(
            title = "AI 消息样式",
            options = MessageStyle.entries.map { it.label },
            selected = MessageStyle.entries.indexOf(settings.messageStyle),
            onPick = { index ->
                onChange(settings.copy(messageStyle = MessageStyle.entries[index]))
                picking = null
            },
            onDismiss = { picking = null },
        )

        Picker.CHAT -> ChoiceSheet(
            title = "对话样式",
            options = ChatLayout.entries.map { it.label },
            selected = ChatLayout.entries.indexOf(settings.chatLayout),
            onPick = { index ->
                onChange(settings.copy(chatLayout = ChatLayout.entries[index]))
                picking = null
            },
            onDismiss = { picking = null },
        )

        Picker.WIDGET -> ChoiceSheet(
            title = "控件样式",
            options = WidgetStyle.entries.map { it.label },
            selected = WidgetStyle.entries.indexOf(settings.widgetStyle),
            onPick = { index ->
                onChange(settings.copy(widgetStyle = WidgetStyle.entries[index]))
                picking = null
            },
            onDismiss = { picking = null },
        )

        null -> Unit
    }
}

private enum class Picker { THEME, ACCENT, FONT, MESSAGE, CHAT, WIDGET }

@Composable
private fun AppearanceCard(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Large),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(vertical = 4.dp)) { content() }
    }
}

@Composable
private fun CardDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 62.dp, end = 18.dp)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}

@Composable
private fun AppearanceRow(
    icon: String,
    title: String,
    value: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(30.dp), contentAlignment = Alignment.CenterStart) {
            Text(icon, fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                value,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 通用选项底部面板。当前项右侧打勾。 */
@Composable
private fun ChoiceSheet(
    title: String,
    options: List<String>,
    selected: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    SheetScrim(onDismiss) {
        Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 22.dp)) {
            Text(
                title,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(14.dp))
            options.forEachIndexed { index, label ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(index) }
                        .padding(vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        label,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (index == selected) {
                        Text(
                            "✓",
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

/** 强调色：每项左侧画一个小色盘。 */
@Composable
private fun AccentSheet(
    selected: AccentPalette,
    onPick: (AccentPalette) -> Unit,
    onDismiss: () -> Unit,
) {
    SheetScrim(onDismiss) {
        Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 22.dp)) {
            Text(
                "强调色",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(10.dp))
            AccentPalette.entries.forEach { palette ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(palette) }
                        .padding(vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AccentSwatch(palette)
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            palette.label,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (palette == AccentPalette.DYNAMIC) {
                            Text(
                                "根据壁纸自动取色（Android 12+）",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (palette == selected) {
                        Text(
                            "◉",
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    } else {
                        Text(
                            "○",
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }
        }
    }
}

/** 色盘：两色斜切圆，示意该方案的配色倾向。 */
@Composable
private fun AccentSwatch(palette: AccentPalette) {
    val light = Color(palette.lightPrimary)
    val tint = when (palette) {
        AccentPalette.DYNAMIC -> Color(0xFFE3E8FF)
        AccentPalette.OLIVE -> Color(0xFFE7EBDD)
        AccentPalette.PLAIN -> Color(0xFFEFEFEF)
        AccentPalette.SAKURA -> Color(0xFFFFE3EC)
        AccentPalette.MOSS -> Color(0xFFE4F5E0)
        AccentPalette.AMBER -> Color(0xFFFFF1D6)
        AccentPalette.CLAUDE -> Color(0xFFFFE8DC)
    }
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(
                Brush.linearGradient(listOf(tint, tint.copy(alpha = 0.6f))),
                CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .background(light, CircleShape),
        )
    }
}

/** 字号：底部面板里放实时预览与滑杆。 */
@Composable
private fun FontSheet(
    current: Float,
    onPick: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(current) }

    SheetScrim(onDismiss) {
        Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 22.dp)) {
            Text(
                "聊天字体大小",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(16.dp))

            // 预览直接按当前比例渲染，拖动时立刻能看到
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(AppRadius.Medium),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "这是一段预览文字，用来确认字号是否合适。",
                        fontSize = (16 * value).sp,
                        lineHeight = (26 * value).sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "字体大小",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${(value * 100).toInt()}%",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(6.dp))
            androidx.compose.material3.Slider(
                value = value,
                onValueChange = { value = it },
                valueRange = AppearanceSettings.MIN_FONT_SCALE..AppearanceSettings.MAX_FONT_SCALE,
                steps = 10,
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "更紧凑",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "更大",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(18.dp))
            Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth().clickable { onPick(value) },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        "应用",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(vertical = 13.dp),
                    )
                }
            }
        }
    }
}

/** 所有底部面板共用的遮罩与容器。 */
@Composable
private fun SheetScrim(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimNone)
            .clickable(onClick = onDismiss),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(AppRadius.XLarge),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 40.dp)
                // 面板自己不把点击传给遮罩，否则点内容也会关掉
                .clickable(enabled = false) {},
        ) {
            content()
        }
    }
}
