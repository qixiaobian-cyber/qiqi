package com.qiqi.agent.life

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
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
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windows = PetWindowLifecycle<PetOverlay> { it.dismiss() }
    private val imAgent by lazy { ImAgent(applicationContext) }
    private var activeBot: Bot? = null
    private var botId: String? = null
    private var requestSequence = 0L
    private var windowGeneration = 0L
    private var destroyed = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification("桌宠在陪着你"))

        val id = intent?.getStringExtra(EXTRA_BOT_ID) ?: activeBot?.id ?: botId
        val request = ++requestSequence
        if (id != null && windows.currentIdentity != null && windows.currentIdentity != id) {
            windowGeneration++
            activeBot = null
            PetBubbleRelay.handler = null
        }

        scope.launch {
            val configuration = withContext(Dispatchers.IO) {
                val general = GeneralStore(this@PetService).load()
                val bot = id?.let { wanted ->
                    BotStore(this@PetService).load().bots.firstOrNull { it.id == wanted }
                }
                general.desktopPet to bot
            }
            withContext(Dispatchers.Main) {
                if (destroyed || request != requestSequence) return@withContext
                val (desktopPet, bot) = configuration
                if (bot == null || !bot.petEnabled || !desktopPet) {
                    stopPet(startId)
                    return@withContext
                }
                showPet(bot, startId)
            }
        }
        return START_STICKY
    }

    private fun showPet(bot: Bot, startId: Int) {
        if (windows.currentIdentity != null && windows.currentIdentity != bot.id) {
            windowGeneration++
            activeBot = null
            PetBubbleRelay.handler = null
        }

        val pet = windows.ensure(bot.id) {
            val candidate = PetOverlay(this, bot.name, bot.avatar)
            if (!candidate.canShow()) {
                PetWindowLifecycle.Creation(candidate, ready = false)
            } else {
                PetWindowLifecycle.Creation(
                    candidate,
                    ready = candidate.show(
                        onScreenTap = ::askAboutScreen,
                        onSend = ::send,
                    ),
                )
            }
        }
        if (pet == null) {
            stopPet(startId)
            return
        }

        activeBot = bot
        botId = bot.id
        PetBubbleRelay.handler = { relayBotId, _, text ->
            mainHandler.post {
                if (!destroyed && activeBot?.id == relayBotId) {
                    windows.current?.addBubble(text, fromMe = false)
                }
            }
        }
    }

    private fun stopPet(startId: Int) {
        windowGeneration++
        activeBot = null
        PetBubbleRelay.handler = null
        if (windows.clear()) stopSelf(startId)
    }

    /** 单击：读屏 → 发给 Ta。Accessibility 查询与模型处理均在后台执行。 */
    private fun askAboutScreen() {
        val bot = activeBot ?: return
        val generation = windowGeneration
        scope.launch {
            val text = screenText()
            withContext(Dispatchers.Main) {
                if (!isCurrent(bot.id, generation)) return@withContext
                if (text.isBlank()) {
                    windows.current?.addBubble("（这个界面的文字读不到，可能被应用挡住了）", fromMe = false)
                } else {
                    send("（我在看这个屏幕：$text）")
                }
            }
        }
    }

    private fun screenText(): String =
        QiQiAccessibilityService.current()?.screenText()?.take(600).orEmpty()

    /** 发一句话给当前 Bot，回复只允许回到发起时的那一代窗口。 */
    private fun send(text: String) {
        val bot = activeBot ?: return
        val generation = windowGeneration
        windows.current?.addBubble(text.take(240), fromMe = true)
        scope.launch {
            val incoming = ImIncoming(
                channelId = "pet",
                conversationId = bot.id,
                senderLabel = "桌宠",
                text = text,
            )
            val reply = imAgent.handle(incoming, bot.id)
            withContext(Dispatchers.Main) {
                if (isCurrent(bot.id, generation)) {
                    windows.current?.addBubble(reply.ifBlank { "（没说出话）" }, fromMe = false)
                }
            }
        }
    }

    private fun isCurrent(expectedBotId: String, generation: Long): Boolean =
        !destroyed && generation == windowGeneration && activeBot?.id == expectedBotId

    override fun onDestroy() {
        destroyed = true
        requestSequence++
        windowGeneration++
        activeBot = null
        PetBubbleRelay.handler = null
        windows.clear()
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
