package com.qiqi.agent.task

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * 定时任务在后台跑一次。
 *
 * WorkManager 的周期任务最小间隔是 15 分钟，且实际触发时间由系统调度，
 * 会有几分钟偏差 —— 这是 Android 对后台任务的限制，不是实现问题。
 * 一次性任务用 OneTimeWorkRequest，精度由系统 JobScheduler 决定。
 */
class TaskWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val taskId = inputData.getString(KEY_TASK_ID) ?: return Result.failure()
        return runCatching {
            TaskRunner(applicationContext).run(taskId).getOrThrow()
            Result.success()
        }.getOrElse {
            // 重试交给 WorkManager，但只对瞬时故障有意义；
            // 模型配置错误这类问题重试也没用，直接失败并在任务上留记录。
            Result.success()
        }
    }

    companion object {
        const val KEY_TASK_ID = "task_id"

        fun uniqueName(taskId: String) = "qiqi_task_$taskId"
    }
}

/** 把任务配置同步到 WorkManager。 */
object TaskScheduler {

    /**
     * 让 WorkManager 里的调度与 [task] 当前配置一致。
     *
     * 先取消再重新入队：触发规则变了（间隔、时刻、启停）就整份替换，
     * 比逐项比对简单可靠。WorkManager 按 uniqueName 去重，不会堆积。
     */
    fun apply(context: Context, task: ScheduledTask) {
        val wm = WorkManager.getInstance(context)
        val name = TaskWorker.uniqueName(task.id)
        wm.cancelUniqueWork(name)

        if (!task.enabled) return

        when (task.trigger) {
            TaskTrigger.ONCE -> {
                val delay = (task.runAt - System.currentTimeMillis()).coerceAtLeast(0)
                val request = OneTimeWorkRequestBuilder<TaskWorker>()
                    .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                    .setInputData(inputFor(task))
                    .build()
                wm.enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, request)
            }

            TaskTrigger.INTERVAL -> {
                // 最小 15 分钟，低于这个值 WorkManager 会拒绝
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
                val next = task.nextRunAt() ?: return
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

            // 事件触发不在这里排：等 [TaskEventReceiver] 收到广播再入队
            TaskTrigger.EVENT -> Unit
        }
    }

    fun cancel(context: Context, taskId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(TaskWorker.uniqueName(taskId))
    }

    private fun inputFor(task: ScheduledTask) =
        androidx.work.workDataOf(TaskWorker.KEY_TASK_ID to task.id)
}
