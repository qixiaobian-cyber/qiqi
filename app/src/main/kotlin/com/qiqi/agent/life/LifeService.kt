package com.qiqi.agent.life

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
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
import com.qiqi.agent.data.ProactivePlan
import com.qiqi.agent.data.ProactiveStore
import com.qiqi.agent.task.ProactiveNotifier
import com.qiqi.agent.task.ProactiveRunner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/** 应用前后台与当前会话，供主动消息判断「现在该不该说话」。 */
object AppState {
    @Volatile
    var foreground: Boolean = false

    @Volatile
    var activeBotId: String? = null

    @Volatile
    var activeSessionId: String? = null
}

/** 桌宠在跑时由服务注册，主动消息改走气泡而不是系统通知。 */
object PetBubbleRelay {
    @Volatile
    var handler: ((botId: String, name: String, text: String) -> Unit)? = null

    fun show(botId: String, name: String, text: String): Boolean {
        val current = handler ?: return false
        current(botId, name, text)
        return true
    }
}

/**
 * 「生命」的调度服务。
 *
 * 为什么不用 WorkManager：主动消息的间隔是分钟级随机值，WorkManager 的周期任务
 * 最小 15 分钟且不保证准时；而且「用户一说话就重置计时」需要能随时打断等待。
 * 一个前台服务 + 每个 Bot 一条协程最直接。
 */
class LifeService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val store by lazy { BotStore(this) }
    private val proactive by lazy { ProactiveStore(File(filesDir, "proactive.json")) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification())
        sync()
        return START_STICKY
    }

    /** 按当前配置对齐：该跑的起，不该跑的停。设置变了调用一次即可。 */
    fun sync() {
        val general = GeneralStore(this).load()
        if (!general.life) {
            stopEverything()
            return
        }
        val wanted = store.load().bots.filter { it.lifeEnabled && it.proactiveEnabled }

        jobs.keys.filter { id -> wanted.none { it.id == id } }.forEach { id ->
            jobs.remove(id)?.cancel()
            ProactiveNotifier.cancel(this, id)
        }
        wanted.forEach { bot ->
            if (jobs[bot.id]?.isActive != true) {
                jobs[bot.id] = scope.launch { runBot(bot.id) }
            }
        }
        if (jobs.isEmpty()) stopEverything()
    }

    private suspend fun runBot(botId: String) {
        val runner = ProactiveRunner(this)
        while (currentCoroutineContext().isActive) {
            val bot = store.load().bots.firstOrNull { it.id == botId } ?: return
            if (!bot.lifeEnabled || !bot.proactiveEnabled) return

            val now = System.currentTimeMillis()
            var state = proactive.load(botId)

            // 全天候：每天额外一次，时间点由角色自己挑（10:00–22:00 之间）
            if (bot.proactiveAllDay && state.slotDay != ProactivePlan.dayStart(now)) {
                if (now >= ProactivePlan.dailySlot(botId, now) && fire(bot, runner)) {
                    proactive.save(
                        botId,
                        proactive.load(botId).copy(slotDay = ProactivePlan.dayStart(now)),
                    )
                }
            }

            state = proactive.load(botId)
            if (!ProactivePlan.canSend(state, bot.proactivePerDay, now)) {
                delay(10 * 60_000L)
                continue
            }
            if (!canSpeakNow(bot)) {
                delay(5 * 60_000L)
                continue
            }

            val wait = if (state.nextAt > now) {
                state.nextAt - now
            } else {
                val fresh = ProactivePlan.nextDelayMs(
                    baseMinutes = bot.proactiveMinutes,
                    chain = state.chain,
                    random = Random.nextDouble(),
                )
                proactive.save(botId, state.copy(nextAt = now + fresh))
                fresh
            }
            delay(wait)

            // 醒来后重读配置：这期间用户可能已经把它关了
            val latest = store.load().bots.firstOrNull { it.id == botId } ?: return
            if (!latest.lifeEnabled || !latest.proactiveEnabled) return
            if (fire(latest, runner)) delay(60_000L) else delay(20 * 60_000L)
        }
    }

    /** 现在能不能开口：后台要用户允许；前台避开正在看的那个角色。 */
    private fun canSpeakNow(bot: Bot): Boolean =
        if (!AppState.foreground) bot.proactiveBackground else AppState.activeBotId != bot.id

    /** 真发一条：生成 → 写进主对话 → 气泡或通知。返回是否发出。 */
    private suspend fun fire(bot: Bot, runner: ProactiveRunner): Boolean {
        val now = System.currentTimeMillis()
        val before = proactive.load(bot.id)
        if (!ProactivePlan.canSend(before, bot.proactivePerDay, now)) return false
        if (!canSpeakNow(bot)) return false
        val away = ProactivePlan.awayMinutes(before, now)
        val text = runCatching { runner.compose(bot, away, now) }.getOrNull() ?: return false
        if (text.isBlank()) return false

        proactive.save(bot.id, ProactivePlan.onSent(before, now).copy(nextAt = 0))
        val shown = bot.petEnabled && PetBubbleRelay.show(bot.id, bot.name, text)
        if (!shown) {
            ProactiveNotifier.post(this, bot.name, bot.id, text, bot.mainSessionId)
        }
        return true
    }

    private fun stopEverything() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        scope.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(SERVICE_CHANNEL) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                SERVICE_CHANNEL,
                "生命（后台常驻）",
                NotificationManager.IMPORTANCE_MIN,
            ).apply { description = "让角色能自己找到你，可随时关闭" },
        )
    }

    private fun buildNotification(): Notification {
        val pending = android.app.PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, SERVICE_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("生命")
            .setContentText("角色会在合适的时候主动找你")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(pending)
            .build()
    }

    companion object {
        const val SERVICE_CHANNEL = "qiqi_life_service"
        const val NOTIFICATION_ID = 0x1A2

        fun start(context: Context) {
            val intent = Intent(context, LifeService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun sync(context: Context) {
            val wanted = GeneralStore(context).load().life &&
                BotStore(context).load().bots.any { it.lifeEnabled && it.proactiveEnabled }
            if (wanted) start(context)
            else context.stopService(Intent(context, LifeService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, LifeService::class.java))
        }
    }
}
