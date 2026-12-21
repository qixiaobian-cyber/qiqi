package com.qiqi.agent.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke
import com.qiqi.agent.data.Bot
import com.qiqi.agent.data.BotPrompt
import com.qiqi.agent.provider.ProviderCatalogState

/** Bots 列表：搜索、选中、新建。 */
@Composable
fun BotsScreen(
    bots: List<Bot>,
    activeId: String?,
    query: String,
    onQueryChange: (String) -> Unit,
    onOpen: (String) -> Unit,
    onNew: () -> Unit,
    onBack: () -> Unit,
) {
    val shown = if (query.isBlank()) {
        bots
    } else {
        bots.filter { it.name.contains(query.trim(), ignoreCase = true) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .imePadding(),
    ) {
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = CircleShape,
                modifier = Modifier.size(48.dp).clickable(onClick = onBack),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    QiIcon(QiIcon.Back, size = 20.dp)
                }
            }
            Text(
                "Bots", fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.Center),
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        ) {
            if (shown.isNotEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(AppRadius.Large),
                        border = cardBorderStroke(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column {
                            shown.forEachIndexed { index, bot ->
                                if (index > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 68.dp),
                                        thickness = 0.5.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                    )
                                }
                                BotRow(
                                    bot = bot,
                                    active = bot.id == activeId,
                                    onClick = { onOpen(bot.id) },
                                )
                            }
                        }
                    }
                }
            }

            if (bots.isEmpty()) {
                item {
                    EmptyState(
                        icon = QiIcon.Robot,
                        title = "还没有 Bot",
                        hint = "点下面的 + 创建一个，它会带着自己的人格和模型跟你对话。",
                    )
                }
            } else if (shown.isEmpty()) {
                item {
                    Text(
                        "没有名称包含「${query.trim()}」的 Bot。",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 16.dp),
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = CircleShape,
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QiIcon(QiIcon.Search, size = 14.dp)
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                "搜索 Bot 名称",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = TextStyle(
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = CircleShape,
                modifier = Modifier.size(48.dp).clickable(onClick = onNew),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("+", fontSize = 22.sp)
                }
            }
        }
    }
}

@Composable
private fun BotRow(bot: Bot, active: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(56.dp),
            contentAlignment = Alignment.Center,
        ) {
            BotAvatar(bot, 56.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                bot.name.ifBlank { "未命名" },
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                bot.signature,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (active) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
            )
        }
    }
}

/** Bot 基础设置：名称、简介、模型、提示词、采样参数。 */
@Composable
fun BotEditorScreen(
    draft: Bot,
    providers: ProviderCatalogState,
    active: Boolean,
    avatarError: String?,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onActivate: () -> Unit,
    onName: (String) -> Unit,
    onIntro: (String) -> Unit,
    onAvatar: (String) -> Unit,
    onPickImage: () -> Unit,
    onClearImage: () -> Unit,
    onPrompt: (String) -> Unit,
    onModel: (String?, String?) -> Unit,
    onTemperature: (Double?) -> Unit,
    onTopP: (Double?) -> Unit,
    onInsertVariable: (String) -> Unit,
    onResetPrompt: () -> Unit,
) {
    var pickingModel by remember { mutableStateOf(false) }
    var confirmingDelete by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .imePadding(),
    ) {
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = CircleShape,
                modifier = Modifier.size(48.dp).clickable(onClick = onBack),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    QiIcon(QiIcon.Back, size = 20.dp)
                }
            }
            Text(
                "基础设置", fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.Center),
            )
            TextButton(
                onClick = onSave,
                enabled = draft.name.isNotBlank(),
                modifier = Modifier.align(Alignment.CenterEnd),
            ) {
                Text("保存", fontSize = 15.sp)
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BotAvatar(draft, 100.dp)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onPickImage) { Text("从相册选择", fontSize = 13.sp) }
                        if (draft.avatarImage != null) {
                            TextButton(onClick = onClearImage) { Text("移除图片", fontSize = 13.sp) }
                        }
                    }
                    if (avatarError != null) {
                        Text(
                            avatarError,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 24.dp),
                        )
                    }
                    // 没图的时候才需要挑 emoji；有图时图片就是头像
                    if (draft.avatarImage == null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Bot.AVATARS.forEach { emoji ->
                                val selected = draft.avatar == emoji
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.primaryContainer
                                            else MaterialTheme.colorScheme.surface,
                                            CircleShape,
                                        )
                                        .clickable { onAvatar(emoji) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(emoji, fontSize = 17.sp)
                                }
                            }
                        }
                    }
                }
            }

            item {
                Column {
                    Label("Bot 名称")
                    Field(
                        value = draft.name,
                        onChange = onName,
                        placeholder = "比如 苏婉",
                    )
                }
            }

            item {
                Column {
                    Label("简介")
                    Field(
                        value = draft.intro,
                        onChange = onIntro,
                        placeholder = "这个 bot 擅长什么",
                        singleLine = false,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "写给别的 bot 看的一句话，会出现在它们的 Bot 目录里，比如「工作区运维：日志、进程、磁盘」。",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            item {
                Column {
                    Label("默认模型")
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(AppRadius.Medium),
                        border = cardBorderStroke(),
                        modifier = Modifier.fillMaxWidth().clickable { pickingModel = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                botModelLabel(draft, providers),
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            QiIcon(QiIcon.ChevronRight, size = 16.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            item {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "模板变量（点击插入）", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onResetPrompt) {
                            Text("恢复默认提示词", fontSize = 12.sp)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BotPrompt.VARIABLES.forEach { variable ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = CircleShape,
                                modifier = Modifier.clickable { onInsertVariable(variable) },
                            ) {
                                Text(
                                    variable,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }
            }

            item {
                Column {
                    Label("系统提示词")
                    Field(
                        value = draft.systemPrompt,
                        onChange = onPrompt,
                        placeholder = "这个 bot 是谁、怎么做事",
                        singleLine = false,
                        minHeight = 220.dp,
                    )
                }
            }

            item {
                SampleRow(
                    title = "温度",
                    enabled = draft.temperature != null,
                    value = (draft.temperature ?: 0.7).toFloat(),
                    range = 0f..2f,
                    onToggle = { on -> onTemperature(if (on) 0.7 else null) },
                    onChange = { onTemperature(it.toDouble()) },
                )
            }

            item {
                SampleRow(
                    title = "Top P",
                    enabled = draft.topP != null,
                    value = (draft.topP ?: 0.9).toFloat(),
                    range = 0f..1f,
                    onToggle = { on -> onTopP(if (on) 0.9 else null) },
                    onChange = { onTopP(it.toDouble()) },
                )
            }

            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(AppRadius.Medium),
                    border = cardBorderStroke(),
                    modifier = Modifier.fillMaxWidth().clickable(enabled = !active, onClick = onActivate),
                ) {
                    Text(
                        if (active) "当前正在使用这个 Bot" else "设为当前 Bot",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (active) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                }
            }

            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(AppRadius.Medium),
                    border = cardBorderStroke(),
                    modifier = Modifier.fillMaxWidth().clickable { confirmingDelete = true },
                ) {
                    Text(
                        "删除这个 Bot",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (pickingModel) {
        BotModelDialog(
            providers = providers,
            current = draft,
            onPick = { providerId, model ->
                onModel(providerId, model)
                pickingModel = false
            },
            onDismiss = { pickingModel = false },
        )
    }

    if (confirmingDelete) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text("删除 ${draft.name.ifBlank { "这个 Bot" }}？") },
            text = { Text("删除后不能恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmingDelete = false
                    onDelete()
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { confirmingDelete = false }) { Text("取消") }
            },
        )
    }
}

/** Bot 头像：有图用图，没图用 emoji。 */
@Composable
fun BotAvatar(bot: Bot, size: androidx.compose.ui.unit.Dp) {
    val path = bot.avatarImage
    // 换图时路径不变，文件时间也得当缓存键，否则会一直显示旧图
    val stamp = path?.let { java.io.File(it).lastModified() } ?: 0L
    val bitmap = remember(path, stamp) {
        if (path == null) return@remember null
        runCatching {
            android.graphics.BitmapFactory.decodeFile(path)?.asImageBitmap()
        }.getOrNull()
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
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
            Text(bot.avatar, fontSize = (size.value * 0.5f).sp)
        }
    }
}

@Composable
private fun BotModelDialog(
    providers: ProviderCatalogState,
    current: Bot,
    onPick: (String?, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val profiles = providers.profiles.filter { it.modelProfiles.isNotEmpty() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("默认模型", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(null, null) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("跟随聊天模型", fontSize = 14.sp, modifier = Modifier.weight(1f))
                        if (current.providerId == null || current.model == null) {
                            QiIcon(QiIcon.Check, size = 13.dp, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                profiles.forEach { profile ->
                    item {
                        Text(
                            profile.name, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                        )
                    }
                    items(profile.modelProfiles, key = { "${profile.id}/${it.name}" }) { model ->
                        val selected = current.providerId == profile.id && current.model == model.name
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(profile.id, model.name) }
                                .padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                model.name,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (selected) {
                                QiIcon(QiIcon.Check, size = 13.dp, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }, confirmButton = {}, dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/** 温度 / Top P 一行：开关控制是否覆盖模型默认值。 */
@Composable
private fun SampleRow(
    title: String, enabled: Boolean, value: Float, range: ClosedFloatingPointRange<Float>, onToggle: (Boolean) -> Unit, onChange: (Float) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(AppRadius.Medium), modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, fontSize = 15.sp)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (enabled) "%.1f".format(value) else "使用模型默认值",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = enabled, onCheckedChange = onToggle)
            }
            if (enabled) {
                Slider(
                    value = value,
                    onValueChange = onChange,
                    valueRange = range,
                    steps = 19,
                )
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
    )
}

@Composable
private fun Field(
    value: String, onChange: (String) -> Unit,
    placeholder: String,
    singleLine: Boolean = true,
    minHeight: androidx.compose.ui.unit.Dp = 0.dp,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(AppRadius.Medium))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        if (value.isEmpty()) {
            Text(placeholder, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = singleLine,
            textStyle = TextStyle(
                fontSize = 14.sp,
                lineHeight = 21.sp,
                color = MaterialTheme.colorScheme.onSurface,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun botModelLabel(bot: Bot, providers: ProviderCatalogState): String {
    val providerId = bot.providerId ?: return "跟随聊天模型"
    val model = bot.model ?: return "跟随聊天模型"
    val provider = providers.profiles.firstOrNull { it.id == providerId } ?: return "供应商已删除"
    return "${provider.name} / $model"
}
