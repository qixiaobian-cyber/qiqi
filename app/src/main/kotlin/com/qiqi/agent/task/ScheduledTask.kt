package com.qiqi.agent.task

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 触发方式。 */
@Serializable
enum class TaskTrigger {
    /** 只跑一次，跑完自动停用。用于「三分钟后提醒我」。 */
    ONCE,

    /** 每天在 [ScheduledTask.hour]:[ScheduledTask.minute] 跑一次。 */
    DAILY,

    /** 每隔 [ScheduledTask.intervalMinutes] 分钟跑一次。 */
    INTERVAL,

    /** 设备事件发生时跑：[ScheduledTask.event]。 */
    EVENT,
}

/**
 * 可触发任务的事件。
 *
 * 只收系统广播里能在 Manifest 静态注册的那几个——Android 8+ 禁止静态注册
 * 大部分隐式广播，装了也收不到，写进来只会变成永远不会触发的陷阱。
 */
@Serializable
enum class TaskEvent(val key: String, val label: String) {
    /** 开机完成。 */
    BOOT("boot", "开机后"),

    /** 插上充电器。 */
    POWER_ON("power_on", "插上电源时"),

    /** 拔掉充电器。 */
    POWER_OFF("power_off", "拔掉电源时"),

    /** 电量低。 */
    BATTERY_LOW("battery_low", "电量低时"),
    ;

    companion object {
        fun fromKey(key: String?): TaskEvent? = entries.firstOrNull { it.key == key }
    }
}

/** 一次运行的结果。 */
@Serializable
data class TaskRun(
    val startedAt: Long,
    val finishedAt: Long,
    val ok: Boolean,
    /** 失败原因，成功时为空。 */
    val message: String = "",
    /** 产出的正文，用于「活动」里看每次跑出了什么。 */
    val output: String = "",
) {
    val durationMs: Long get() = finishedAt - startedAt
}

@Serializable
data class ScheduledTask(
    val id: String,
    val name: String,
    /** 每次触发时发给模型的提示词。 */
    val prompt: String,
    val trigger: TaskTrigger = TaskTrigger.DAILY,
    /** 一次性任务的触发时刻（epoch 毫秒）。 */
    val runAt: Long = 0L,
    /** 间隔触发时的分钟数，最小 15。 */
    val intervalMinutes: Int = 60,
    /** [TaskTrigger.EVENT] 时监听哪个事件。 */
    val event: TaskEvent = TaskEvent.BOOT,
    /** 每日触发的小时，0-23。 */
    val hour: Int = 9,
    /** 每日触发的分钟，0-59。 */
    val minute: Int = 0,
    /** 时区 id，空表示跟随设备。 */
    val timeZone: String = "",
    val enabled: Boolean = true,
    /** 结果投递到哪个会话；为空时不写入会话。 */
    val sessionId: String? = null,
    /** 用户明确选择时，每次运行新建一条会话。 */
    val createSession: Boolean = false,
    /**
     * 到点弹出的通知正文。为空时用 [prompt] 当文案。
     *
     * Bot 建任务时就把这句话写好（「今天多云转晴，记得带伞」），
     * 到点只需要把字推出去，不用再叫一次模型——省时，也不会因为
     * 网络或模型波动导致提醒变成一个报错。
     */
    val notice: String = "",
    /** 通知标题；为空时用任务名。 */
    val noticeTitle: String = "",
    /** 通知要不要同时交给服务器代发（手机关机/重装后补投）。 */
    val cloudRelay: Boolean = true,
    /**
     * 用哪个 Bot 的身份跑；为空时跟随投递会话所属的 Bot。
     * 模型建任务时可以指定，让「工作 Bot」的提醒用工作 Bot 的记忆与人格执行。
     */
    val botId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    /** 最近一次运行，用于列表展示。 */
    val lastRun: TaskRun? = null,
    /** 最近若干次运行，用于「活动」页。 */
    val runs: List<TaskRun> = emptyList(),
) {
    val zone: ZoneId
        get() = runCatching { ZoneId.of(timeZone) }.getOrElse { ZoneId.systemDefault() }

    /** 下一次触发时刻；已经不会再触发（一次性任务已过期）时返回 null。 */
    fun nextRunAt(now: Long = System.currentTimeMillis()): Long? = nextRuns(now, 1).firstOrNull()

    /**
     * 接下来 [count] 次触发的时刻，用于界面上的「未来执行预览」。
     *
     * 每日任务用日历推算而不是「加 24 小时」，跨夏令时切换时才不会漂移。
     */
    fun nextRuns(now: Long = System.currentTimeMillis(), count: Int = 5): List<Long> =
        when (trigger) {
            TaskTrigger.ONCE -> listOfNotNull(runAt.takeIf { it > now })

            TaskTrigger.INTERVAL -> {
                val step = intervalMinutes.coerceAtLeast(1) * 60_000L
                (1..count).map { now + step * it }
            }

            TaskTrigger.DAILY -> {
                val z = zone
                var date = Instant.ofEpochMilli(now).atZone(z).toLocalDate()
                if (atClock(date, z) <= now) date = date.plusDays(1)
                (0 until count).map { i -> atClock(date.plusDays(i.toLong()), z) }
            }

            // 事件触发没有可预估的时刻：只能等系统把广播发过来
            TaskTrigger.EVENT -> emptyList()
        }

    private fun atClock(date: java.time.LocalDate, z: ZoneId): Long =
        date.atTime(hour, minute).atZone(z).toInstant().toEpochMilli()

    /** 展示用的一句话描述触发规则。 */
    fun describeTrigger(): String = when (trigger) {
        TaskTrigger.ONCE -> "一次性 · ${formatMoment(runAt)}"
        TaskTrigger.DAILY -> "每天 %02d:%02d".format(hour, minute)
        TaskTrigger.INTERVAL ->
            if (intervalMinutes % 60 == 0) "每 ${intervalMinutes / 60} 小时"
            else "每 $intervalMinutes 分钟"

        TaskTrigger.EVENT -> "事件 · ${event.label}"
    }

    /** 投递目标的展示文案。 */
    fun describeDelivery(): String = when {
        createSession -> "每次新建对话"
        sessionId != null -> "指定对话"
        else -> "仅通知"
    }

    /** 到点要弹出的那条通知的正文。 */
    fun noticeText(): String = notice.ifBlank { prompt }

    /** 通知标题。 */
    fun noticeHeading(): String = noticeTitle.ifBlank { name }

    fun formatMoment(ms: Long): String =
        DateTimeFormatter.ofPattern("MM-dd HH:mm").format(Instant.ofEpochMilli(ms).atZone(zone))

    fun formatFull(ms: Long): String =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").format(Instant.ofEpochMilli(ms).atZone(zone))
}
