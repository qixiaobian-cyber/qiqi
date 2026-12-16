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
 * 主动消息的通知。
 *
 * 与定时任务分开一个渠道：用户可能想留主动消息、但不需要任务提醒，
 * 混在一个渠道里就关不掉了。
 */
object ProactiveNotifier {

    const val CHANNEL_ID = "qiqi_life"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "主动消息",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "角色主动找你说话时的提醒"
            },
        )
    }

    fun canNotify(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun post(context: Context, botName: String, botId: String, text: String, sessionId: String?) {
        ensureChannel(context)
        if (!canNotify(context)) return

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            sessionId?.let { putExtra(TaskNotifier.EXTRA_SESSION_ID, it) }
        }
        val pending = PendingIntent.getActivity(
            context,
            botId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val body = text.replace(Regex("\\s+"), " ").trim().take(200)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(botName.ifBlank { "有人想你" })
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(botId.hashCode(), notification)
        }
    }

    /** 用户把这个 Bot 的生命关了，把还挂着的通知也撤掉。 */
    fun cancel(context: Context, botId: String) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(botId.hashCode())
        }
    }
}
