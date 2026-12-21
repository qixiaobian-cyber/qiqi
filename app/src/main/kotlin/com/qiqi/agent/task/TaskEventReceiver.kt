package com.qiqi.agent.task

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** 设备事件触发器，以及开机/时区变化后的本地调度恢复。 */
class TaskEventReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val event = eventOf(intent.action)
        val restoreSchedule = intent.action in RESTORE_ACTIONS
        if (event == null && !restoreSchedule) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val tasks = TaskStore(context).list()
                if (restoreSchedule) TaskScheduler.restore(context, tasks, force = true)
                if (event != null) {
                    tasks.filter { it.enabled && it.trigger == TaskTrigger.EVENT && it.event == event }
                        .forEach { task ->
                            WorkManager.getInstance(context).enqueue(
                                OneTimeWorkRequestBuilder<TaskWorker>()
                                    .setInputData(workDataOf(TaskWorker.KEY_TASK_ID to task.id))
                                    .build(),
                            )
                        }
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private val RESTORE_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
        )

        fun eventOf(action: String?): TaskEvent? = when (action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            -> TaskEvent.BOOT

            Intent.ACTION_POWER_CONNECTED -> TaskEvent.POWER_ON
            Intent.ACTION_POWER_DISCONNECTED -> TaskEvent.POWER_OFF
            Intent.ACTION_BATTERY_LOW -> TaskEvent.BATTERY_LOW
            else -> null
        }
    }
}
