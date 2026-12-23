package com.qiqi.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.data.Bot
import com.qiqi.agent.data.BotEvolve
import com.qiqi.agent.data.BotTools
import com.qiqi.agent.persona.Soul
import com.qiqi.agent.skill.Skill
import com.qiqi.agent.voice.EdgeProtocol
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/** Bot 设置总页：截图里的那张列表。 */
@Composable
fun BotSettingsScreen(
    bot: Bot,
    mcpCount: Int,
    skillCount: Int,
    onBack: () -> Unit,
    onBasics: () -> Unit,
    onLook: () -> Unit,
    onEvolve: () -> Unit,
    onEvolveToggle: (Boolean) -> Unit,
    onMemory: () -> Unit,
    onMemoryToggle: (Boolean) -> Unit,
    onSoul: () -> Unit,
    onVoice: () -> Unit,
    onMainSession: () -> Unit,
    onLife: () -> Unit,
    onProactiveToggle: (Boolean) -> Unit,
    onYandereToggle: (Boolean) -> Unit,
    onPetToggle: (Boolean) -> Unit,
    onTools: () -> Unit,
    onMcp: () -> Unit,
    onSkills: () -> Unit,
    onShare: () -> Unit,
) {
    BotPage(title = "Bot 设置", onBack = onBack) {
        BotCard {
            HubRow(icon = QiIcon.Info, title = "基础设置", onClick = onBasics)
            RowDivider()
            HubRow(
                icon = QiIcon.Image,
                title = "形象",
                hint = "更换头像、形象与视频",
                arrow = true,
                onClick = onLook,
            )
            RowDivider()
            HubRow(
                icon = QiIcon.Chat,
                title = "主对话",
                hint = "置顶且固定叫主对话，可在这里换",
                arrow = true,
                onClick = onMainSession,
            )
        }

        BotCard {
            HubRow(
                icon = QiIcon.Sparkle,
                title = "进化",
                switch = bot.evolveEnabled,
                onSwitch = onEvolveToggle,
                onClick = onEvolve,
            )
            RowDivider()
            HubRow(
                icon = QiIcon.Document,
                title = "记忆",
                switch = bot.memoryEnabled,
                onSwitch = onMemoryToggle,
                onClick = onMemory,
            )
            RowDivider()
            HubRow(
                icon = QiIcon.Robot,
                title = "Bot Soul",
                hint = "点击查看完整 Soul",
                onClick = onSoul,
            )
            RowDivider()
            HubRow(
                icon = QiIcon.Speaker,
                title = "语音",
                hint = "允许发语音条",
                arrow = true,
                onClick = onVoice,
            )
        }

        BotCard {
            HubRow(
                icon = QiIcon.Bell,
                title = "生命",
                hint = if (bot.lifeEnabled) "Ta 会在合适的时候主动找你" else "已关闭",
                switch = bot.lifeEnabled,
                onSwitch = onProactiveToggle,
            )
            RowDivider()
            HubRow(
                icon = QiIcon.Clock,
                title = "主动消息",
                hint = "间隔 ${bot.proactiveMinutes} 分钟 · 每天最多 ${bot.proactivePerDay} 次",
                arrow = true,
                onClick = onLife,
            )
            RowDivider()
            HubRow(
                icon = QiIcon.Heart,
                title = "病娇模式",
                hint = "允许 Ta 读使用时长、强制锁屏",
                switch = bot.yandereEnabled,
                onSwitch = onYandereToggle,
            )
            RowDivider()
            HubRow(
                icon = QiIcon.Circle,
                title = "桌宠模式",
                hint = "其他应用上方显示 Ta 的实时形象，可展开聊天",
                switch = bot.petEnabled,
                onSwitch = onPetToggle,
            )
            RowDivider()
            HubRow(
                icon = QiIcon.Gear,
                title = "工具",
                hint = "已启用 ${bot.enabledToolCount} 个",
                onClick = onTools,
            )
            RowDivider()
            HubRow(
                icon = QiIcon.Keyboard,
                title = "MCP 服务器",
                hint = if (bot.useGlobalMcp) "跟随全局 · 已启用 $mcpCount 个" else "已停用",
                onClick = onMcp,
            )
            RowDivider()
            HubRow(
                icon = QiIcon.Document,
                title = "技能",
                hint = if (bot.useGlobalSkills) "已选择 $skillCount 个" else "已停用",
                onClick = onSkills,
            )
        }

        BotCard {
            HubRow(icon = QiIcon.Upload, title = "分享 Bot", arrow = true, onClick = onShare)
        }
    }
}

/** 进化：攒够轮数就自动沉淀人格与记忆。 */
/**
 * 生命：主动消息的节奏。
 *
 * 算法只给两个旋钮：基准间隔与每日上限。剩下的（逐次拉长、24 小时窗口、
 * 你回一句就重置）由 ProactivePlan 管，不需要用户理解。
 */
@Composable
fun BotLifeScreen(
    bot: Bot,
    onBack: () -> Unit,
    onSendToggle: (Boolean) -> Unit,
    onBackgroundToggle: (Boolean) -> Unit,
    onMinutes: (Int) -> Unit,
    onPerDay: (Int) -> Unit,
    onAllDayToggle: (Boolean) -> Unit,
    onTimeAwareToggle: (Boolean) -> Unit,
) {
    BotPage(title = "生命", onBack = onBack) {
        Section("主动消息")
        BotCard {
            HubRow(
                icon = QiIcon.Chat,
                title = "允许 Ta 主动发送消息",
                switch = bot.proactiveEnabled,
                onSwitch = onSendToggle,
            )
            RowDivider()
            HubRow(
                icon = QiIcon.CircleHalf,
                title = "允许在后台时主动发",
                hint = "关掉后只有打开七七时才会开口",
                switch = bot.proactiveBackground,
                onSwitch = onBackgroundToggle,
            )
        }

        Section("节奏")
        BotCard {
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Column {
                    Text("两次主动之间的基准间隔（分钟）", fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    NumberField(
                        value = com.qiqi.agent.data.ProactivePlan.clampMinutes(bot.proactiveMinutes),
                        range = com.qiqi.agent.data.ProactivePlan.MINUTES_MIN..
                            com.qiqi.agent.data.ProactivePlan.MINUTES_MAX,
                        onChange = onMinutes,
                    )
                }
            }
            RowDivider()
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Column {
                    Text("每天最多主动几次", fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    NumberField(
                        value = com.qiqi.agent.data.ProactivePlan.clampPerDay(bot.proactivePerDay),
                        range = com.qiqi.agent.data.ProactivePlan.PER_DAY_MIN..
                            com.qiqi.agent.data.ProactivePlan.PER_DAY_MAX,
                        onChange = onPerDay,
                    )
                }
            }
        }

        Section("额外的主动")
        BotCard {
            HubRow(
                icon = QiIcon.Sparkle,
                title = "全天候主动消息",
                hint = "每天再按角色自己的性子挑一个时间点找你",
                switch = bot.proactiveAllDay,
                onSwitch = onAllDayToggle,
            )
            RowDivider()
            HubRow(
                icon = QiIcon.Clock,
                title = "增强型时间感知",
                hint = "发消息时告诉 Ta 现在几点、你离开多久了",
                switch = bot.proactiveTimeAware,
                onSwitch = onTimeAwareToggle,
            )
        }

        Hint(
            "刚聊完之后最容易收到一条，之后间隔会按 1.3 倍逐次拉长（最多 3 倍）；" +
                "你回一句就重新从最短开始。24 小时内超过次数上限会自动安静下来。",
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun BotEvolveScreen(
    bot: Bot,
    running: Boolean,
    message: String?,
    soul: Soul,
    memoryChars: Int,
    onBack: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onEvery: (Int) -> Unit,
    onHours: (Int) -> Unit,
    onRunNow: () -> Unit,
    onOpenSoul: () -> Unit,
    onOpenMemory: () -> Unit,
) {
    val every = BotEvolve.clampEvery(bot.evolveEvery)
    val hours = BotEvolve.clampHours(bot.evolveHours)
    val done = bot.repliesSinceEvolve.coerceIn(0, every)

    BotPage(title = "进化", onBack = onBack) {
        Section("自动沉淀人格与记忆")
        BotCard {
            HubRow(
                icon = QiIcon.Sparkle,
                title = "启用进化",
                hint = "关闭后暂停自动进化。",
                switch = bot.evolveEnabled,
                onSwitch = onToggle,
            )
        }

        Section("每攒几轮回复检查一次")
        BotCard {
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                NumberField(
                    value = every,
                    range = BotEvolve.EVERY_MIN..BotEvolve.EVERY_MAX,
                    onChange = onEvery,
                )
            }
        }
        Hint("1–50，默认 10。")

        Section("两次检查至少间隔（小时）")
        BotCard {
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                NumberField(
                    value = hours,
                    range = BotEvolve.HOURS_MIN..BotEvolve.HOURS_MAX,
                    onChange = onHours,
                )
            }
        }
        Hint("0–168，0 表示不限。")

        Section("两份文档")
        BotCard {
            HubRow(
                icon = QiIcon.Sparkle,
                title = "人格",
                hint = soul.summary.ifBlank { if (soul.isEmpty) "还没有沉淀" else "已沉淀" },
                arrow = true,
                onClick = onOpenSoul,
            )
            HubRow(
                icon = QiIcon.Document,
                title = "记忆",
                hint = when {
                    !bot.memoryEnabled -> "已关闭"
                    memoryChars == 0 -> "还没有记忆"
                    else -> "$memoryChars 字"
                },
                arrow = true,
                onClick = onOpenMemory,
            )
        }
        Hint("人格记怎么说话，记忆记用户是谁。两份文档分开进化，互不影响。")

        Section("进度")
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(AppRadius.Large),
            border = cardBorderStroke(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("已攒 $done/$every 轮回复", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    if (done > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(done.toFloat() / every.toFloat())
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.onSurface),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    if (bot.lastEvolveAt == 0L) "尚未检查过" else "上次检查：" + formatClock(bot.lastEvolveAt),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "按这个 Bot 所有会话里完成的回复计数",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                Surface(
                    color = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(AppRadius.Medium),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clickable(enabled = !running, onClick = onRunNow),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            if (running) "正在进化…" else "立即进行一次进化",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.surface,
                        )
                    }
                }
                if (message != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        message,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Bot 的记忆：一个 Bot 一个 MEMORY.md。 */
@Composable
fun BotMemoryScreen(
    botName: String,
    content: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
) {
    BotPage(title = "Bot 的记忆", onBack = onBack, fab = onEdit) {
        Hint("记忆可帮助 Bot 记住重要信息以提供更个性化的对话")
        EmptyCard(
            text = if (content.isBlank()) "还没有记忆" else content,
            muted = content.isBlank(),
        )
        if (botName.isNotBlank()) {
            Hint("$botName 的记忆只在和它对话时生效。")
        }
    }
}

/** Bot 的 Soul：人格画像。 */
@Composable
fun BotSoulScreen(
    soul: Soul,
    onBack: () -> Unit,
    onEdit: () -> Unit,
) {
    BotPage(title = "Bot · Soul", onBack = onBack, fab = onEdit) {
        Hint("Soul 是这只 Bot 跟你长期相处沉淀下来的人格画像，会自动从对话里总结。")
        if (soul.isEmpty) {
            EmptyCard(text = "还没有形成 Soul，完成几轮对话后会自动沉淀。", muted = true)
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(AppRadius.Large),
                border = cardBorderStroke(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    if (soul.summary.isNotBlank()) {
                        Text(soul.summary, fontSize = 15.sp)
                        Spacer(Modifier.height(10.dp))
                    }
                    if (soul.tone.isNotBlank()) {
                        Text("说话方式", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(soul.tone, fontSize = 14.sp)
                        Spacer(Modifier.height(10.dp))
                    }
                    if (soul.traits.isNotEmpty()) {
                        Text("特征", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        soul.traits.forEach { Text("· $it", fontSize = 14.sp) }
                        Spacer(Modifier.height(10.dp))
                    }
                    if (soul.updatedAt > 0) {
                        Text(
                            "更新于 " + formatClock(soul.updatedAt),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** 语音：语音条开关与音色。 */
@Composable
fun BotVoiceScreen(
    bot: Bot,
    cloudVoice: Boolean,
    onBack: () -> Unit,
    onVoiceToggle: (Boolean) -> Unit,
    onPickVoice: (String?) -> Unit,
) {
    BotPage(title = "语音", onBack = onBack) {
        Hint("单独音色仅对云端音色生效。当前默认语音是系统 TTS，换成云端语音模型后才能为这个 Bot 选音色。")
        Section("语音条")
        BotCard {
            HubRow(
                icon = QiIcon.Speaker,
                title = "允许发语音条",
                hint = "Bot 可以用自己的音色发语音条",
                switch = bot.voiceEnabled,
                onSwitch = onVoiceToggle,
            )
        }

        Section("音色")
        BotCard {
            VoiceRow(
                title = "跟随默认（当前：${if (cloudVoice) "云端音色" else "系统 TTS"}）",
                selected = bot.voiceId == null,
                onClick = { onPickVoice(null) },
            )
            if (cloudVoice) {
                EdgeProtocol.VOICES.forEach { voice ->
                    RowDivider()
                    VoiceRow(
                        title = voice.label,
                        hint = voice.hint,
                        selected = bot.voiceId == voice.id,
                        onClick = { onPickVoice(voice.id) },
                    )
                }
            }
        }
        if (!cloudVoice) {
            Hint("在「语音播报」设置里把引擎换成云端，这里才会列出可选音色。")
        }
    }
}

/** Bot 可启用的内置工具。 */
@Composable
fun BotToolsScreen(
    bot: Bot,
    deviceReady: Boolean,
    calendarReady: Boolean,
    screenTimeReady: Boolean,
    onBack: () -> Unit,
    onOpenUsageAccess: () -> Unit,
    onToggle: (String, Boolean) -> Unit,
) {
    BotPage(title = "内置工具", onBack = onBack) {
        BotCard {
            BotTools.ALL.forEachIndexed { index, entry ->
                if (index > 0) RowDivider()
                val ready = when (entry.id) {
                    BotTools.CALENDAR -> calendarReady
                    BotTools.DEVICE -> deviceReady
                    BotTools.SCREEN_TIME -> screenTimeReady
                    else -> true
                }
                HubRow(
                    icon = toolIcon(entry.id),
                    title = entry.name,
                    hint = if (!ready) entry.hint else null,
                    switch = bot.toolEnabled(entry.id) && ready,
                    onSwitch = if (ready) ({ on -> onToggle(entry.id, on) }) else null,
                    dimmed = !ready,
                    onClick = if (entry.id == BotTools.SCREEN_TIME && !ready) onOpenUsageAccess else null,
                )
            }
        }
    }
}

/** 每个内置工具在列表里的图标。 */
private fun toolIcon(id: String): QiIcon = when (id) {
    BotTools.WEB_SEARCH -> QiIcon.Search
    BotTools.WEB_FETCH -> QiIcon.Cloud
    BotTools.READ_FILE -> QiIcon.Document
    BotTools.WRITE_FILE -> QiIcon.Upload
    BotTools.EDIT_FILE -> QiIcon.Pencil
    BotTools.GREP -> QiIcon.Search
    BotTools.LIST_DIR -> QiIcon.Folder
    BotTools.SHELL -> QiIcon.Terminal
    BotTools.BROWSER -> QiIcon.Browser
    BotTools.SCHEDULE -> QiIcon.Clock
    BotTools.CALENDAR -> QiIcon.Clock
    BotTools.SCREEN_TIME -> QiIcon.Chart
    BotTools.DEVICE -> QiIcon.Robot
    else -> QiIcon.Gear
}

/** MCP：跟随全局开关。 */
@Composable
fun BotMcpScreen(
    bot: Bot,
    mcpCount: Int,
    onBack: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    BotPage(title = "MCP 服务器", onBack = onBack) {
        BotCard {
            HubRow(
                icon = null,
                title = "使用全局 MCP",
                hint = "使用 MCP 设置里已启用的全部服务器，之后新启用的也会自动可用",
                switch = bot.useGlobalMcp,
                onSwitch = onToggle,
            )
        }
        Hint(
            if (mcpCount == 0) {
                "MCP 设置里还没有已启用的服务器"
            } else {
                "MCP 设置里已启用 $mcpCount 个服务器"
            }
        )
    }
}

/** 技能：跟随全局开关 + 全局技能清单。 */
@Composable
fun BotSkillsScreen(
    bot: Bot,
    skills: List<Skill>,
    onBack: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    BotPage(title = "技能", onBack = onBack) {
        BotCard {
            HubRow(
                icon = null,
                title = "使用全局技能",
                hint = "使用技能管理里已启用的全部技能，之后新增的也会自动可用",
                switch = bot.useGlobalSkills,
                onSwitch = onToggle,
            )
        }
        if (skills.isEmpty()) {
            Hint("技能管理里还没有技能。")
        } else {
            BotCard {
                skills.forEachIndexed { index, skill ->
                    if (index > 0) RowDivider()
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(skill.name, fontSize = 15.sp)
                        if (skill.description.isNotBlank()) {
                            Spacer(Modifier.height(3.dp))
                            Text(
                                skill.description,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 记忆 / Soul 的编辑对话框。 */
@Composable
fun BotMemoryDialog(
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑记忆", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(AppRadius.Small))
                    .padding(12.dp),
            ) {
                if (text.isEmpty()) {
                    Text("记点什么，下次对话会带上", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    textStyle = TextStyle(
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
fun BotSoulDialog(
    initial: Soul,
    onDismiss: () -> Unit,
    onSave: (Soul) -> Unit,
) {
    var summary by remember { mutableStateOf(initial.summary) }
    var tone by remember { mutableStateOf(initial.tone) }
    var traits by remember { mutableStateOf(initial.traits.joinToString("\n")) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑 Soul", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(modifier = Modifier.verticalScroll(screenScroll("BotSettingsScreen.kt:0"))) {
                Label("概括")
                Field(summary, { summary = it }, "一句话概括这个 Bot 的性格")
                Spacer(Modifier.height(10.dp))
                Label("说话方式")
                Field(tone, { tone = it }, "例如：简短直接、偶尔开玩笑")
                Spacer(Modifier.height(10.dp))
                Label("特征（每行一条）")
                Field(
                    traits,
                    { traits = it },
                    "例如：先给结论\n喜欢用短句",
                    singleLine = false,
                    minHeight = 96.dp,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        initial.copy(
                            summary = summary.trim(),
                            tone = tone.trim(),
                            traits = traits.lines().map { it.trim() }.filter { it.isNotBlank() },
                            updatedAt = System.currentTimeMillis(),
                        )
                    )
                }
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

// ---------- 公共小件 ----------

@Composable
private fun BotPage(
    title: String,
    onBack: () -> Unit,
    fab: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .imePadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            BotHubPageHeader(title = title, onBack = onBack)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(screenScroll("BotSettingsScreen.kt:1"))
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }
        if (fab != null) {
            Surface(
                color = MaterialTheme.colorScheme.onSurface,
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(20.dp)
                    .size(56.dp)
                    .clickable(onClick = fab),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    QiIcon(QiIcon.Pencil, size = 22.dp, color = MaterialTheme.colorScheme.surface)
                }
            }
        }
    }
}

@Composable
private fun BotCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Large),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(content = content)
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 56.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
private fun HubRow(
    icon: QiIcon?,
    title: String,
    hint: String? = null,
    switch: Boolean? = null,
    onSwitch: ((Boolean) -> Unit)? = null,
    arrow: Boolean = false,
    dimmed: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                QiIcon(icon, size = 18.dp, color = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 15.sp,
                color = if (dimmed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            if (!hint.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    hint,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (switch != null) {
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = switch,
                onCheckedChange = onSwitch,
                enabled = onSwitch != null,
            )
        } else if (arrow) {
            QiIcon(QiIcon.ChevronRight, size = 20.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun VoiceRow(
    title: String, hint: String? = null, selected: Boolean, onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp)
            if (!hint.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(hint, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(
            if (selected) "✓" else "",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun EmptyCard(text: String, muted: Boolean) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Large),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            QiIcon(QiIcon.Info, size = 14.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Text(
                text,
                fontSize = 14.sp,
                lineHeight = 21.sp,
                color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title,
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp),
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun NumberField(
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(AppRadius.Small))
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = text,
            onValueChange = { raw ->
                val digits = raw.filter { it.isDigit() }.take(3)
                text = digits
                digits.toIntOrNull()?.let { onChange(it.coerceIn(range.first, range.last)) }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = TextStyle(fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 2.dp, bottom = 4.dp),
    )
}

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    singleLine: Boolean = true,
    minHeight: androidx.compose.ui.unit.Dp = 0.dp,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(AppRadius.Small))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (value.isEmpty()) {
            Text(placeholder, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = singleLine,
            textStyle = TextStyle(
                fontSize = 13.sp,
                lineHeight = 20.sp,
                color = MaterialTheme.colorScheme.onSurface,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
