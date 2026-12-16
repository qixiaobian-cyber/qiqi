package com.qiqi.agent.im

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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * IM 接入的常驻服务。
 *
 * 用前台服务而不是普通后台协程：Telegram 长轮询要一直挂着连接，QQ 必须保持
 * WebSocket 在线才能收到事件（官方文档明确要求），普通后台进程会被系统随时杀掉。
 *
 * 只有一个渠道需要时也只起一个服务，多个渠道并行两条 loop。
 */
class ImService : Service() {

    private val scopeLock = Any()
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var telegramJob: Job? = null
    private var qqJob: Job? = null
    private var wechatJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopEverything()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, buildNotification("正在连接…"))

        val store = ImStore(this)
        val state = store.load()

        // 先全部停掉再按当前配置重启，避免开关切换后留下旧连接。
        // 若上一个 stopEverything 已经把 scope 取消，这里必须换一个新的，
        // 否则后续 launch 全部静默不执行。
        telegramJob?.cancel()
        qqJob?.cancel()
        wechatJob?.cancel()
        synchronized(scopeLock) {
            if (!scope.isActive) scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        }

        state.account(ImChannel.TELEGRAM.id)?.takeIf { it.enabled }?.let { account ->
            telegramJob = scope.launch { runTelegram(store, account) }
        }
        state.account(ImChannel.QQ.id)?.takeIf { it.enabled }?.let { account ->
            qqJob = scope.launch { runQq(store, account) }
        }
        state.account(ImChannel.WECHAT.id)?.takeIf { it.enabled }?.let { account ->
            wechatJob = scope.launch { runWeChat(store, account) }
        }

        if (telegramJob == null && qqJob == null && wechatJob == null) {
            stopEverything()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    // ---------------- Telegram：getUpdates 长轮询 ----------------

    private suspend fun runTelegram(store: ImStore, account: ImAccount) {
        val token = store.secret(account.channelId, FIELD_TOKEN)
        if (token.isNullOrBlank()) {
            reportStatus(store, account.channelId, "缺少 Bot Token")
            return
        }
        val client = TelegramClient(token)
        val agent = ImAgent(applicationContext)
        var offset = 0L
        val botName = client.me()
        reportStatus(store, account.channelId, botName?.let { "已连接 @$it" } ?: "连接失败，检查 Token")

        while (currentCoroutineContext().isActive) {
            val batch = runCatching { client.getUpdates(offset) }.getOrNull()
            if (batch == null) {
                // 网络抖动：等一下再试，不要空转打接口
                delay(RETRY_DELAY_MS)
                continue
            }
            // offset 先推：处理失败也不会重复消费同一条（非文本消息也算越过）
            offset = batch.nextOffset
            for (update in batch.messages) {
                val reply = agent.handle(update, account.botId)
                if (reply.isNotBlank()) client.sendMessage(update.conversationId, reply)
            }
            if (batch.messages.isEmpty()) delay(1_000)
        }
    }

    // ---------------- 微信：iLink Bot getupdates 长轮询 ----------------

    /**
     * 微信走腾讯官方的 iLink Bot 接口：扫码拿到 bot_token 后，跟微信服务器维持一条
     * getupdates 长轮询。回复必须带上入站消息的 context_token，否则服务端无会话可路由。
     */
    private suspend fun runWeChat(store: ImStore, account: ImAccount) {
        val channelId = ImChannel.WECHAT.id
        val token = store.secret(channelId, FIELD_TOKEN)
        if (token.isNullOrBlank()) {
            reportStatus(store, channelId, "未绑定微信，先回到渠道页扫码绑定")
            return
        }
        val baseUrl = store.runtime(channelId, RUNTIME_BASE_URL)
            ?: WeChatProtocol.DEFAULT_BASE_URL
        val client = WeChatClient(token = token, baseUrl = baseUrl)
        val agent = ImAgent(applicationContext)
        var cursor = store.runtime(channelId, RUNTIME_CURSOR).orEmpty()
        // 官方客户端上线时会告知服务端；失败不影响收消息，只是可能影响下行判定
        runCatching { client.notifyStart() }
        reportStatus(store, channelId, "已连接微信")

        // 重连后服务端可能重推上一条，按 message_id 去重
        val seen = java.util.Collections.newSetFromMap(
            object : LinkedHashMap<String, Boolean>(64, 0.75f, true) {
                override fun removeEldestEntry(
                    eldest: MutableMap.MutableEntry<String, Boolean>?,
                ): Boolean = size > 128
            }
        )

        var failures = 0
        var lastSendNote: String? = null
        while (currentCoroutineContext().isActive) {
            val batch = client.getUpdates(cursor)
            if (batch == null) {
                // 长轮询超时与网络抖动都归到这里：等一下再拉，不要空转打接口
                failures++
                if (failures >= 3) reportStatus(store, channelId, "拉取消息失败，重试中")
                delay(RETRY_DELAY_MS)
                continue
            }
            failures = 0
            if (batch.sessionExpired) {
                reportStatus(store, channelId, "微信登录已失效，请重新扫码绑定")
                return
            }
            if (batch.cursor.isNotBlank() && batch.cursor != cursor) {
                cursor = batch.cursor
                store.putRuntime(channelId, RUNTIME_CURSOR, cursor)
            }
            for (message in batch.messages) {
                if (message.messageId.isNotBlank() && !seen.add(message.messageId)) continue
                val text = message.text.ifBlank {
                    if (message.hasMedia) MEDIA_PLACEHOLDER else ""
                }
                if (text.isBlank()) continue

                // 「正在输入」是微信侧的真实状态，长回答时用户不会以为没反应
                val ticket = runCatching {
                    client.typingTicket(message.fromUserId, message.contextToken)
                }.getOrNull()
                if (ticket != null) client.sendTyping(message.fromUserId, ticket, 1)

                val incoming = ImIncoming(
                    channelId = channelId,
                    conversationId = message.fromUserId,
                    senderLabel = message.fromUserId,
                    text = text,
                    messageId = message.messageId,
                )
                val reply = agent.handle(incoming, account.botId)
                if (reply.isNotBlank()) {
                    val sent = client.sendText(message.fromUserId, message.contextToken, reply)
                    // 只有带 message_id 才算真的送达；只回 ret=0 是 iLink 侧的账号级
                    // 下行限制（官方 issue #261/#264/#278/#322），与本地实现无关
                    val note = when {
                        sent.delivered -> "已送达微信（${sent.detail}）"
                        sent.accepted -> "微信未收到：接口接受但没有 message_id（iLink 账号级下行限制）"
                        else -> "发送失败：${sent.detail}"
                    }
                    if (note != lastSendNote) {
                        lastSendNote = note
                        reportStatus(store, channelId, note)
                    }
                }
                if (ticket != null) client.sendTyping(message.fromUserId, ticket, 2)
            }
        }
    }

    // ---------------- QQ：access_token + WebSocket ----------------

    private suspend fun runQq(store: ImStore, account: ImAccount) {
        val appId = account.accountId
        val secret = store.secret(account.channelId, FIELD_SECRET)
        if (appId.isBlank() || secret.isNullOrBlank()) {
            reportStatus(store, account.channelId, "缺少 AppID 或 ClientSecret")
            return
        }
        val client = QqClient(appId, secret)
        val agent = ImAgent(applicationContext)
        reportStatus(store, account.channelId, "连接中…")
        // 重连循环：网关会主动断开，token 两小时过期，所以每一轮都重新取。
        // 取不到凭证/网关也不退出：启动时网络抖一下就不重试的话，用户只能手动重开开关。
        var failures = 0
        while (currentCoroutineContext().isActive) {
            val freshToken = client.accessToken()
            val freshGateway = if (freshToken != null) client.gatewayUrl() else null
            if (freshToken == null || freshGateway == null) {
                failures++
                reportStatus(
                    store,
                    account.channelId,
                    if (failures >= 3) "鉴权或网关获取失败，检查 AppID / Secret"
                    else "凭证或网关获取失败，稍后重试",
                )
                delay(if (failures >= 3) AUTH_RETRY_DELAY_MS else RECONNECT_DELAY_MS)
                continue
            }
            failures = 0
            try {
                val reason = connectQq(
                    gateway = freshGateway,
                    token = freshToken,
                    client = client,
                    agent = agent,
                    botId = account.botId,
                    onReady = {
                        reportStatus(store, account.channelId, "已连接")
                    },
                )
                // 正常断开才写状态；被取消（重启服务）时不要盖成「已断开」
                reportStatus(store, account.channelId, "已断开（$reason），重连中")
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                reportStatus(store, account.channelId, "连接异常，重连中")
            }
            delay(RECONNECT_DELAY_MS)
        }
    }

    /** 建立一次 WebSocket 会话，直到连接关闭才返回。 */
    private suspend fun connectQq(
        gateway: String,
        token: String,
        client: QqClient,
        agent: ImAgent,
        botId: String?,
        onReady: () -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val json = Json { ignoreUnknownKeys = true }
        val seq = AtomicLong(0)
        val closed = kotlinx.coroutines.CompletableDeferred<String>()
        // 同一条 msg_id 网关会重复推送，官方要求按 msg_id + msg_seq 去重
        val seen = java.util.Collections.newSetFromMap(
            java.util.Collections.synchronizedMap(
                object : LinkedHashMap<String, Boolean>(64, 0.75f, true) {
                    override fun removeEldestEntry(
                        eldest: MutableMap.MutableEntry<String, Boolean>?,
                    ): Boolean = size > 128
                }
            )
        )
        val ws = OkHttpClient.Builder()
            // 心跳间隔 45 秒，读超时要留足余量，否则会被误判为断线
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(30, TimeUnit.SECONDS)
            .build()
            .newWebSocket(
                Request.Builder().url(gateway).build(),
                object : WebSocketListener() {
                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val payload = runCatching {
                            json.parseToJsonElement(text).jsonObject
                        }.getOrNull() ?: return
                        when (payload["op"]?.jsonPrimitive?.contentOrNull) {
                            // Hello：拿到心跳间隔后立刻 Identify
                            "10" -> {
                                val interval = QqEvents.heartbeatInterval(payload)
                                scope.launch {
                                    while (isActive && !closed.isCompleted) {
                                        delay(interval)
                                        webSocket.send(
                                            buildJsonObject {
                                                put("op", 1)
                                                put("d", seq.get())
                                            }.toString()
                                        )
                                    }
                                }
                                webSocket.send(
                                    buildJsonObject {
                                        put("op", 2)
                                        put("d", buildJsonObject {
                                            put("token", "QQBot $token")
                                            put("intents", QqClient.INTENT_C2C_AND_GROUP)
                                            put("shard", kotlinx.serialization.json.JsonArray(
                                                listOf(
                                                    kotlinx.serialization.json.JsonPrimitive(0),
                                                    kotlinx.serialization.json.JsonPrimitive(1),
                                                )
                                            ))
                                        })
                                    }.toString()
                                )
                            }
                            // 0 Dispatch：真正的事件
                            "0" -> {
                                payload["s"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                                    ?.let { seq.set(it) }
                                if (payload["t"]?.jsonPrimitive?.contentOrNull == "READY") {
                                    onReady()
                                    return
                                }
                                val event = QqEvents.parse(payload) ?: return
                                if (event.messageId.isNotBlank() && !seen.add(event.messageId)) {
                                    return
                                }
                                scope.launch {
                                    val incoming = ImIncoming(
                                        channelId = ImChannel.QQ.id,
                                        conversationId = event.openId,
                                        senderLabel = event.senderLabel,
                                        text = event.text,
                                        messageId = event.messageId,
                                    )
                                    val reply = agent.handle(incoming, botId)
                                    if (reply.isNotBlank()) {
                                        when (event.kind) {
                                            QqEvent.Kind.C2C -> client.sendC2c(
                                                event.openId, reply, event.messageId,
                                            )
                                            QqEvent.Kind.GROUP_AT -> client.sendGroup(
                                                event.openId, reply, event.messageId,
                                            )
                                            QqEvent.Kind.OTHER -> Unit
                                        }
                                    }
                                }
                            }
                            // 7 Reconnect：服务端要求重连
                            "7" -> {
                                webSocket.close(1000, "reconnect")
                                closed.complete("服务端要求重连")
                            }
                            // 9 Invalid Session：鉴权参数有问题，重连也没用
                            "9" -> {
                                webSocket.close(1000, "invalid session")
                                closed.complete("会话无效")
                            }
                        }
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        closed.complete(t.message ?: "连接失败")
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        closed.complete(reason.ifBlank { "连接已关闭" })
                    }
                },
            )
        closed.await()
    }

    // ---------------- 状态与通知 ----------------

    private fun reportStatus(store: ImStore, channelId: String, status: String) {
        val current = store.load().account(channelId) ?: return
        store.upsert(current.copy(status = status, updatedAt = System.currentTimeMillis()))
        updateNotification(status)
    }

    private fun updateNotification(text: String) {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        runCatching { manager.notify(NOTIFICATION_ID, buildNotification(text)) }
    }

    private fun buildNotification(text: String): Notification {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = android.app.PendingIntent.getActivity(
            this,
            0,
            intent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("IM 接入运行中")
            .setContentText(text.take(120))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pending)
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "IM 接入",
                // 常驻通知不该响：它只是告诉用户连接还活着
                NotificationManager.IMPORTANCE_LOW,
            ).apply { description = "Telegram / QQ / 微信接入保持连接" },
        )
    }

    private fun stopEverything() {
        telegramJob?.cancel()
        qqJob?.cancel()
        wechatJob?.cancel()
        scope.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        const val ACTION_STOP = "com.qiqi.agent.im.STOP"
        const val CHANNEL_ID = "qiqi_im"
        const val NOTIFICATION_ID = 0x1A0
        const val FIELD_TOKEN = "token"
        const val FIELD_SECRET = "secret"

        /** 微信的非敏感运行态：游标、账号 ID 与登录后下发的接入点。 */
        const val RUNTIME_CURSOR = "cursor"
        const val RUNTIME_USER_ID = "user_id"
        const val RUNTIME_BOT_ID = "bot_id"
        const val RUNTIME_BASE_URL = "base_url"

        /** 渠道只传文字时，让模型知道对方发的是媒体，而不是装没看见。 */
        private const val MEDIA_PLACEHOLDER = "（对方发来了一条图片或语音，这个通道只能读到文字）"

        private const val RECONNECT_DELAY_MS = 5_000L
        private const val RETRY_DELAY_MS = 3_000L
        /** 连续失败多次后放慢重试，避免拿错误密钥每五秒打一次鉴权接口。 */
        private const val AUTH_RETRY_DELAY_MS = 30_000L

        fun start(context: Context) {
            val intent = Intent(context, ImService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, ImService::class.java).setAction(ACTION_STOP)
            )
        }
    }
}
