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
import com.qiqi.agent.data.SessionStore
import com.qiqi.agent.data.StoredSession
import com.qiqi.agent.im.ImAgent
import com.qiqi.agent.im.ImIncoming
import com.qiqi.agent.ui.PetMessage
import com.qiqi.agent.ui.PetOverlay
import com.qiqi.agent.task.TaskNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 桌宠：当前 Bot 的实时形象悬浮在其他应用上方。
 *
 * 点形象展开聊天面板，面板里就是该 Bot 的主对话（bot.mainSessionId），发消息也写进主对话。
 * 不依赖无障碍服务；七七自己在前台时窗口摘掉，回到桌面立刻挂回。
 */
class PetService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windows = PetWindowLifecycle<PetOverlay> { it.dismiss() }
    private val imAgent by lazy { ImAgent(applicationContext) }
    private val sessionStore by lazy { SessionStore(applicationContext) }
    private var activeBot: Bot? = null
    private var botId: String? = null
    private var requestSequence = 0L
    private var windowGeneration = 0L
    private var destroyed = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        PetVisibilityRelay.handler = { visible ->
            mainHandler.post { onAppVisibility(visible) }
        }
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
                val all = BotStore(this@PetService).load()
                val wanted = id ?: all.activeId
                val bot = all.bots.firstOrNull { it.id == wanted }
                val history = if (bot != null) loadHistory(bot) else emptyList()
                Triple(general.desktopPet, bot, history)
            }
            withContext(Dispatchers.Main) {
                if (destroyed || request != requestSequence) return@withContext
                val (desktopPet, bot, history) = configuration
                if (bot == null || !bot.petEnabled || !desktopPet) {
                    stopPet(startId)
                    return@withContext
                }
                showPet(bot, history)
            }
        }
        return START_STICKY
    }

    /** 应用切到前台/后台时：前台把窗口摘掉，后台立刻挂回（没有就现建）。 */
    private fun onAppVisibility(visible: Boolean) {
        if (destroyed) return
        val bot = activeBot ?: return
        if (!visible) {
            windows.current?.setBallVisible(false)
            return
        }
        val current = windows.current
        if (current != null) {
            current.setBallVisible(true)
            return
        }
        // 窗口还不存在（例如服务刚起、或之前被系统回收）：立刻建出来
        scope.launch {
            val history = withContext(Dispatchers.IO) { loadHistory(bot) }
            withContext(Dispatchers.Main) {
                if (destroyed) return@withContext
                activeBot?.let { showPet(it, history) }
            }
        }
    }

    private fun showPet(bot: Bot, history: List<PetMessage>) {
        if (windows.currentIdentity != null && windows.currentIdentity != bot.id) {
            windowGeneration++
            PetBubbleRelay.handler = null
        }

        val created = windows.ensure(bot.id) {
            val candidate = PetOverlay(this, bot)
            if (!candidate.canShow()) {
                PetWindowLifecycle.Creation(candidate, ready = false)
            } else {
                PetWindowLifecycle.Creation(
                    candidate,
                    ready = candidate.show(
                        onSend = ::send,
                        onOpenApp = { openApp(bot) },
                    ),
                )
            }
        }
        if (created == null) {
            // 没拿到窗口（例如悬浮窗权限刚被收回）：保留服务与 bot，等下次可见性变化再试
            activeBot = bot
            botId = bot.id
            return
        }

        activeBot = bot
        botId = bot.id
        created.updateBot(bot)
        created.setMessages(history)
        created.setBallVisible(!AppState.foreground)
        PetBubbleRelay.handler = { relayBotId, _, _ ->
            mainHandler.post {
                if (!destroyed && activeBot?.id == relayBotId) {
                    reloadHistory()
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

    /** 从主对话读出最近的消息给面板显示。 */
    private suspend fun loadHistory(bot: Bot): List<PetMessage> {
        val sessionId = bot.mainSessionId ?: return emptyList()
        val session = runCatching { sessionStore.load(sessionId) }.getOrNull() ?: return emptyList()
        return toPetMessages(session)
    }

    private fun toPetMessages(session: StoredSession): List<PetMessage> =
        session.messages.mapNotNull { stored ->
            val role = stored.role
            if (role != "user" && role != "assistant") return@mapNotNull null
            val text = stored.displayText ?: stored.parts.joinToString("") { it.text.orEmpty() }
            if (text.isBlank()) return@mapNotNull null
            PetMessage(
                text = text,
                fromMe = role == "user",
                isError = stored.toolResults.any { it.isError },
                at = stored.at,
            )
        }

    private fun reloadHistory() {
        val bot = activeBot ?: return
        val generation = windowGeneration
        scope.launch {
            val history = withContext(Dispatchers.IO) { loadHistory(bot) }
            withContext(Dispatchers.Main) {
                if (isCurrent(bot.id, generation)) {
                    windows.current?.setMessages(history)
                }
            }
        }
    }

    /** 发一句话给当前 Bot（写进主对话），回复只允许回到发起时的那一代窗口。 */
    private fun send(text: String) {
        val bot = activeBot ?: return
        val generation = windowGeneration
        scope.launch {
            val sessionId = bot.mainSessionId
            val reply = if (sessionId != null) {
                imAgent.handleInSession(sessionId, bot.id, text)
            } else {
                imAgent.handle(
                    ImIncoming(channelId = "pet", conversationId = bot.id, senderLabel = "桌宠", text = text),
                    bot.id,
                )
            }
            withContext(Dispatchers.Main) {
                if (isCurrent(bot.id, generation)) {
                    val history = withContext(Dispatchers.IO) { loadHistory(bot) }
                    if (isCurrent(bot.id, generation)) {
                        windows.current?.setMessages(history.ifEmpty { listOf(PetMessage(reply.ifBlank { "（没说出话）" }, false)) })
                    }
                }
            }
        }
    }

    private fun openApp(bot: Bot) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            bot.mainSessionId?.let { putExtra(TaskNotifier.EXTRA_SESSION_ID, it) }
        }
        runCatching { startActivity(intent) }
    }

    private fun isCurrent(expectedBotId: String, generation: Long): Boolean =
        !destroyed && generation == windowGeneration && activeBot?.id == expectedBotId

    override fun onDestroy() {
        destroyed = true
        requestSequence++
        windowGeneration++
        activeBot = null
        PetBubbleRelay.handler = null
        PetVisibilityRelay.handler = null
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
            ).apply { description = "桌宠形象悬浮在屏幕上时需要一条常驻通知" },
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

/** 应用前后台变化时通知桌宠窗口显隐：七七自己在前台时不显示桌宠。 */
object PetVisibilityRelay {
    @Volatile
    var handler: ((visible: Boolean) -> Unit)? = null

    fun setVisible(visible: Boolean) {
        handler?.invoke(visible)
    }
}
