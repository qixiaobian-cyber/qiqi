package com.qiqi.agent.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.data.AppProfile
import com.qiqi.agent.ui.theme.AppRadius

/**
 * 设置页，布局对齐 BotHub。
 *
 * 顶部圆形返回按钮 + 居中标题；正文按分组，组标题在卡片外，
 * 条目之间用细分隔线，行高较大、留白充足。
 */
@Composable
fun SettingsScreen(
    state: ChatUiState,
    onBack: () -> Unit,
    onProviders: () -> Unit,
    onBots: () -> Unit,
    onGroups: () -> Unit,
    onModelRoles: () -> Unit,
    onMcp: () -> Unit,
    onPhoneControl: () -> Unit,
    onBackgroundRun: () -> Unit,
    onOverlay: () -> Unit,
    onInstallSandbox: () -> Unit,
    onInstallNode: () -> Unit,
    onDiagnoseSandbox: () -> Unit,
    onTasks: () -> Unit,
    onVoice: () -> Unit,
    onSpeech: () -> Unit,
    onSkills: () -> Unit,
    onSearchService: () -> Unit,
    onBrowser: () -> Unit,
    onStats: () -> Unit,
    onEnv: () -> Unit,
    onAppearance: () -> Unit,
    onGeneral: () -> Unit,
    onAbout: () -> Unit,
    onIm: () -> Unit,
    onFavorites: () -> Unit,
    onMemoryEngine: () -> Unit,
    onBackup: () -> Unit,
    onCloudSync: () -> Unit,
    onEditProfile: () -> Unit,
    onAccount: () -> Unit,
    onPetSettings: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        // 顶栏
        BotHubPageHeader(title = "设置", onBack = onBack)

        LazyColumn(
            state = screenListScroll("settings"),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        ) {
            item(key = "profile") {
                // 应用身份：名字、头像、签名都能改
                ProfileCard(
                    profile = state.profile,
                    onClick = onAccount,
                )
            }

            item(key = "ai") {
                SettingsGroup("AI 配置") {
                    SettingsRow(QiIcon.Cloud, "模型服务", onClick = onProviders)
                    RowDivider()
                    SettingsRow(
                        icon = QiIcon.Mask,
                        title = "Bots",
                        subtitle = state.activeBotLabel,
                        onClick = onBots,
                    )
                    RowDivider()
                    SettingsRow(
                        icon = QiIcon.Chat,
                        title = "群聊",
                        subtitle = if (state.groups.isEmpty()) "把几个 Bot 拉进同一个对话"
                        else "${state.groups.size} 个群聊",
                        onClick = onGroups,
                    )
                    RowDivider()
                    SettingsRow(
                        icon = QiIcon.Sparkle,
                        title = "默认模型",
                        subtitle = state.fastModelLabel,
                        onClick = onModelRoles,
                    )
                    RowDivider()
                    SettingsRow(QiIcon.Layers, "MCP", onClick = onMcp)
                }
            }

            item(key = "device") {
                SettingsGroup("设备与自动化") {
                    SettingsRow(
                        icon = QiIcon.Sparkle,
                        title = "桌宠",
                        subtitle = if (state.general.desktopPet) "已开启 · ${state.bots.count { it.petEnabled }} 个角色允许显示"
                        else "已关闭",
                        onClick = onPetSettings,
                    )
                    RowDivider()
                    SettingsRow(
                        icon = QiIcon.Robot,
                        title = "手机控制",
                        subtitle = if (state.capabilities.canControlScreen) "无障碍已开启"
                        else "需要无障碍权限才能操作手机",
                        onClick = onPhoneControl,
                    )
                    RowDivider()
                    SettingsRow(
                        icon = QiIcon.Circle,
                        title = "悬浮窗",
                        subtitle = if (state.canFloat) "已开启"
                        else "未开启，确认时会切到前台",
                        onClick = onOverlay,
                    )
                    RowDivider()
                    SettingsRow(
                        icon = QiIcon.Clock,
                        title = "定时任务",
                        subtitle = if (state.tasks.isEmpty()) "到点自动跑一次"
                        else "${state.tasks.count { it.enabled }} 个已启用，共 ${state.tasks.size} 个",
                        onClick = onTasks,
                    )
                    RowDivider()
                    SettingsRow(
                        icon = QiIcon.Battery,
                        title = "后台运行",
                        subtitle = "${state.background.summary}，仍需按机型确认厂商后台设置",
                        onClick = onBackgroundRun,
                    )
                }
            }

            item(key = "extensions") {
                SettingsGroup("扩展能力") {
                    SettingsRow(
                        icon = QiIcon.Terminal,
                        title = "Linux 沙箱",
                        subtitle = when {
                            state.sandboxInstalling -> state.sandboxMessage ?: "安装中…"
                            state.sandbox.ready -> state.sandbox.describe()
                            state.sandboxMessage != null -> state.sandboxMessage
                            else -> "安装后可在沙箱里跑 shell 命令"
                        },
                        onClick = onInstallSandbox,
                    )
                    if (state.sandbox.ready) {
                        RowDivider()
                        SettingsRow(
                            icon = QiIcon.Bolt,
                            title = "安装 Node",
                            subtitle = when {
                                state.nodeInstalling -> state.nodeMessage ?: "安装中…"
                                state.nodeMessage != null -> state.nodeMessage
                                state.sandbox.hasNode -> state.sandbox.nodeDescription.ifBlank { "node / npm / npx 已装好" }
                                else -> "给沙箱装 node / npm / npx，供 npx 安装技能"
                            },
                            onClick = onInstallNode,
                        )
                        RowDivider()
                        SettingsRow(
                            icon = QiIcon.Shield,
                            title = "沙箱自检",
                            subtitle = if (state.sandboxDiagnosing) "检查中…" else "逐层检查 proot 能否启动",
                            onClick = onDiagnoseSandbox,
                        )
                    }
                    if (state.sandboxDiagnosis.isNotEmpty()) {
                        RowDivider()
                        DiagnosisReport(state.sandboxDiagnosis)
                    }
                    RowDivider()
                    SettingsRow(
                        icon = QiIcon.Bolt,
                        title = "技能",
                        subtitle = if (state.skills.isEmpty()) "通过 SKILL.md 扩展能力"
                        else "${state.skills.count { it.enabled }} 个已启用，共 ${state.skills.size} 个",
                        onClick = onSkills,
                    )
                    RowDivider()
                    SettingsRow(
                        icon = QiIcon.Search,
                        title = "搜索服务",
                        subtitle = state.search.describe(),
                        onClick = onSearchService,
                    )
                    RowDivider()
                    SettingsRow(
                        icon = QiIcon.Browser,
                        title = "浏览器",
                        subtitle = state.browser.describe(),
                        onClick = onBrowser,
                    )
                    RowDivider()
                    SettingsRow(
                        icon = QiIcon.Gear,
                        title = "环境变量",
                        subtitle = if (state.envVars.isEmpty()) "给 shell 与沙箱注入变量"
                        else "${state.envVars.count { it.enabled }} 个已启用，共 ${state.envVars.size} 个",
                        onClick = onEnv,
                    )
                }
            }

            item(key = "preferences") {
                SettingsGroup("偏好设置") {
                    SettingsRow(
                        icon = QiIcon.Speaker,
                        title = "语音播报",
                        subtitle = if (state.voice.autoSpeak) "已开启自动朗读" else "关闭，可在消息旁手动朗读",
                        onClick = onVoice,
                    )
                    RowDivider()
                    SettingsRow(
                        icon = QiIcon.Mic,
                        title = "语音识别",
                        subtitle = if (state.voice.asrEngine == com.qiqi.agent.voice.SpeechEngine.OPENAI)
                            "第三方转写 · ${state.voice.activeSpeechProvider.model}" else "系统识别",
                        onClick = onSpeech,
                    )
                    RowDivider()
                    SettingsRow(
                        icon = QiIcon.Gear,
                        title = "通用",
                        subtitle = "上下文 ${state.general.contextMessages} 条 · 步数 ${state.general.maxSteps}",
                        onClick = onGeneral,
                    )
                    RowDivider()
                    SettingsRow(QiIcon.Palette, "外观", onClick = onAppearance)
                }
            }

            item(key = "account") {
                SettingsGroup("账号与使用") {
                    SettingsRow(
                        icon = QiIcon.Cloud,
                        title = "账号资料",
                        subtitle = if (state.cloudAccount == null) "本地身份、云备份与七站供应商"
                        else state.cloudAccount.email,
                        onClick = onAccount,
                    )
                    RowDivider()
                    SettingsRow(
                        icon = QiIcon.Heart,
                        title = "收藏",
                        subtitle = if (state.favorites.isEmpty()) "长按消息即可收藏"
                        else "${state.favorites.size} 条收藏",
                        onClick = onFavorites,
                    )
                    RowDivider()
                    SettingsRow(
                        icon = QiIcon.Upload,
                        title = "备份与恢复",
                        subtitle = "导出/导入会话、Bot 配置、记忆与工作区",
                        onClick = onBackup,
                    )
                    RowDivider()
                    SettingsRow(
                        icon = QiIcon.Cloud,
                        title = "云端同步",
                        subtitle = if (state.cloudAccount == null) "登录云端账号，备份上云与跨设备恢复"
                        else "已登录 ${state.cloudAccount.email}",
                        onClick = onCloudSync,
                    )
                    RowDivider()
                    SettingsRow(
                        icon = QiIcon.Layers,
                        title = "记忆引擎",
                        subtitle = if (state.general.memoryEngine) "对话 / Bot / 群 分层，可查看与删除"
                        else "已关闭",
                        onClick = onMemoryEngine,
                    )
                    RowDivider()
                    SettingsRow(QiIcon.Chart, "统计看板", subtitle = "共 ${state.sessions.size} 个对话", onClick = onStats)
                    RowDivider()
                    SettingsRow(
                        icon = QiIcon.Chat,
                        title = "IM 接入",
                        subtitle = state.im.describe(),
                        onClick = onIm,
                    )
                    RowDivider()
                    SettingsRow(
                        icon = QiIcon.Chat,
                        title = "关于与反馈",
                        subtitle = "版本、诊断信息与说明",
                        onClick = onAbout,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Column(modifier = Modifier.padding(top = 20.dp)) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
        )
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(AppRadius.Medium),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column { content() }
        }
    }
}

@Composable
private fun SettingsRow(
    icon: QiIcon,
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .plainClick(onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            QiIcon(icon, size = 18.dp, color = MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
            subtitle?.let {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = it,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * 设置页顶部的身份卡片。
 *
 * 头像、名字、签名都能改：点头像换本地图片，点卡片其余位置改名字与签名。
 */
@Composable
private fun ProfileCard(profile: AppProfile, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Medium),
        modifier = Modifier.fillMaxWidth().plainClick(onClick),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProfileAvatar(profile, size = 48.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = profile.displayName,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = profile.displaySignature,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun ProfileAvatar(profile: AppProfile, size: androidx.compose.ui.unit.Dp = 52.dp) {
    val bitmap = rememberAvatarBitmap(profile.avatarImage, size)
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = profile.displayName.take(1),
                fontSize = (size.value * 0.38f).sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

/** 改名字与签名；头像在卡片上直接换图，不塞进这个对话框。 */
@Composable
internal fun ProfileDialog(
    profile: AppProfile,
    avatarError: String?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
    onPickAvatar: () -> Unit,
    onClearAvatar: () -> Unit,
) {
    var name by remember { mutableStateOf(profile.name) }
    var signature by remember { mutableStateOf(profile.signature) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑身份", fontSize = 17.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProfileAvatar(profile, 52.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        TextButton(onClick = onPickAvatar) { Text("换头像", fontSize = 13.sp) }
                        if (profile.avatarImage != null) {
                            TextButton(onClick = onClearAvatar) { Text("恢复默认", fontSize = 13.sp) }
                        }
                    }
                }
                if (avatarError != null) {
                    Text(avatarError, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("名字") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = signature,
                    onValueChange = { signature = it },
                    label = { Text("签名") },
                    placeholder = { Text("写一句想显示的话", fontSize = 13.sp) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, signature) }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/** 自检报告：等宽字体逐行显示，方便看出哪一层失败。 */
@Composable
private fun DiagnosisReport(lines: List<String>) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text(
            "自检结果",
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = lines.joinToString("\n"),
            fontSize = 12.sp,
            lineHeight = 18.sp,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.padding(start = 52.dp, end = 16.dp),
    )
}

/** 无波纹点击。 */
@Composable
private fun Modifier.plainClick(onClick: () -> Unit): Modifier = this.rowPress(onClick)
