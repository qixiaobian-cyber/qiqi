package com.qiqi.agent.task

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * 定时任务在后台跑一次。
 *
 * 一次性与每日任务先由 AlarmManager 精确触发，再把耗时模型调用交给 WorkManager；
 * 按间隔任务继续使用系统可延迟的周期调度。
 */
class TaskWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val taskId = inputData.getString(KEY_TASK_ID) ?: return Result.failure()
        return try {
            if (!inputData.getBoolean(KEY_DUE_NOTIFIED, false)) {
                TaskStore(applicationContext).find(taskId)?.let { task ->
                    TaskNotifier.postDue(applicationContext, task)
                }
            }
            TaskRunner(applicationContext).run(taskId).getOrThrow()
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Result.success()
        }
    }

    companion object {
        const val KEY_TASK_ID = "task_id"
        const val KEY_DUE_NOTIFIED = "due_notified"

        fun uniqueName(taskId: String) = "qiqi_task_$taskId"
    }
}

/** 把任务配置同步到 WorkManager 与系统闹钟。 */
object TaskScheduler {

    fun apply(context: Context, task: ScheduledTask) {
        val wm = WorkManager.getInstance(context)
        val name = TaskWorker.uniqueName(task.id)
        wm.cancelUniqueWork(name)
        cancelExactAlarm(context, task.id)
        enqueueOrScheduleExact(context, wm, name, task)
    }

    suspend fun applyAndAwait(context: Context, task: ScheduledTask) {
        val wm = WorkManager.getInstance(context)
        val name = TaskWorker.uniqueName(task.id)
        wm.cancelUniqueWork(name).awaitCompletion()
        cancelExactAlarm(context, task.id)
        enqueueOrScheduleExact(context, wm, name, task)?.awaitCompletion()
    }

    fun cancel(context: Context, taskId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(TaskWorker.uniqueName(taskId))
        cancelExactAlarm(context, taskId)
    }

    suspend fun cancelAndAwait(context: Context, taskId: String) {
        WorkManager.getInstance(context)
            .cancelUniqueWork(TaskWorker.uniqueName(taskId))
            .awaitCompletion()
        cancelExactAlarm(context, taskId)
    }

    suspend fun restore(context: Context, tasks: List<ScheduledTask>, force: Boolean = false) =
        withContext(Dispatchers.IO) {
            val wm = WorkManager.getInstance(context)
            for (task in tasks) {
                val name = TaskWorker.uniqueName(task.id)
                if (!task.enabled) {
                    cancelExactAlarm(context, task.id)
                    wm.cancelUniqueWork(name).awaitCompletion()
                    continue
                }
                if (force) {
                    cancelExactAlarm(context, task.id)
                    wm.cancelUniqueWork(name).awaitCompletion()
                    enqueueOrScheduleExact(context, wm, name, task)?.awaitCompletion()
                    continue
                }

                val work = wm.getWorkInfosForUniqueWork(name).get()
                if (supportsExact(task) && canScheduleExact(context)) {
                    val active = work.any {
                        it.state == WorkInfo.State.ENQUEUED ||
                            it.state == WorkInfo.State.RUNNING ||
                            it.state == WorkInfo.State.BLOCKED
                    }
                    if (hasExactAlarm(context, task)) continue
                    if (task.trigger == TaskTrigger.ONCE && task.runAt <= System.currentTimeMillis() && active) continue
                    if (active) wm.cancelUniqueWork(name).awaitCompletion()
                    if (!scheduleExact(context, task)) {
                        enqueue(context, wm, name, task)?.awaitCompletion()
                    }
                } else {
                    cancelExactAlarm(context, task.id)
                    val active = work.any {
                        it.state == WorkInfo.State.ENQUEUED ||
                            it.state == WorkInfo.State.RUNNING ||
                            it.state == WorkInfo.State.BLOCKED
                    }
                    if (!active) enqueue(context, wm, name, task)?.awaitCompletion()
                }
            }
        }

    /** 每日精确闹钟响后，按当地日历重新计算下一次。 */
    fun scheduleNextDaily(context: Context, task: ScheduledTask): Boolean =
        task.enabled && task.trigger == TaskTrigger.DAILY && canScheduleExact(context) &&
            scheduleExact(context, task)

    fun clearExactAlarm(context: Context, taskId: String) {
        cancelExactAlarm(context, taskId)
    }

    private fun enqueueOrScheduleExact(
        context: Context,
        wm: WorkManager,
        name: String,
        task: ScheduledTask,
    ): androidx.work.Operation? {
        if (!task.enabled) return null
        if (supportsExact(task) && canScheduleExact(context) && scheduleExact(context, task)) return null
        cancelExactAlarm(context, task.id)
        return enqueue(context, wm, name, task)
    }

    private fun supportsExact(task: ScheduledTask): Boolean =
        task.trigger == TaskTrigger.ONCE || task.trigger == TaskTrigger.DAILY

    private fun canScheduleExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()

    private fun scheduleExact(context: Context, task: ScheduledTask): Boolean {
        val whenAt = when (task.trigger) {
            TaskTrigger.ONCE -> task.runAt.coerceAtLeast(System.currentTimeMillis())
            TaskTrigger.DAILY -> task.nextRunAt() ?: return false
            else -> return false
        }
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = alarmIntent(
            context,
            task.id,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return false
        return try {
            alarm.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                whenAt,
                pending,
            )
            context.getSharedPreferences(EXACT_ALARM_PREFS, Context.MODE_PRIVATE)
                .edit().putLong(exactAlarmKey(task.id), whenAt).apply()
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun hasExactAlarm(context: Context, task: ScheduledTask): Boolean {
        val pending = alarmIntent(
            context,
            task.id,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return false
        return context.getSharedPreferences(EXACT_ALARM_PREFS, Context.MODE_PRIVATE)
            .getLong(exactAlarmKey(task.id), -1L) > 0 && pending.creatorPackage == context.packageName
    }

    private fun cancelExactAlarm(context: Context, taskId: String) {
        val intent = alarmIntent(context, taskId, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
        if (intent != null) {
            (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(intent)
            intent.cancel()
        }
        context.getSharedPreferences(EXACT_ALARM_PREFS, Context.MODE_PRIVATE)
            .edit().remove(exactAlarmKey(taskId)).apply()
    }

    private fun exactAlarmKey(taskId: String) = "at_$taskId"

    private const val EXACT_ALARM_PREFS = "qiqi_task_exact_alarms"

    private fun alarmIntent(context: Context, taskId: String, flags: Int): PendingIntent? {
        val intent = Intent(context, TaskAlarmReceiver::class.java)
            .setData(Uri.parse("qiqi-task://alarm/$taskId"))
            .putExtra(TaskWorker.KEY_TASK_ID, taskId)
        return PendingIntent.getBroadcast(context, taskId.hashCode(), intent, flags)
    }

    private fun enqueue(
        context: Context,
        wm: WorkManager,
        name: String,
        task: ScheduledTask,
    ): androidx.work.Operation? {
        if (!task.enabled) return null
        return when (task.trigger) {
            TaskTrigger.ONCE -> {
                val delay = (task.runAt - System.currentTimeMillis()).coerceAtLeast(0)
                val request = OneTimeWorkRequestBuilder<TaskWorker>()
                    .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                    .setInputData(inputFor(task))
                    .build()
                wm.enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, request)
            }

            TaskTrigger.INTERVAL -> {
                val minutes = task.intervalMinutes.coerceAtLeast(15).toLong()
                val request = PeriodicWorkRequestBuilder<TaskWorker>(minutes, TimeUnit.MINUTES)
                    .setInputData(inputFor(task))
                    .build()
                wm.enqueueUniquePeriodicWork(
                    name,
                    ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,
                    request,
                )
            }

            TaskTrigger.DAILY -> {
                val next = task.nextRunAt() ?: return null
                val delay = (next - System.currentTimeMillis()).coerceAtLeast(0)
                val request = PeriodicWorkRequestBuilder<TaskWorker>(1, TimeUnit.DAYS)
                    .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                    .setInputData(inputFor(task))
                    .build()
                wm.enqueueUniquePeriodicWork(
                    name,
                    ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,
                    request,
                )
            }

            TaskTrigger.EVENT -> null
        }
    }

    private fun inputFor(task: ScheduledTask) = androidx.work.workDataOf(
        TaskWorker.KEY_TASK_ID to task.id,
        TaskWorker.KEY_DUE_NOTIFIED to false,
    )

    private suspend fun androidx.work.Operation.awaitCompletion() =
        suspendCancellableCoroutine<Unit> { continuation ->
            val future = result
            future.addListener(
                {
                    try {
                        future.get()
                        continuation.resume(Unit)
                    } catch (failure: ExecutionException) {
                        continuation.resumeWithException(failure.cause ?: failure)
                    } catch (failure: InterruptedException) {
                        Thread.currentThread().interrupt()
                        continuation.resumeWithException(failure)
                    } catch (failure: Exception) {
                        continuation.resumeWithException(failure)
                    }
                },
                Executor { command -> command.run() },
            )
        }
}
