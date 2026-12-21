package com.qiqi.agent.task

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** 一次性/每日精确闹钟入口；先通知，再交给 WorkManager 执行模型任务。 */
class TaskAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getStringExtra(TaskWorker.KEY_TASK_ID) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val task = TaskStore(context).find(taskId) ?: return@launch
                if (!task.enabled || task.trigger !in setOf(TaskTrigger.ONCE, TaskTrigger.DAILY)) return@launch
                if (task.trigger == TaskTrigger.ONCE && task.runAt > System.currentTimeMillis() + EARLY_TOLERANCE_MS) {
                    TaskScheduler.applyAndAwait(context, task)
                    return@launch
                }

                TaskScheduler.clearExactAlarm(context, taskId)
                if (task.trigger == TaskTrigger.DAILY && !TaskScheduler.scheduleNextDaily(context, task)) {
                    TaskScheduler.applyAndAwait(context, task)
                }
                TaskNotifier.postDue(context, task)
                // 每天的任务重新排下一次；一次性任务跑完就不再触发
                if (task.trigger == TaskTrigger.DAILY) {
                    CloudNoticeRelay(context).publish(task, task.nextRunAt())
                } else {
                    CloudNoticeRelay(context).withdraw(task.id)
                }
                val request = OneTimeWorkRequestBuilder<TaskWorker>()
                    .setInputData(
                        workDataOf(
                            TaskWorker.KEY_TASK_ID to task.id,
                            TaskWorker.KEY_DUE_NOTIFIED to true,
                        ),
                    )
                    .build()
                WorkManager.getInstance(context).enqueueUniqueWork(
                    TaskWorker.uniqueName(task.id),
                    ExistingWorkPolicy.REPLACE,
                    request,
                )
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val EARLY_TOLERANCE_MS = 5_000L
    }
}
