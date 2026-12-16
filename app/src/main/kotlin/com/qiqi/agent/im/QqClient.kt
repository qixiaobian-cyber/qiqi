package com.qiqi.agent.im

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * QQ 机器人开放平台的 HTTP 部分。
 *
 * 与 Telegram 的关键差异：
 * - 鉴权要先拿 access_token（7200 秒有效），再以 `QQBot <token>` 头调用，所以这里要缓存。
 * - 回复用户是「被动消息」，必须带原消息的 msg_id，否则会被判成主动消息，受每日额度与
 *   用户开关限制；单聊被动回复有效期 60 分钟、最多 4 次。
 * - 所以 [ImIncoming.messageId] 在 QQ 上是必填项，不能丢。
 */
class QqClient(
    private val appId: String,
    private val clientSecret: String,
    private val client: OkHttpClient = defaultClient(),
) {
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var token: String? = null

    @Volatile
    private var tokenExpiresAt: Long = 0

    /** 上一次能通的 API 域名。默认新的。 */
    @Volatile
    private var apiHost: String = "api.bot.qq.com"

    /** 换取 / 复用 access_token。过期的前 60 秒就提前换，避免边界上打空。 */
    suspend fun accessToken(force: Boolean = false): String? = withContext(Dispatchers.IO) {
        val cached = token
        val now = System.currentTimeMillis()
        if (!force && cached != null && now < tokenExpiresAt - 60_000) return@withContext cached

        val body = buildJsonObject {
            put("appId", appId)
            put("clientSecret", clientSecret)
        }
        val request = Request.Builder()
            .url("$BASE_URL/app/getAppAccessToken")
            .post(body.toString().toRequestBody(JSON))
            .build()
        runCatching {
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
                    ?: return@use null
                val fresh = obj["access_token"]?.jsonPrimitive?.contentOrNull
                if (fresh.isNullOrBlank()) return@use null
                val expiresIn = obj["expires_in"]?.jsonPrimitive?.contentOrNull
                    ?.toLongOrNull() ?: 7200L
                token = fresh
                tokenExpiresAt = System.currentTimeMillis() + expiresIn * 1000
                fresh
            }
        }.getOrNull()
    }

    /** 取 WebSocket 网关地址。官方新旧两套域名都存在，逐个试。 */
    suspend fun gatewayUrl(): String? = withContext(Dispatchers.IO) {
        val auth = accessToken() ?: return@withContext null
        for (host in GATEWAY_HOSTS) {
            val request = Request.Builder()
                .url("https://$host/gateway")
                .header("Authorization", "QQBot $auth")
                .get()
                .build()
            val url = runCatching {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val text = response.body?.string().orEmpty()
                    runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
                        ?.get("url")?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.startsWith("ws") }
                }
            }.getOrNull()
            if (!url.isNullOrBlank()) {
                apiHost = host
                return@withContext url
            }
        }
        null
    }

    /**
     * 回复单聊消息。
     *
     * [messageId] 是用户那条消息的 id，作为 msg_id 带上才算是被动回复；
     * [seq] 从 1 开始递增，同一条用户消息可以回多次（上限 4 次）。
     */
    suspend fun sendC2c(openId: String, text: String, messageId: String, seq: Int = 1): Boolean =
        sendMessage("/v2/users/$openId/messages", text, messageId, seq)

    /** 回复群聊 @ 消息。 */
    suspend fun sendGroup(groupOpenId: String, text: String, messageId: String, seq: Int = 1): Boolean =
        sendMessage("/v2/groups/$groupOpenId/messages", text, messageId, seq)

    private suspend fun sendMessage(
        path: String,
        text: String,
        messageId: String,
        seq: Int,
    ): Boolean = withContext(Dispatchers.IO) {
        val auth = accessToken() ?: return@withContext false
        val body = buildJsonObject {
            put("content", text.take(MAX_TEXT))
            put("msg_type", 0)
            put("msg_id", messageId)
            put("msg_seq", seq)
        }
        val request = Request.Builder()
            .url("https://$apiHost$path")
            .header("Authorization", "QQBot $auth")
            .post(body.toString().toRequestBody(JSON))
            .build()
        runCatching {
            client.newCall(request).execute().use { response -> response.isSuccessful }
        }.getOrDefault(false)
    }

    companion object {
        private const val BASE_URL = "https://bots.qq.com"
        private const val MAX_TEXT = 2000
        private val JSON = "application/json; charset=utf-8".toMediaType()

        /**
         * 开放平台两套域名都在用：新文档写 api.bot.qq.com，旧文档与频道接口用
         * api.sgroup.qq.com。先试新的，不成再用旧的，拿到网关就记住哪个能通。
         */
        private val GATEWAY_HOSTS = listOf("api.bot.qq.com", "api.sgroup.qq.com")

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()

        /** QQ 的 AppID 是纯数字；secret 长度一般 32 位左右。 */
        fun looksValid(appId: String, secret: String): Boolean =
            appId.trim().all(Char::isDigit) && appId.trim().isNotEmpty() && secret.trim().length >= 16

        /** 接收私聊与群 @ 消息的 intents 位。GROUP_AND_C2C_EVENT = 1 shl 25。 */
        const val INTENT_C2C_AND_GROUP: Int = 1 shl 25
    }
}

/** QQ 网关下发的一条消息事件。 */
data class QqEvent(
    val kind: Kind,
    val openId: String,
    val text: String,
    val messageId: String,
    val senderLabel: String,
) {
    enum class Kind { C2C, GROUP_AT, OTHER }
}

/** 把网关原始事件解析成可处理的形状；不认识的类型返回 null。 */
object QqEvents {

    fun parse(payload: JsonObject): QqEvent? {
        val type = payload["t"]?.jsonPrimitive?.contentOrNull ?: return null
        val data = payload["d"]?.jsonObject ?: return null
        val content = data["content"]?.jsonPrimitive?.contentOrNull?.trim()
        if (content.isNullOrBlank()) return null
        val id = data["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val author = data["author"]?.jsonObject
        return when (type) {
            "C2C_MESSAGE_CREATE" -> QqEvent(
                kind = QqEvent.Kind.C2C,
                openId = author?.get("user_openid")?.jsonPrimitive?.contentOrNull.orEmpty(),
                text = content,
                messageId = id,
                senderLabel = author?.get("user_openid")?.jsonPrimitive?.contentOrNull.orEmpty(),
            )
            "GROUP_AT_MESSAGE_CREATE" -> QqEvent(
                kind = QqEvent.Kind.GROUP_AT,
                openId = data["group_openid"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                text = content,
                messageId = id,
                senderLabel = author?.get("member_openid")?.jsonPrimitive?.contentOrNull.orEmpty(),
            )
            else -> null
        }
    }

    /** 网关的 Hello 帧里带心跳间隔，取不到就用 45 秒（官方默认）。 */
    fun heartbeatInterval(payload: JsonObject): Long {
        val d = payload["d"]?.jsonObject ?: return 45_000
        return d["heartbeat_interval"]?.jsonPrimitive?.longOrNull ?: 45_000
    }
}
