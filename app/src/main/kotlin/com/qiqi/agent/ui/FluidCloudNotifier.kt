package com.qiqi.agent.ui

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.qiqi.agent.MainActivity
import com.qiqi.agent.R

/**
 * 流体云 / 灵动岛（Live Update 胶囊）接入。
 *
 * OPPO ColorOS 16 会把「够格的 promoted ongoing 通知」自动渲染成状态栏胶囊，
 * 应用只负责把通知内容喂够格、并用同一个 id 实时刷新——胶囊的形变与漂浮由系统完成。
 * 低于 Android 16 或系统关闭该能力时，退化为普通常驻通知，功能不丢。
 *
 * 本项目 compileSdk=36（框架上还没有 setRequestPromotedOngoing），按指南走 extra 字符串 key：
 * 直接 putBoolean("android.requestPromotedOngoing", true)，效果等同请求提升。
 */
object FluidCloudNotifier {

    const val CHANNEL_ID = "qiqi_live"
    const val RUN_NOTIFICATION_ID = AgentForegroundService.NOTIFICATION_ID
    const val READY_NOTIFICATION_ID = 2001

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "实时活动",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "七七执行任务时的实时进度胶囊"
                setShowBadge(false)
            },
        )
    }

    /** 运行态进度。复用前台服务的 id，刷新文字即刷新胶囊。 */
    fun showStage(context: Context, text: String) {
        ensureChannel(context)
        NotificationManagerCompat.from(context).notify(RUN_NOTIFICATION_ID, stage(context, text))
    }

    /** 结果就绪。独立的 ongoing 胶囊，直到用户点开或滑掉。 */
    fun showReady(context: Context, summary: String, detail: String) {
        ensureChannel(context)
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        NotificationManagerCompat.from(context).notify(READY_NOTIFICATION_ID, ready(context, summary, detail))
    }

    /** 收起就绪胶囊（开新任务或用户已在前台看到结果时调用）。 */
    fun hideReady(context: Context) {
        NotificationManagerCompat.from(context).cancel(READY_NOTIFICATION_ID)
    }

    private fun stage(context: Context, text: String): Notification {
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("七七正在执行任务")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp(context, null))
            .setOngoing(true)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(false)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
            .build()
    }

    private fun ready(context: Context, summary: String, detail: String): Notification {
        val body = detail.replace(Regex("\\s+"), " ").trim().take(200)
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(summary)
            .setContentText("点开查看完整结果")
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openApp(context, null))
            .setOngoing(true)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(false)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
            .build()
    }

    private fun openApp(context: Context, sessionId: String?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            sessionId?.let { putExtra("session_id", it) }
        }
        return PendingIntent.getActivity(
            context,
            if (sessionId != null) sessionId.hashCode() else 0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
