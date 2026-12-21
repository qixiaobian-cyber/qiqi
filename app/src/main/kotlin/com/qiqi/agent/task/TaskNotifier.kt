package com.qiqi.agent.task

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.qiqi.agent.MainActivity
import com.qiqi.agent.R

/**
 * 任务跑完后的系统通知。
 *
 * 定时任务的意义在于「用户不在看手机时也能收到」，只往会话里写一条消息
 * 是收不到提醒的——除非用户恰好正打开着这个会话。
 */
object TaskNotifier {

    const val CHANNEL_ID = "qiqi_tasks"
    const val EXTRA_SESSION_ID = "session_id"
    const val EXTRA_TASK_NAME = "task_name"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "定时任务",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "定时任务执行完成后的提醒"
            },
        )
    }

    /** 通知是否被用户关掉了（Android 13+ 的运行时权限）。 */
    fun canNotify(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun postDue(context: Context, task: ScheduledTask) {
        post(context, task, task.noticeText(), task.sessionId, task.noticeHeading())
    }

    fun post(
        context: Context,
        task: ScheduledTask,
        text: String,
        sessionId: String?,
        title: String = task.name,
    ) {
        ensureChannel(context)
        if (!canNotify(context)) return

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            sessionId?.let { putExtra(EXTRA_SESSION_ID, it) }
            putExtra(EXTRA_TASK_NAME, task.name)
        }
        val pending = PendingIntent.getActivity(
            context,
            task.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val body = text.replace(Regex("\\s+"), " ").trim().take(200)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(task.id.hashCode(), notification)
        }
    }
}
