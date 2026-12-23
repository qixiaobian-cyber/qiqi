package com.qiqi.agent.ui

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.data.Bot
import com.qiqi.agent.data.GeneralSettings

@Composable
fun PetSettingsScreen(
    bots: List<Bot>,
    settings: GeneralSettings,
    screenReadable: Boolean,
    onGeneralChange: (GeneralSettings) -> Unit,
    onPetToggle: (String, Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val overlayAllowed = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.M ||
        Settings.canDrawOverlays(context)
    val runningBots = bots.count { it.petEnabled && settings.desktopPet }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        BotHubPageHeader(title = "桌宠", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(screenScroll("PetSettingsScreen.kt:0"))
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BotHubCard(contentPadding = 18.dp) {
                BotHubSectionTitle("运行状态")
                Text(
                    when {
                        !settings.desktopPet -> "已关闭"
                        runningBots == 0 -> "已开启，尚未为 Bot 启用桌宠"
                        !overlayAllowed -> "等待悬浮窗权限"
                        else -> "${runningBots} 个 Bot 已允许桌宠显示"
                    },
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "启用后，桌宠会随当前 Bot 出现在其他应用上方；点击桌宠可让它查看当前屏幕，长按可输入消息。",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            BotHubCard(contentPadding = 0.dp) {
                BotHubSwitchRow(
                    title = "显示桌宠",
                    subtitle = "允许悬浮宠物显示在应用上方",
                    checked = settings.desktopPet,
                    onCheckedChange = { onGeneralChange(settings.copy(desktopPet = it)) },
                    icon = QiIcon.Sparkle,
                )
                BotHubDivider()
                BotHubRow(
                    title = "悬浮窗权限",
                    subtitle = if (overlayAllowed) "已开启" else "允许桌宠显示在其他应用上方",
                    icon = QiIcon.Circle,
                    trailing = {
                        Text(
                            if (overlayAllowed) "已开启" else "去开启",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = {
                        if (!overlayAllowed) {
                            val intent = android.content.Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                android.net.Uri.parse("package:${context.packageName}"),
                            )
                            context.startActivity(intent)
                        }
                    },
                )
            }

            BotHubCard(contentPadding = 0.dp) {
                BotHubSectionTitle("角色桌宠", modifier = Modifier.padding(horizontal = 14.dp))
                bots.forEachIndexed { index, bot ->
                    if (index > 0) BotHubDivider()
                    BotHubSwitchRow(
                        title = bot.name.ifBlank { "未命名 Bot" },
                        subtitle = if (bot.petEnabled) "此 Bot 允许显示桌宠" else "此 Bot 不显示桌宠",
                        checked = bot.petEnabled,
                        onCheckedChange = { onPetToggle(bot.id, it) },
                        icon = QiIcon.Robot,
                    )
                }
            }

            BotHubCard(contentPadding = 0.dp) {
                BotHubSwitchRow(
                    title = "屏幕读取权限",
                    subtitle = "桌宠查看当前屏幕内容时需要无障碍服务",
                    checked = screenReadable,
                    enabled = false,
                    onCheckedChange = {},
                    icon = QiIcon.Eye,
                )
            }

            BotHubCard(contentPadding = 16.dp) {
                Text(
                    "当前版本的桌宠支持悬浮头像、拖动位置、点按屏幕感知和长按输入；宠物包、在线桌宠目录、动画动作与物理行为尚未接入。",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
