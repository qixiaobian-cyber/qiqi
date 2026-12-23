package com.qiqi.agent.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.task.ScheduledTask
import com.qiqi.agent.task.TaskEvent
import com.qiqi.agent.task.TaskRun
import com.qiqi.agent.task.TaskTrigger
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/**
 * 定时任务。列表 → 编辑 → 活动 三层，结构与 BotHub 对齐。
 */
@Composable
fun TaskScreen(
    tasks: List<ScheduledTask>,
    onBack: () -> Unit,
    onSave: (ScheduledTask) -> Unit,
    onDelete: (String) -> Unit,
    onRunNow: (String) -> Unit,
    currentSessionId: String? = null,
    onOpenBackground: () -> Unit = {},
    onRestoreSchedule: () -> Unit = {},
    draft: TaskEditorDraft? = null,
    onDraft: (TaskEditorDraft?) -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var backgroundStatus by remember { mutableStateOf(com.qiqi.agent.data.BackgroundProbe.detect(context)) }
    androidx.compose.runtime.DisposableEffect(lifecycleOwner, context, onRestoreSchedule) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                backgroundStatus = com.qiqi.agent.data.BackgroundProbe.detect(context)
                onRestoreSchedule()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var editingId by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var activityId by remember { mutableStateOf<String?>(null) }

    // 存 id 而不是任务对象：跑完一次后 state 里的任务会换新，这里跟着换
    val editingTask = editingId?.let { id -> tasks.firstOrNull { it.id == id } }
    val activityTask = activityId?.let { id -> tasks.firstOrNull { it.id == id } }

    when {
        creating -> TaskEditor(
            initial = null,
            currentSessionId = currentSessionId,
            backgroundStatus = backgroundStatus,
            onOpenBackground = onOpenBackground,
            onCancel = { creating = false },
            onSave = { onSave(it); creating = false },
            onDelete = null,
            onRunNow = null,
            draft = draft,
            onDraft = onDraft,
        )

        // 活动页要排在编辑页前面：进活动时 editingId 不清，编辑分支会一直把它挡住
        activityTask != null -> TaskActivity(
            task = activityTask,
            onBack = { activityId = null },
        )

        editingTask != null -> TaskEditor(
            initial = editingTask,
            currentSessionId = currentSessionId,
            backgroundStatus = backgroundStatus,
            onOpenBackground = onOpenBackground,
            onCancel = { editingId = null },
            onSave = { onSave(it); editingId = null },
            onDelete = {
                onDelete(editingTask.id)
                editingId = null
            },
            onRunNow = { onRunNow(editingTask.id) },
            onActivity = { activityId = editingTask.id },
            draft = draft,
            onDraft = onDraft,
        )

        else -> TaskList(
            tasks = tasks,
            backgroundStatus = backgroundStatus,
            onOpenBackground = onOpenBackground,
            onBack = onBack,
            onCreate = { creating = true },
            onOpen = { editingId = it.id },
            onToggle = { task, enabled -> onSave(task.copy(enabled = enabled)) },
        )
    }
}

@Composable
private fun ReminderStatusCard(
    status: com.qiqi.agent.data.BackgroundStatus,
    onOpenBackground: () -> Unit,
) {
    if (status.allReady) return
    val notes = buildList {
        if (!status.notifications) add("通知未开启，到点后不会弹出提醒")
        if (!status.exactAlarms) add("精确闹钟未开启，提醒可能延后")
        if (!status.batteryUnrestricted) add("电池优化仍开启，部分设备可能延迟后台任务")
    }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Large),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("提醒权限待检查", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    notes.joinToString("；"),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onOpenBackground) { Text("去设置") }
        }
    }
}

@Composable
private fun TaskList(
    tasks: List<ScheduledTask>,
    backgroundStatus: com.qiqi.agent.data.BackgroundStatus,
    onOpenBackground: () -> Unit,
    onBack: () -> Unit,
    onCreate: () -> Unit,
    onOpen: (ScheduledTask) -> Unit,
    onToggle: (ScheduledTask, Boolean) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        PageBar(title = "定时任务", onBack = onBack, action = "＋" to onCreate)

        ReminderStatusCard(backgroundStatus, onOpenBackground)

        if (tasks.isEmpty()) {
            EmptyState(
                icon = QiIcon.Clock,
                title = "还没有定时任务",
                hint = "直接跟七七说「三分钟后提醒我喝水」也能建，不用来这里手动加。",
                modifier = Modifier.weight(1f),
            )
        } else {
            LazyColumn(
                state = screenListScroll("tasks"),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(tasks, key = { it.id }) { task ->
                    TaskRow(
                        task = task,
                        onClick = { onOpen(task) },
                        onToggle = { onToggle(task, it) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskRow(task: ScheduledTask, onClick: () -> Unit, onToggle: (Boolean) -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Large),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                QiIcon(QiIcon.Clock, size = 13.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Text(
                    task.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = task.enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = MaterialTheme.colorScheme.primary,
                    ),
                )
            }

            Spacer(Modifier.height(6.dp))
            Text(
                task.prompt.replace(Regex("\\s+"), " ").trim(),
                fontSize = 13.sp,
                maxLines = 1,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(8.dp))
            val next = task.nextRunAt()
            Text(
                buildString {
                    append(task.describeTrigger())
                    when {
                        task.trigger == TaskTrigger.EVENT -> Unit
                        next != null -> append(" · 下次 ${task.formatMoment(next)}")
                        else -> append(" · 已结束")
                    }
                },
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(
                task.describeDelivery(),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            task.lastRun?.let { run ->
                Spacer(Modifier.height(3.dp))
                Text(
                    text = if (run.ok) {
                        "上次 ${task.formatMoment(run.startedAt)} 成功"
                    } else {
                        "上次 ${task.formatMoment(run.startedAt)} 失败：${run.message.take(50)}"
                    },
                    fontSize = 12.sp,
                    color = if (run.ok) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun TaskEditor(
    initial: ScheduledTask?,
    currentSessionId: String?,
    backgroundStatus: com.qiqi.agent.data.BackgroundStatus,
    onOpenBackground: () -> Unit,
    onCancel: () -> Unit,
    onSave: (ScheduledTask) -> Unit,
    onDelete: (() -> Unit)?,
    onRunNow: (() -> Unit)?,
    onActivity: (() -> Unit)? = null,
    draft: TaskEditorDraft? = null,
    onDraft: (TaskEditorDraft?) -> Unit = {},
) {
    // 草稿按任务 id 归属，id 对不上就当成没有草稿，避免新建/换任务时串内容
    val draftId = initial?.id
    val restored = draft?.takeIf { it.id == draftId }
    var name by remember(draftId) { mutableStateOf(restored?.name ?: initial?.name ?: "") }
    var prompt by remember(draftId) { mutableStateOf(restored?.prompt ?: initial?.prompt ?: "") }
    var enabled by remember(draftId) { mutableStateOf(restored?.enabled ?: initial?.enabled ?: true) }
    var trigger by remember(draftId) { mutableStateOf(restored?.trigger ?: initial?.trigger ?: TaskTrigger.DAILY) }
    var event by remember(draftId) { mutableStateOf(restored?.event ?: initial?.event ?: TaskEvent.BOOT) }
    var zone by remember(draftId) {
        mutableStateOf(restored?.timeZone?.ifBlank { null } ?: initial?.timeZone?.ifBlank { null } ?: ZoneId.systemDefault().id)
    }
    var hour by remember(draftId) { mutableStateOf(restored?.hour ?: (initial?.hour ?: 8).toString()) }
    var minute by remember(draftId) { mutableStateOf(restored?.minute ?: (initial?.minute ?: 0).toString().padStart(2, '0')) }
    var interval by remember(draftId) { mutableStateOf(restored?.interval ?: (initial?.intervalMinutes ?: 60).toString()) }
    var delay by remember(draftId) { mutableStateOf(restored?.delay ?: "3") }
    var newSession by remember(draftId) { mutableStateOf(restored?.newSession ?: initial?.createSession ?: false) }
    var notice by remember(draftId) { mutableStateOf(restored?.notice ?: initial?.notice ?: "") }
    var noticeTitle by remember(draftId) { mutableStateOf(restored?.noticeTitle ?: initial?.noticeTitle ?: "") }
    var cloudRelay by remember(draftId) { mutableStateOf(restored?.cloudRelay ?: initial?.cloudRelay ?: true) }
    var targetSessionId by remember(draftId) {
        mutableStateOf(if (restored != null) restored.sessionId else initial?.sessionId)
    }
    val scrollState = screenScroll("TaskScreen.kt:0", restored?.scroll ?: 0)
    fun syncDraft() = onDraft(
        TaskEditorDraft(
            draftId, name, prompt, enabled, trigger, event, zone, hour, minute,
            interval, delay, newSession, targetSessionId, notice, noticeTitle, cloudRelay,
            scrollState.value,
        ),
    )
    LaunchedEffect(scrollState, draftId) {
        snapshotFlow { scrollState.value }.collect { syncDraft() }
    }

    val hourValue = hour.toIntOrNull() ?: -1
    val minuteValue = minute.toIntOrNull() ?: -1
    val intervalValue = interval.toIntOrNull() ?: 0
    val delayValue = delay.toIntOrNull() ?: 0
    val valid = name.isNotBlank() && prompt.isNotBlank() && when (trigger) {
        TaskTrigger.DAILY -> hourValue in 0..23 && minuteValue in 0..59
        TaskTrigger.INTERVAL -> intervalValue >= 15
        TaskTrigger.ONCE -> delayValue > 0
        TaskTrigger.EVENT -> true
    }

    // 用当前编辑中的值算未来执行预览，改一次就能立刻看到结果
    val previewTask = (initial ?: ScheduledTask(
        id = UUID.randomUUID().toString(),
        name = name,
        prompt = prompt,
    )).copy(
        name = name.ifBlank { "未命名" },
        prompt = prompt,
        trigger = trigger,
        event = event,
        hour = hourValue.coerceIn(0, 23),
        minute = minuteValue.coerceIn(0, 59),
        intervalMinutes = intervalValue.coerceAtLeast(15),
        timeZone = zone,
        runAt = System.currentTimeMillis() + delayValue.coerceAtLeast(0) * 60_000L,
    )
    val preview = previewTask.nextRuns(count = 5)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        PageBar(
            title = initial?.name ?: "新建定时任务",
            onBack = {
                syncDraft()
                onCancel()
            },
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ReminderStatusCard(backgroundStatus, onOpenBackground)

            Card {
                FieldLabel("任务名称")
                BasicField(
                    name,
                    {
                        name = it
                        syncDraft()
                    },
                    placeholder = "例如 早安与今日天气",
                )
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("启用", fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Switch(
                        checked = enabled,
                        onCheckedChange = { enabled = it; syncDraft() },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                }
            }

            Card {
                FieldLabel("调度类型")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("一次性", trigger == TaskTrigger.ONCE) { trigger = TaskTrigger.ONCE; syncDraft() }
                    Chip("每天", trigger == TaskTrigger.DAILY) { trigger = TaskTrigger.DAILY; syncDraft() }
                    Chip("按间隔", trigger == TaskTrigger.INTERVAL) { trigger = TaskTrigger.INTERVAL; syncDraft() }
                    Chip("事件", trigger == TaskTrigger.EVENT) { trigger = TaskTrigger.EVENT; syncDraft() }
                }

                Spacer(Modifier.height(14.dp))
                if (trigger != TaskTrigger.EVENT) {
                    FieldLabel("时区")
                    BasicField(zone, { zone = it; syncDraft() }, placeholder = "Asia/Shanghai")
                    Spacer(Modifier.height(14.dp))
                }
                when (trigger) {
                    TaskTrigger.DAILY -> {
                        FieldLabel("时间（HH:mm）")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BasicField(
                                hour,
                                { hour = it.filter(Char::isDigit).take(2); syncDraft() },
                                placeholder = "08",
                                modifier = Modifier.weight(1f),
                            )
                            BasicField(
                                minute,
                                { minute = it.filter(Char::isDigit).take(2); syncDraft() },
                                placeholder = "00",
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    TaskTrigger.INTERVAL -> {
                        FieldLabel("间隔（分钟，至少 15）")
                        BasicField(
                            interval,
                            { interval = it.filter(Char::isDigit).take(4); syncDraft() },
                            placeholder = "60",
                        )
                    }

                    TaskTrigger.ONCE -> {
                        FieldLabel("多少分钟后")
                        BasicField(
                            delay,
                            { delay = it.filter(Char::isDigit).take(5); syncDraft() },
                            placeholder = "3",
                        )
                    }

                    TaskTrigger.EVENT -> {
                        FieldLabel("触发事件")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TaskEvent.entries.forEach { candidate ->
                                Chip(candidate.label, event == candidate) { event = candidate; syncDraft() }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "只支持能在后台稳定收到的系统事件：开机完成、插拔电源、电量低。",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                FieldLabel("未来执行预览")
                if (trigger == TaskTrigger.EVENT) {
                    Text(
                        "事件触发：${event.label}，没有固定时刻",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (preview.isEmpty()) {
                    Text(
                        "这个配置不会再触发",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    preview.forEach { ms ->
                        Text(
                            previewTask.formatFull(ms),
                            fontSize = 12.sp,
                            lineHeight = 20.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Card {
                FieldLabel("投递目标")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("仅通知", !newSession && targetSessionId == null) {
                        newSession = false
                        targetSessionId = null
                        syncDraft()
                    }
                    if (currentSessionId != null || initial?.sessionId != null) {
                        Chip("当前对话", !newSession && targetSessionId != null) {
                            newSession = false
                            targetSessionId = currentSessionId ?: initial?.sessionId
                            syncDraft()
                        }
                    }
                    Chip("每次新建", newSession) {
                        newSession = true
                        targetSessionId = null
                        syncDraft()
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    when {
                        newSession -> "每次执行都会新建一个对话，标题用任务名"
                        targetSessionId != null -> "结果追加到当前对话"
                        else -> "到点先推送提醒，不创建对话；运行结果保存在任务活动里"
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Card {
                FieldLabel("通知文案")
                BasicField(
                    notice,
                    {
                        notice = it
                        syncDraft()
                    },
                    placeholder = "到点直接弹出的那句话，例如「今天多云转晴，记得带伞」",
                    minLines = 3,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "到点就把这句话弹成系统通知，不会再叫一次模型。留空则用下面的提示词。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("交给服务器代发", fontSize = 14.sp)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "手机关机、重装或系统清掉闹钟时，开机后补发漏掉的提醒",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = cloudRelay,
                        onCheckedChange = { cloudRelay = it; syncDraft() },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                }
            }

            Card {
                FieldLabel("提示词")
                BasicField(
                    prompt,
                    {
                        prompt = it
                        syncDraft()
                    },
                    placeholder = "到点后发给七七的完整指令",
                    minLines = 5,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "执行时看不到当前对话，要写成能独立看懂的一句话。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (initial != null) {
                Card {
                    ActionRow("◷", "立即运行", "立刻执行一次并刷新状态") { onRunNow?.invoke() }
                    Divider()
                    ActionRow("▤", "活动", "查看每次运行的状态与输出") {
                        syncDraft()
                        onActivity?.invoke()
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            PrimaryButton(
                text = "保存",
                enabled = valid,
                onClick = {
                    val base = initial ?: ScheduledTask(
                        id = UUID.randomUUID().toString(),
                        name = name.trim(),
                        prompt = prompt.trim(),
                    )
                    onSave(
                        base.copy(
                            name = name.trim(),
                            prompt = prompt.trim(),
                            enabled = enabled,
                            trigger = trigger,
                            timeZone = zone.trim(),
                            hour = hourValue.coerceIn(0, 23),
                            minute = minuteValue.coerceIn(0, 59),
                            intervalMinutes = intervalValue.coerceAtLeast(15),
                            runAt = System.currentTimeMillis() + delayValue.coerceAtLeast(1) * 60_000L,
                            sessionId = if (newSession) null else targetSessionId,
                            createSession = newSession,
                            notice = notice.trim(),
                            noticeTitle = noticeTitle.trim(),
                            cloudRelay = cloudRelay,
                        ),
                    )
                    onDraft(null)
                },
            )

            if (onDelete != null) {
                TextButton(
                    onClick = {
                        onDraft(null)
                        onDelete()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("删除任务", fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun TaskActivity(task: ScheduledTask, onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        PageBar(title = "活动 · ${task.name}", onBack = onBack)

        if (task.runs.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "还没有运行记录",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                state = screenListScroll("task-runs:${task.id}"),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(task.runs.reversed(), key = { it.startedAt }) { run ->
                    RunRow(task, run)
                }
            }
        }
    }
}

@Composable
private fun RunRow(task: ScheduledTask, run: TaskRun) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Medium),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    task.formatFull(run.startedAt),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    if (run.ok) "成功" else "失败",
                    fontSize = 12.sp,
                    color = if (run.ok) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                run.output.ifBlank { run.message }.ifBlank { "没有产出" },
                fontSize = 12.sp,
                lineHeight = 18.sp,
                maxLines = 6,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "耗时 ${run.durationMs / 1000} 秒",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PageBar(title: String, onBack: () -> Unit, action: Pair<String, () -> Unit>? = null) {
    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(50),
            modifier = Modifier.size(38.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    "←",
                    fontSize = 17.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.clickable(onClick = onBack),
                )
            }
        }
        Text(
            title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.align(Alignment.Center),
        )
        action?.let { (label, onClick) ->
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(50),
                modifier = Modifier.align(Alignment.CenterEnd).size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        label,
                        fontSize = 17.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.clickable(onClick = onClick),
                    )
                }
            }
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
private fun FieldLabel(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 6.dp),
    )
}

@Composable
private fun BasicField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String = "",
    modifier: Modifier = Modifier.fillMaxWidth(),
    minLines: Int = 1,
) {
    Box(
        modifier = modifier
            .background(
                MaterialTheme.colorScheme.background,
                RoundedCornerShape(AppRadius.Small),
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (value.isEmpty()) {
            Text(placeholder, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            minLines = minLines,
            textStyle = TextStyle(
                fontSize = 14.sp,
                lineHeight = 21.sp,
                color = MaterialTheme.colorScheme.onSurface,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(50),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            label,
            fontSize = 12.sp,
            color = if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun ActionRow(icon: String, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(icon, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp)
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        QiIcon(QiIcon.ChevronRight, size = 16.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Divider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}

@Composable
private fun PrimaryButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (enabled) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(50),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Box(
            modifier = Modifier.padding(vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (enabled) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
