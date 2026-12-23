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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.data.Bot
import com.qiqi.agent.task.ScheduledTask
import com.qiqi.agent.task.TaskTrigger
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke
import com.qiqi.agent.ui.theme.controlSurface
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val profileTabs = listOf(
    QiIcon.List to "动态",
    QiIcon.Shield to "审批",
    QiIcon.Clock to "定时",
    QiIcon.Mask to "记忆",
)

@Composable
fun BotProfileScreen(
    bot: Bot,
    mood: FaceMood = FaceMood.IDLE,
    // 页签状态由 ViewModel 持有：进子页再返回时这个 Composable 会重建，本地 remember 会丢。
    pane: Int,
    onPane: (Int) -> Unit,
    tasks: List<ScheduledTask>,
    soulUpdatedAt: Long,
    memoryUpdatedAt: Long,
    onClose: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onPickAvatar: () -> Unit,
    onOpenLook: () -> Unit,
    onOpenTasks: () -> Unit,
    onEditSoul: () -> Unit,
    onEditMemory: () -> Unit,
    onManagePermissions: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .imePadding(),
    ) {
        Box(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
            RoundButton(
                icon = QiIcon.Close,
                label = "关闭",
                onClick = onClose,
                modifier = Modifier.align(Alignment.TopStart).padding(start = 16.dp),
            )
            RoundButton(
                icon = QiIcon.Share,
                label = "分享",
                onClick = onShare,
                modifier = Modifier.align(Alignment.TopEnd).padding(end = 16.dp),
            )
            FaceWithPen(
                bot = bot,
                mood = mood,
                onPickAvatar = onPickAvatar,
                onRename = onRename,
                onOpenLook = onOpenLook,
                modifier = Modifier.align(Alignment.TopCenter).padding(horizontal = 72.dp),
            )
        }

        Spacer(Modifier.height(18.dp))
        PaneSwitch(selected = pane, onSelect = onPane)
        Spacer(Modifier.height(20.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(screenScroll("BotProfileScreen.kt:0"))
                .navigationBarsPadding(),
        ) {
            when (pane) {
                0 -> ActivityPane(tasks)
                1 -> ApprovalsPane(onManagePermissions)
                2 -> DailyPane(tasks, onOpenTasks)
                else -> MemoryPane(
                    bot = bot,
                    soulUpdatedAt = soulUpdatedAt,
                    memoryUpdatedAt = memoryUpdatedAt,
                    onRename = onRename,
                    onEditSoul = onEditSoul,
                    onEditMemory = onEditMemory,
                )
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun FaceWithPen(
    bot: Bot,
    mood: FaceMood,
    onPickAvatar: () -> Unit,
    onRename: () -> Unit,
    onOpenLook: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menu by remember { mutableStateOf(false) }

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            BotFace(bot = bot, mood = mood, size = 120.dp)
            Box(modifier = Modifier.align(Alignment.BottomEnd)) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .shadow(2.dp, CircleShape)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable { menu = true },
                    contentAlignment = Alignment.Center,
                ) {
                    QiIcon(QiIcon.Pencil, size = 13.dp, color = MaterialTheme.colorScheme.onSurface)
                }
                DropdownMenu(
                    expanded = menu,
                    onDismissRequest = { menu = false },
                    shape = RoundedCornerShape(AppRadius.Medium),
                    containerColor = MaterialTheme.colorScheme.surface,
                ) {
                    PenItem("更换形象") { menu = false; onPickAvatar() }
                    PenItem("编辑名称") { menu = false; onRename() }
                    PenItem("你自己的视频…") { menu = false; onOpenLook() }
                    PenItem("形象工坊…") { menu = false; onOpenLook() }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = bot.name.ifBlank { "未命名" },
            fontSize = 21.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "online",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PenItem(label: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface) },
        onClick = onClick,
    )
}

@Composable
private fun RoundButton(
    icon: QiIcon,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .controlSurface(corner = 24.dp)
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        QiIcon(icon, size = 20.dp, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun PaneSwitch(selected: Int, onSelect: (Int) -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Medium),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Row(modifier = Modifier.padding(4.dp)) {
            profileTabs.forEachIndexed { index, (icon, label) ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (index == selected) MaterialTheme.colorScheme.surfaceVariant
                            else Color.Transparent,
                        )
                        .clickable { onSelect(index) }
                        .semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    QiIcon(icon, size = 22.dp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

@Composable
private fun ActivityPane(tasks: List<ScheduledTask>) {
    if (tasks.isEmpty()) {
        EmptyNote("今天还没有动态。你提的要求和它做的事会显示在这里。")
        return
    }
    tasks.forEach { task -> ActivityRow(task) }
}

@Composable
private fun ActivityRow(task: ScheduledTask) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier.size(36.dp).clip(CircleShape).background(Color(0xFFE6E3F2)),
            contentAlignment = Alignment.Center,
        ) {
            QiIcon(QiIcon.Sparkle, size = 18.dp, color = Color(0xFF6B5FA5))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = task.name,
                fontSize = 16.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = task.prompt.replace(Regex("\\s+"), " ").trim(),
                fontSize = 14.sp,
                lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = task.lastRun?.let { run ->
                    if (run.ok) "${task.describeTrigger()} · 上次 ${moment(run.startedAt)} 成功"
                    else "${task.describeTrigger()} · 上次失败：${run.message.take(40)}"
                } ?: task.describeTrigger(),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ApprovalsPane(onManagePermissions: () -> Unit) {
    EmptyNote("还没有长期审批。对有风险的操作选择“始终允许”后，会列在这里，随时可以撤回。")
    Spacer(Modifier.height(8.dp))
    ManageCard("管理权限", onManagePermissions)
}

@Composable
private fun DailyPane(tasks: List<ScheduledTask>, onOpenTasks: () -> Unit) {
    val daily = tasks.filter { it.trigger == TaskTrigger.DAILY && it.enabled }
    SectionLabel("每日")
    RoutineRow("写动态", "Daily 08:00 · 下次 ${moment(nextDailyAt(8, 0))}", onOpenTasks)
    daily.forEach { task ->
        val clock = "%02d:%02d".format(task.hour, task.minute)
        RoutineRow(
            title = task.name,
            subtitle = task.nextRunAt()?.let { "Daily $clock · 下次 ${moment(it)}" } ?: "Daily $clock",
            onClick = onOpenTasks,
        )
    }
    Spacer(Modifier.height(8.dp))
    ManageCard("管理每日任务", onOpenTasks)
}

@Composable
private fun MemoryPane(
    bot: Bot,
    soulUpdatedAt: Long,
    memoryUpdatedAt: Long,
    onRename: () -> Unit,
    onEditSoul: () -> Unit,
    onEditMemory: () -> Unit,
) {
    SectionLabel(bot.name.ifBlank { "未命名" })
    Spacer(Modifier.height(4.dp))
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Medium),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).clickable(onClick = onRename),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(50.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            QiIcon(QiIcon.Pencil, size = 18.dp, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.width(8.dp))
            Text(
                text = "编辑",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
    Spacer(Modifier.height(16.dp))
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MemoryCard(
            title = "SOUL",
            date = dateOf(soulUpdatedAt),
            colors = listOf(Color(0xFF7D6BC7), Color(0xFF574494)),
            onClick = onEditSoul,
            modifier = Modifier.weight(1f),
        )
        MemoryCard(
            title = "记忆",
            date = dateOf(memoryUpdatedAt),
            colors = listOf(Color(0xFFB0413E), Color(0xFF7A1F1F)),
            onClick = onEditMemory,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun MemoryCard(
    title: String,
    date: String,
    colors: List<Color>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(132.dp)
            .clip(RoundedCornerShape(AppRadius.Medium))
            .background(Brush.verticalGradient(colors))
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Column {
            Text(
                text = title,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "请谨慎访问",
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.85f),
            )
        }
        if (date.isNotBlank()) {
            Text(
                text = date,
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.align(Alignment.BottomStart),
            )
        }
    }
}

@Composable
private fun RoutineRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFFBEFC7)),
            contentAlignment = Alignment.Center,
        ) {
            QiIcon(QiIcon.Clock, size = 18.dp, color = Color(0xFF9A6B12))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 16.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        QiIcon(QiIcon.ChevronRight, size = 18.dp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f))
    }
}

@Composable
private fun ManageCard(title: String, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Medium),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            QiIcon(QiIcon.ChevronRight, size = 18.dp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f))
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 15.sp,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

@Composable
private fun EmptyNote(text: String) {
    Text(
        text = text,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

private fun moment(ms: Long): String =
    DateTimeFormatter.ofPattern("MM-dd HH:mm").format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

private fun dateOf(ms: Long): String =
    if (ms <= 0L) "" else
        DateTimeFormatter.ofPattern("yyyy-MM-dd").format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

private fun nextDailyAt(hour: Int, minute: Int): Long {
    val zone = ZoneId.systemDefault()
    val now = System.currentTimeMillis()
    var day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    var at = day.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
    if (at <= now) {
        day = day.plusDays(1)
        at = day.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
    }
    return at
}
