package com.qiqi.agent.task

import android.content.Context
import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.core.tool.Tool
import com.qiqi.agent.core.tool.ToolRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.util.UUID

private fun parseArgs(raw: String) =
    runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrElse { buildJsonObject { } }

private fun kotlinx.serialization.json.JsonObject.str(key: String): String? =
    this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

private fun kotlinx.serialization.json.JsonObject.int(key: String): Int? =
    runCatching { this[key]?.jsonPrimitive?.intOrNull }.getOrNull()

/**
 * 让模型自己创建提醒/定时任务。
 *
 * 没有这个工具时，模型只能去沙箱里翻 am、cmd、系统日历，最后全部失败——
 * 那是最糟的结果：用户提了个最简单的需求，模型折腾半天还做不到。
 *
 * [defaultSessionId] 是发起对话时所在的会话，结果默认投递回这里，
 * 这样「三分钟后提醒我」的提醒会出现在当前对话，而不是另开一个。
 */
class ScheduleTaskTool(
    private val context: Context,
    private val store: TaskStore,
    private val defaultSessionId: String?,
    private val defaultBotId: String? = null,
) : Tool {

    override val spec = ToolSpec(
        name = "schedule_task",
        description = """
            创建一个定时任务或提醒。到点后在后台自动执行，结果会作为新消息投递到对话里，
            同时推送一条系统通知。用户说「提醒我」「过多久做某事」「每天几点做某事」时用这个工具，
            不要用沙箱、am、cmd 或系统日历去绕。

            触发方式四选一：
            - once：一次性，用 delay_minutes 指定多少分钟后
            - daily：每天固定时刻，用 hour / minute
            - interval：按间隔重复，用 interval_minutes（至少 15）
            - event：设备事件发生时跑，用 event 指定 boot / power_on / power_off / battery_low

            prompt 是到点后发给你的完整指令。执行时看不到当前对话，所以要写成
            独立能看懂的一句话，例如「提醒用户：该喝水了」。

            notice 是到点直接弹给用户看的那句话，会原样出现在系统通知里。
            它不会被模型再加工，所以要自己把话说完整，带上具体内容
            （「今天多云转晴，18-26℃，记得带伞」），不要写「提醒用户喝水」这种
            给自己看的指令。天气、日程这类需要先查再说的，现在就查好、把结论写进 notice。
        """.trimIndent(),
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("name") {
                    put("type", "string")
                    put("description", "任务名，简短，会显示在任务列表里")
                }
                putJsonObject("prompt") {
                    put("type", "string")
                    put("description", "到点后发给你的完整提示词，要能脱离当前对话独立执行")
                }
                putJsonObject("notice") {
                    put("type", "string")
                    put("description", "到点直接弹给用户看的那句话，会被原样放进系统通知。" +
                        "要写成用户能直接读懂的内容，不要写成给模型的指令")
                }
                putJsonObject("notice_title") {
                    put("type", "string")
                    put("description", "通知标题，短一些，例如「天气」「喝水」。不填用任务名")
                }
                putJsonObject("trigger") {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        add(JsonPrimitive("once"))
                        add(JsonPrimitive("daily"))
                        add(JsonPrimitive("interval"))
                        add(JsonPrimitive("event"))
                    })
                    put("description", "触发方式")
                }
                putJsonObject("event") {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        add(JsonPrimitive("boot"))
                        add(JsonPrimitive("power_on"))
                        add(JsonPrimitive("power_off"))
                        add(JsonPrimitive("battery_low"))
                    })
                    put("description", "trigger=event 时用：boot 开机后、power_on 插上电源、" +
                        "power_off 拔掉电源、battery_low 电量低")
                }
                putJsonObject("delay_minutes") {
                    put("type", "integer")
                    put("description", "trigger=once 时用：多少分钟后触发")
                }
                putJsonObject("hour") {
                    put("type", "integer")
                    put("description", "trigger=daily 时用：小时，0-23")
                }
                putJsonObject("minute") {
                    put("type", "integer")
                    put("description", "trigger=daily 时用：分钟，0-59")
                }
                putJsonObject("interval_minutes") {
                    put("type", "integer")
                    put("description", "trigger=interval 时用：间隔分钟数，至少 15")
                }
                putJsonObject("bot_id") {
                    put("type", "string")
                    put("description", "可选：用哪个 Bot 的身份执行（id 来自当前 Bot 列表）。" +
                        "不填则用当前 Bot。执行时会用它的记忆、人格与提示词")
                }
            }
            put(
                "required",
                buildJsonArray {
                    add(JsonPrimitive("name"))
                    add(JsonPrimitive("prompt"))
                    add(JsonPrimitive("notice"))
                    add(JsonPrimitive("trigger"))
                },
            )
            put("additionalProperties", false)
        },
        risk = ToolRisk.SENSITIVE_WRITE,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val args = parseArgs(arguments)
        val name = args.str("name") ?: return err("缺少参数 name")
        val prompt = args.str("prompt") ?: return err("缺少参数 prompt")
        val notice = args.str("notice").orEmpty()
        val noticeTitle = args.str("notice_title").orEmpty()
        val trigger = when (args.str("trigger")) {
            "once" -> TaskTrigger.ONCE
            "daily" -> TaskTrigger.DAILY
            "interval" -> TaskTrigger.INTERVAL
            "event" -> TaskTrigger.EVENT
            else -> return err("trigger 只能是 once / daily / interval / event")
        }

        val now = System.currentTimeMillis()
        val requestedBotId = args.str("bot_id")
        val availableBotIds = if (requestedBotId == null) {
            emptySet()
        } else {
            com.qiqi.agent.data.BotStore(context).load().bots.mapTo(mutableSetOf()) { it.id }
        }
        val botId = resolveScheduleBotId(requestedBotId, defaultBotId, availableBotIds)
            .getOrElse { return err(it.message ?: "bot_id 无效") }
        val task = when (trigger) {
            TaskTrigger.ONCE -> {
                val delay = args.int("delay_minutes")
                    ?: return err("trigger=once 需要 delay_minutes")
                if (delay <= 0) return err("delay_minutes 必须大于 0")
                ScheduledTask(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    prompt = prompt,
                    notice = notice,
                    noticeTitle = noticeTitle,
                    trigger = trigger,
                    runAt = now + delay * 60_000L,
                    sessionId = defaultSessionId,
                    botId = botId,
                )
            }

            TaskTrigger.DAILY -> {
                val hour = args.int("hour") ?: return err("trigger=daily 需要 hour")
                val minute = args.int("minute") ?: 0
                if (hour !in 0..23) return err("hour 必须在 0-23")
                if (minute !in 0..59) return err("minute 必须在 0-59")
                ScheduledTask(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    prompt = prompt,
                    notice = notice,
                    noticeTitle = noticeTitle,
                    trigger = trigger,
                    hour = hour,
                    minute = minute,
                    sessionId = defaultSessionId,
                    botId = botId,
                )
            }

            TaskTrigger.INTERVAL -> {
                val minutes = args.int("interval_minutes")
                    ?: return err("trigger=interval 需要 interval_minutes")
                if (minutes < 15) return err("interval_minutes 至少 15，Android 后台任务的最小周期")
                ScheduledTask(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    prompt = prompt,
                    notice = notice,
                    noticeTitle = noticeTitle,
                    trigger = trigger,
                    intervalMinutes = minutes,
                    sessionId = defaultSessionId,
                    botId = botId,
                )
            }

            TaskTrigger.EVENT -> {
                val event = TaskEvent.fromKey(args.str("event"))
                    ?: return err("trigger=event 需要 event：boot / power_on / power_off / battery_low")
                ScheduledTask(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    prompt = prompt,
                    notice = notice,
                    noticeTitle = noticeTitle,
                    trigger = trigger,
                    event = event,
                    sessionId = defaultSessionId,
                    botId = botId,
                )
            }
        }

        try {
            store.save(task)
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                try {
                    rollbackCreatedTask(task.id, cancelSchedule = false)?.let(cancelled::addSuppressed)
                } catch (cleanupFailure: Exception) {
                    cancelled.addSuppressed(cleanupFailure)
                }
            }
            throw cancelled
        } catch (failure: Exception) {
            val cleanupFailure = rollbackCreatedTask(task.id, cancelSchedule = false)
            return err(
                "保存定时任务失败：${failure.message ?: failure.javaClass.simpleName}" +
                    cleanupFailure?.let { "；清理失败：${it.message ?: it.javaClass.simpleName}" }.orEmpty(),
            )
        }

        try {
            TaskScheduler.applyAndAwait(context, task)
            // 本地闹钟是主通道，这里只登记一份到服务器，用于开机后补投
            CloudNoticeRelay(context).publish(task, task.nextRunAt())
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                try {
                    rollbackCreatedTask(task.id, cancelSchedule = true)?.let(cancelled::addSuppressed)
                } catch (cleanupFailure: Exception) {
                    cancelled.addSuppressed(cleanupFailure)
                }
            }
            throw cancelled
        } catch (failure: Exception) {
            val cleanupFailure = rollbackCreatedTask(task.id, cancelSchedule = true)
            return err(
                "加入系统调度失败：${failure.message ?: failure.javaClass.simpleName}" +
                    if (cleanupFailure == null) "；已撤销任务保存。"
                    else "；清理失败：${cleanupFailure.message ?: cleanupFailure.javaClass.simpleName}",
            )
        }

        val when_ = when (trigger) {
            TaskTrigger.ONCE -> task.formatFull(task.runAt)
            else -> task.describeTrigger()
        }
        val next = task.nextRunAt()
        return ToolResult(
            "",
            "已创建定时任务「$name」（${task.describeTrigger()}），" +
                when {
                    trigger == TaskTrigger.ONCE -> "将在 $when_ 触发。"
                    // 事件任务没有可预估的时刻，说“下一次在”只会凭空报一个时间
                    next == null -> "等事件发生时会自动执行。"
                    else -> "下一次在 ${task.formatFull(next)}。"
                },
        )
    }

    private suspend fun rollbackCreatedTask(taskId: String, cancelSchedule: Boolean): Exception? {
        var failure: Exception? = null
        var cancellation: CancellationException? = null
        if (cancelSchedule) {
            try {
                TaskScheduler.cancelAndAwait(context, taskId)
            } catch (cancelled: CancellationException) {
                cancellation = cancelled
            } catch (error: Exception) {
                failure = error
            }
        }
        try {
            store.delete(taskId)
        } catch (cancelled: CancellationException) {
            if (cancellation == null) cancellation = cancelled else cancellation.addSuppressed(cancelled)
        } catch (error: Exception) {
            if (failure == null) failure = error else failure.addSuppressed(error)
        }
        cancellation?.let {
            failure?.let(it::addSuppressed)
            throw it
        }
        return failure
    }

    private fun err(message: String) = ToolResult("", message, isError = true)
}

internal fun resolveScheduleBotId(
    requestedBotId: String?,
    defaultBotId: String?,
    availableBotIds: Set<String>,
): Result<String?> = if (requestedBotId != null && requestedBotId !in availableBotIds) {
    Result.failure(IllegalArgumentException("没有 id 为 $requestedBotId 的 Bot，可先列出可选 Bot"))
} else {
    Result.success(requestedBotId ?: defaultBotId)
}

/** 列出已有任务，让模型在用户问「我有哪些提醒」时能答上来。 */
class ListScheduledTasksTool(private val store: TaskStore) : Tool {

    override val spec = ToolSpec(
        name = "list_scheduled_tasks",
        description = "列出所有定时任务及其下次触发时间。",
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") { }
            put("additionalProperties", false)
        },
        risk = ToolRisk.READ_ONLY,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val tasks = store.list()
        if (tasks.isEmpty()) return ToolResult("", "目前没有任何定时任务。")
        val lines = tasks.map { task ->
            val next = task.nextRunAt()
            buildString {
                append("- ${task.name}（id: ${task.id}）")
                append(" · ${task.describeTrigger()}")
                append(if (task.enabled) "" else " · 已停用")
                if (next != null) append(" · 下次 ${task.formatFull(next)}")
                append("\n  提示词：${task.prompt.take(80)}")
            }
        }
        return ToolResult("", lines.joinToString("\n"))
    }
}

/** 取消任务。 */
class CancelScheduledTaskTool(
    private val context: Context,
    private val store: TaskStore,
) : Tool {

    override val spec = ToolSpec(
        name = "cancel_scheduled_task",
        description = "按 id 删除一个定时任务。id 从 list_scheduled_tasks 获取。",
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("id") {
                    put("type", "string")
                    put("description", "任务 id")
                }
            }
            put("required", buildJsonArray { add(JsonPrimitive("id")) })
            put("additionalProperties", false)
        },
        risk = ToolRisk.SENSITIVE_WRITE,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val id = parseArgs(arguments).str("id")
            ?: return ToolResult("", "缺少参数 id", isError = true)
        val task = store.find(id)
            ?: return ToolResult("", "找不到 id 为 $id 的任务", isError = true)
        TaskScheduler.cancel(context, id)
        store.delete(id)
        CloudNoticeRelay(context).withdraw(id)
        return ToolResult("", "已删除定时任务「${task.name}」。")
    }
}

object ScheduleTools {
    /**
     * @param defaultSessionId AI 新建的任务默认投递到这个会话。
     * @param defaultBotId AI 新建的任务默认用这个 Bot 身份执行。
     */
    fun registry(
        context: Context,
        store: TaskStore,
        defaultSessionId: String?,
        defaultBotId: String? = null,
    ): ToolRegistry =
        ToolRegistry(
            listOf(
                ScheduleTaskTool(context, store, defaultSessionId, defaultBotId),
                ListScheduledTasksTool(store),
                CancelScheduledTaskTool(context, store),
            ),
        )
}
