package com.qiqi.agent.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.data.GeneralSettings
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/**
 * 通用设置。
 *
 * 只放真正会影响运行行为的项：上下文长度与预算直接决定每轮对话送给模型的
 * 历史与循环上限，开关控制交互细节。改完立即生效，不需要重启。
 */
@Composable
fun GeneralScreen(
    settings: GeneralSettings,
    onChange: (GeneralSettings) -> Unit,
    dreamRunning: Boolean,
    dreamMessage: String?,
    onDreamNow: () -> Unit,
    onBack: () -> Unit,
    onPetSettings: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        BotHubPageHeader(title = "通用", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(screenScroll("GeneralScreen.kt:0"))
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Card {
                Label("上下文长度")
                Text(
                    "${settings.contextMessages} 条",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
                Slider(
                    value = settings.contextMessages.toFloat(),
                    onValueChange = {
                        onChange(settings.copy(contextMessages = it.toInt()))
                    },
                    valueRange = GeneralSettings.MIN_CONTEXT.toFloat()..
                        GeneralSettings.MAX_CONTEXT.toFloat(),
                    steps = 18,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                    ),
                )
                Text(
                    "每轮送给模型的历史消息条数。调大更连贯但更费 token，" +
                        "长对话卡顿时可以调小。",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Card {
                Label("单轮步数上限")
                Text(
                    "${settings.maxSteps} 步",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
                Slider(
                    value = settings.maxSteps.toFloat(),
                    onValueChange = { onChange(settings.copy(maxSteps = it.toInt())) },
                    valueRange = GeneralSettings.MIN_STEPS.toFloat()..
                        GeneralSettings.MAX_STEPS.toFloat(),
                    steps = 18,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                    ),
                )
                Spacer(Modifier.height(8.dp))
                Label("工具调用上限")
                Text(
                    "${settings.maxToolCalls} 次",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
                Slider(
                    value = settings.maxToolCalls.toFloat(),
                    onValueChange = { onChange(settings.copy(maxToolCalls = it.toInt())) },
                    valueRange = GeneralSettings.MIN_TOOL_CALLS.toFloat()..
                        GeneralSettings.MAX_TOOL_CALLS.toFloat(),
                    steps = 48,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                    ),
                )
                Text(
                    "超过任一项就停下来并说明原因，避免模型陷入死循环。",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Card {
                ToggleRow(
                    title = "记忆引擎",
                    hint = "对话 / Bot / 群 分层记忆，自动注入与检索",
                    checked = settings.memoryEngine,
                    onChange = { onChange(settings.copy(memoryEngine = it)) },
                )
                Spacer(Modifier.height(4.dp))
                ToggleRow(
                    title = "自动记下值得记的事",
                    hint = "每两轮用快模型抽一次，会多一次调用",
                    checked = settings.memoryAutoCapture,
                    onChange = { onChange(settings.copy(memoryAutoCapture = it)) },
                )
                Spacer(Modifier.height(4.dp))
                ToggleRow(
                    title = "上下文装不下时先问我",
                    hint = "关掉就直接发，让上游自己截断",
                    checked = settings.contextGuard,
                    onChange = { onChange(settings.copy(contextGuard = it)) },
                )
                Spacer(Modifier.height(4.dp))
                ToggleRow(
                    title = "允许操作手机",
                    hint = "关闭后模型不再获得界面操作工具",
                    checked = settings.deviceControl,
                    onChange = { onChange(settings.copy(deviceControl = it)) },
                )
            }

            Card {
                Label("陪伴")
                Spacer(Modifier.height(8.dp))
                ToggleRow(
                    title = "生命（主动消息）",
                    hint = "关掉后所有角色都不再主动找你",
                    checked = settings.life,
                    onChange = { onChange(settings.copy(life = it)) },
                )
                Spacer(Modifier.height(4.dp))
                ToggleRow(
                    title = "病娇模式",
                    hint = "关掉后所有角色都不能读使用时长、锁屏",
                    checked = settings.yandere,
                    onChange = { onChange(settings.copy(yandere = it)) },
                )
                Spacer(Modifier.height(4.dp))
                BotHubSwitchRow(
                    title = "桌宠模式",
                    subtitle = "关掉后不会再出现悬浮球",
                    checked = settings.desktopPet,
                    onCheckedChange = { onChange(settings.copy(desktopPet = it)) },
                )
                BotHubDivider()
                BotHubRow(
                    title = "桌宠设置",
                    subtitle = "运行状态、权限和互动",
                    icon = QiIcon.Sparkle,
                    onClick = onPetSettings,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "这三个功能还要在每个 Bot 的设置里单独打开；这里是总闸。",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Card {
                Label("梦境复盘")
                Spacer(Modifier.height(8.dp))
                ToggleRow(
                    title = "每天凌晨自动复盘",
                    hint = "用快速模型整理前一天的对话，更新人格与记忆",
                    checked = settings.dreamEnabled,
                    onChange = { onChange(settings.copy(dreamEnabled = it)) },
                )
                Text(
                    "回顾会写进「梦境复盘」会话并发送通知；关闭开关不影响立即复盘。",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = if (dreamRunning) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clickable(enabled = !dreamRunning, onClick = onDreamNow),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            if (dreamRunning) "正在复盘…" else "立即复盘",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (dreamRunning) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onPrimary
                            },
                        )
                    }
                }
                dreamMessage?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        it,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Card(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Large),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

@Composable
private fun Label(text: String) {
    Text(text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ToggleRow(
    title: String,
    hint: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(hint, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
            ),
        )
    }
}
