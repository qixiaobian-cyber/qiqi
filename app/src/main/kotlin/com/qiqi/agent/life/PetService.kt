package com.qiqi.agent.life

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.qiqi.agent.MainActivity
import com.qiqi.agent.R
import com.qiqi.agent.data.Bot
import com.qiqi.agent.data.BotStore
import com.qiqi.agent.data.GeneralStore
import com.qiqi.agent.device.QiQiAccessibilityService
import com.qiqi.agent.im.ImAgent
import com.qiqi.agent.im.ImIncoming
import com.qiqi.agent.ui.PetOverlay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 桌宠：一个能待在其他应用上面的小球。
 *
 * 单击小球 = 把当前屏幕上的文字发给 Ta；长按 = 自己打字。主动消息也会落到
 * 同一个气泡列表里，所以开了桌宠就不该再弹系统通知。
 */
class PetService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var overlay: PetOverlay? = null
    private var botId: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification("桌宠在陪着你"))

        val id = intent?.getStringExtra(EXTRA_BOT_ID) ?: botId
        val general = GeneralStore(this).load()
        val bot = id?.let { botId -> BotStore(this).load().bots.firstOrNull { it.id == botId } }
        if (bot == null || !bot.petEnabled || !general.desktopPet) {
            stopSelf()
            return START_NOT_STICKY
        }
        botId = bot.id

        if (overlay == null) {
            val pet = PetOverlay(this, bot.name, bot.avatar)
            if (!pet.canShow()) {
                // 没有悬浮窗权限：直接退出，权限入口在设置里
                stopSelf()
                return START_NOT_STICKY
            }
            pet.show(
                onScreenTap = { askAboutScreen(bot) },
                onSend = { text -> send(bot, text) },
            )
            overlay = pet
            PetBubbleRelay.handler = { relayBotId, _, text ->
                if (relayBotId == bot.id) pet.addBubble(text, fromMe = false)
            }
        }
        return START_STICKY
    }

    /** 单击：读屏 → 发给 Ta。读不到文字时给一句说明，不要静默失败。 */
    private fun askAboutScreen(bot: Bot) {
        val text = screenText()
        if (text.isBlank()) {
            overlay?.addBubble("（这个界面的文字读不到，可能被应用挡住了）", fromMe = false)
            return
        }
        send(bot, "（我在看这个屏幕：$text）")
    }

    private fun screenText(): String =
        QiQiAccessibilityService.current()?.screenText().orEmpty().take(600)

    /** 发一句话给这个 Bot，回复进气泡。 */
    private fun send(bot: Bot, text: String) {
        overlay?.addBubble(text.take(240), fromMe = true)
        scope.launch {
            val incoming = ImIncoming(
                channelId = "pet",
                conversationId = bot.id,
                senderLabel = "桌宠",
                text = text,
            )
            val reply = ImAgent(applicationContext).handle(incoming, bot.id)
            withContext(Dispatchers.Main) {
                overlay?.addBubble(reply.ifBlank { "（没说出话）" }, fromMe = false)
            }
        }
    }

    override fun onDestroy() {
        PetBubbleRelay.handler = null
        overlay?.dismiss()
        overlay = null
        scope.cancel()
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "桌宠（后台常驻）",
                NotificationManager.IMPORTANCE_MIN,
            ).apply { description = "桌宠小球在屏幕上时需要一条常驻通知" },
        )
    }

    private fun buildNotification(text: String): Notification {
        val pending = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("桌宠")
            .setContentText(text)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(pending)
            .build()
    }

    companion object {
        const val EXTRA_BOT_ID = "bot_id"
        const val CHANNEL_ID = "qiqi_pet_service"
        const val NOTIFICATION_ID = 0x1A3

        fun start(context: Context, botId: String) {
            val intent = Intent(context, PetService::class.java).putExtra(EXTRA_BOT_ID, botId)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PetService::class.java))
        }
    }
}
