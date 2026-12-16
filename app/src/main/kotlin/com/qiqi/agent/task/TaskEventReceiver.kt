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

/**
 * 设备事件触发器：插电、拔电、开机、低电量时跑对应的定时任务。
 *
 * 只处理能在 Manifest 里静态注册的广播。其他事件（例如解锁、Wi-Fi 连上）在
 * Android 8+ 静态注册收不到，必须靠常驻进程动态注册，代价与收益不成比例。
 *
 * 注意 onReceive 只有大约十秒：读任务列表要开协程，不能在这里直接跑模型。
 * 真正的工作交给 WorkManager，与时间触发走同一条 [TaskWorker] 路径。
 */
class TaskEventReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val event = eventOf(intent.action) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                TaskStore(context).list()
                    .filter { it.enabled && it.trigger == TaskTrigger.EVENT && it.event == event }
                    .forEach { task ->
                        WorkManager.getInstance(context).enqueue(
                            OneTimeWorkRequestBuilder<TaskWorker>()
                                .setInputData(workDataOf(TaskWorker.KEY_TASK_ID to task.id))
                                .build(),
                        )
                    }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        /** 广播 action 到事件类型的映射。未识别的返回 null。 */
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
