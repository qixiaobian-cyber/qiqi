package com.qiqi.agent.im

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/** 申请二维码的应答：`qrcode` 用于轮询，`content` 是可直接渲染成二维码的字符串。 */
data class WeChatQrCode(val qrcode: String, val content: String)

/** 扫码确认后服务端下发的整套凭证。 */
data class WeChatCredentials(
    val token: String,
    val botId: String,
    val userId: String,
    val baseUrl: String,
)

/** 一次扫码状态查询的结果。`redirectHost` 非空时后续轮询要换到那台机器。 */
data class WeChatQrStatus(
    val status: String,
    val redirectHost: String = "",
    val credentials: WeChatCredentials? = null,
)

/** 一次业务请求的结果：HTTP 状态码 + 解析后的 JSON（非 JSON 响应时为 null）。 */
data class WeChatApiResult(val code: Int, val body: JsonObject?)

/** 发文本的结果。
 *
 * `accepted` = 服务端收下了请求；`delivered` = 真的进了下行投递队列。
 * iLink 在账号级限流时只回 `{"ret":0}` 不给 `message_id`，微信客户端什么也看不到，
 * 这两个状态必须分开。
 */
data class WeChatSendResult(
    val accepted: Boolean,
    val delivered: Boolean,
    val detail: String = "",
)

/** 一条微信入站消息。`contextToken` 是回复时必须回传的会话令牌。 */
data class WeChatMessage(
    val fromUserId: String,
    val text: String,
    val contextToken: String,
    val messageId: String,
    val hasMedia: Boolean,
)

/** 一次 getupdates 的结果：新游标 + 消息。`sessionExpired` 表示 token 已失效。 */
data class WeChatBatch(
    val cursor: String,
    val messages: List<WeChatMessage>,
    val sessionExpired: Boolean = false,
)

/**
 * 微信 iLink Bot 客户端（ClawBot 背后的 HTTP/JSON 协议）。
 *
 * 与 Telegram 的区别：
 * - 登录是一次性扫码，之后靠 `bot_token`，没有定期刷新。
 * - 回复必须带原消息的 `context_token`，它是会话路由锚点，光有用户 ID 发不出去。
 * - 收消息是长轮询（服务端 hold 约 35 秒），不是 WebSocket。
 */
class WeChatClient(
    private val token: String? = null,
    baseUrl: String = WeChatProtocol.DEFAULT_BASE_URL,
    private val client: OkHttpClient = defaultClient(),
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** 服务端可能在登录后下发专属接入点，业务请求要跟着它走。 */
    @Volatile
    private var baseUrl: String = WeChatProtocol.normalizeBaseUrl(baseUrl)

    fun useBaseUrl(raw: String) {
        baseUrl = WeChatProtocol.normalizeBaseUrl(raw)
    }

    /** 领一张登录二维码。带上本机已有的 token，服务端就能回 `binded_redirect` 而不是重复绑定。 */
    suspend fun requestQrCode(localTokens: List<String> = emptyList()): WeChatQrCode? =
        withContext(Dispatchers.IO) {
            val body = WeChatProtocol.buildQrCodeBody(localTokens)
            val response = post("/ilink/bot/get_bot_qrcode?bot_type=3", body, authorized = false)
                ?: return@withContext null
            val json = response.body ?: return@withContext null
            val qrcode = json["qrcode"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (qrcode.isBlank()) return@withContext null
            WeChatQrCode(
                qrcode = qrcode,
                content = json["qrcode_img_content"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            )
        }

    /**
     * 查询扫码状态。这是长轮询：服务端会挂住连接直到状态变化，
     * 所以本地超时属于正常情况，调用方按 `wait` 继续即可。
     */
    suspend fun pollQrCode(
        qrcode: String,
        verifyCode: String? = null,
        host: String = "",
    ): WeChatQrStatus? = withContext(Dispatchers.IO) {
        val target = if (host.isBlank()) baseUrl else WeChatProtocol.normalizeBaseUrl(host)
        val query = buildString {
            append("/ilink/bot/get_qrcode_status?qrcode=")
            append(encode(qrcode))
            if (!verifyCode.isNullOrBlank()) {
                append("&verify_code=")
                append(encode(verifyCode))
            }
        }
        val response = get(target, query) ?: return@withContext null
        val body = response.body ?: return@withContext null
        WeChatProtocol.parseQrStatus(body)
    }

    /** 拉一批消息。返回 null 表示这次请求失败（含长轮询超时），调用方重试即可。 */
    suspend fun getUpdates(cursor: String): WeChatBatch? = withContext(Dispatchers.IO) {
        val body = WeChatProtocol.buildUpdatesBody(cursor, CHANNEL_VERSION)
        val response = post("/ilink/bot/getupdates", body, authorized = true)
            ?: return@withContext null
        val update = response.body ?: return@withContext null
        WeChatProtocol.parseUpdates(update)
    }

    /** 发一条文本。超长内容由 [WeChatProtocol.splitText] 切成多条，各自独立投递。 */
    suspend fun sendText(
        toUserId: String,
        contextToken: String,
        text: String,
        messageState: Int = WeChatProtocol.STATE_FINISH,
    ): WeChatSendResult = withContext(Dispatchers.IO) {
        val chunks = WeChatProtocol.splitText(text)
        if (chunks.isEmpty()) return@withContext WeChatSendResult(false, false, "回复内容为空")
        var failure: WeChatSendResult? = null
        var last = WeChatSendResult(false, false, "未发出")
        for (chunk in chunks) {
            val body = WeChatProtocol.buildSendBody(
                toUserId = toUserId,
                contextToken = contextToken,
                text = chunk,
                channelVersion = CHANNEL_VERSION,
                clientId = WeChatProtocol.clientId(),
                messageState = messageState,
            )
            val result = post("/ilink/bot/sendmessage", body, authorized = true)
            val judged = WeChatProtocol.judgeSend(result?.code ?: -1, result?.body)
            last = judged
            if (!judged.accepted && failure == null) failure = judged
        }
        failure ?: last
    }

    /** 告知服务端本客户端已上线。官方在启动时调用且忽略失败，这里同样不阻断主流程。 */
    suspend fun notifyStart(): Boolean = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("base_info", WeChatProtocol.buildBaseInfo(CHANNEL_VERSION))
        }
        post("/ilink/bot/msg/notifystart", body, authorized = true)?.body != null
    }

    /** 取输入状态票据。失败返回 null，调用方跳过「正在输入」即可。 */
    suspend fun typingTicket(userId: String, contextToken: String): String? =
        withContext(Dispatchers.IO) {
            val body = buildJsonObject {
                put("ilink_user_id", userId)
                put("context_token", contextToken)
                put("base_info", WeChatProtocol.buildBaseInfo(CHANNEL_VERSION))
            }
            val response = post("/ilink/bot/getconfig", body, authorized = true)
                ?: return@withContext null
            response.body?.get("typing_ticket")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
        }

    /** status：1 正在输入，2 取消。 */
    suspend fun sendTyping(userId: String, ticket: String, status: Int): Boolean =
        withContext(Dispatchers.IO) {
            val body = buildJsonObject {
                put("ilink_user_id", userId)
                put("typing_ticket", ticket)
                put("status", status)
                put("base_info", WeChatProtocol.buildBaseInfo(CHANNEL_VERSION))
            }
            post("/ilink/bot/sendtyping", body, authorized = true)?.body != null
        }

    private fun post(path: String, body: JsonObject, authorized: Boolean): WeChatApiResult? {
        val request = Request.Builder()
            .url(baseUrl + path)
            .applyHeaders(authorized)
            .post(body.toString().toRequestBody(JSON))
            .build()
        return execute(request)
    }

    private fun get(host: String, path: String): WeChatApiResult? {
        val request = Request.Builder()
            .url(host + path)
            .header("iLink-App-Id", APP_ID)
            .header("iLink-App-ClientVersion", APP_CLIENT_VERSION)
            .get()
            .build()
        return execute(request)
    }

    /**
     * 公共请求头。登录前的 POST 也带 AuthorizationType 与 X-WECHAT-UIN，
     * 只有 Authorization 是登录后才有的。
     */
    private fun Request.Builder.applyHeaders(authorized: Boolean): Request.Builder = apply {
        header("Content-Type", "application/json")
        header("iLink-App-Id", APP_ID)
        header("iLink-App-ClientVersion", APP_CLIENT_VERSION)
        header("AuthorizationType", "ilink_bot_token")
        header("X-WECHAT-UIN", WeChatProtocol.randomUin())
        if (authorized) token?.let { header("Authorization", "Bearer $it") }
    }

    private fun execute(request: Request): WeChatApiResult? = runCatching {
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            WeChatApiResult(
                code = response.code,
                body = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull(),
            )
        }
    }.getOrNull()

    companion object {
        private const val APP_ID = "bot"
        private val JSON = "application/json; charset=utf-8".toMediaType()

        /**
         * 客户端版本，作为 `base_info.channel_version` 上报。
         * 跟官方插件保持同一个段位：服务端可能会按客户端版本做兼容或门槛判断，
         * 上报我们自己很小的 App 版本号没有好处。
         */
        const val CHANNEL_VERSION = "2.4.10"

        /** 官方按 0x00MMNNPP 编码成十进制字符串塞进 iLink-App-ClientVersion。 */
        val APP_CLIENT_VERSION: String = WeChatProtocol.clientVersion(2, 4, 10)

        /** 长轮询窗口约 35 秒，读超时留余量，否则每轮都被本地掐断。 */
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(50, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()

        private fun encode(value: String): String =
            java.net.URLEncoder.encode(value, "UTF-8")
    }
}

/** iLink 协议的纯函数部分：请求体构造、应答解析、文本分片。全部可单测。 */
object WeChatProtocol {

    const val DEFAULT_HOST = "ilinkai.weixin.qq.com"
    const val DEFAULT_BASE_URL = "https://ilinkai.weixin.qq.com"

    /** 微信侧对单条文本的保守上限，超过就切开发。 */
    const val MAX_TEXT = 2000

    private val json = Json { ignoreUnknownKeys = true }

    fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return DEFAULT_BASE_URL
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed
        else "https://$trimmed"
    }

    /** X-WECHAT-UIN：随机 uint32 的十进制字符串再做 base64。每次请求重新生成。 */
    fun randomUin(random: Random = Random.Default): String {
        val value = random.nextInt().toLong() and 0xFFFF_FFFFL
        return Base64.getEncoder().encodeToString(value.toString().toByteArray(Charsets.UTF_8))
    }

    fun clientVersion(major: Int, minor: Int, patch: Int): String =
        (((major and 0xFF) shl 16) or ((minor and 0xFF) shl 8) or (patch and 0xFF)).toString()

    fun clientId(random: Random = Random.Default): String {
        val suffix = (0 until 8).map { HEX[random.nextInt(HEX.length)] }.joinToString("")
        return "qiqi-weixin:${System.currentTimeMillis()}-$suffix"
    }

    fun buildBaseInfo(channelVersion: String): JsonObject = buildJsonObject {
        put("channel_version", channelVersion)
        put("bot_agent", "QiQi/$channelVersion")
    }

    fun buildQrCodeBody(localTokens: List<String>): JsonObject = buildJsonObject {
        put(
            "local_token_list",
            JsonArray(localTokens.filter { it.isNotBlank() }.take(10).map { JsonPrimitive(it) }),
        )
    }

    fun buildUpdatesBody(cursor: String, channelVersion: String): JsonObject = buildJsonObject {
        put("get_updates_buf", cursor)
        put("base_info", buildBaseInfo(channelVersion))
    }

    fun buildSendBody(
        toUserId: String,
        contextToken: String,
        text: String,
        channelVersion: String,
        clientId: String,
        messageState: Int = STATE_FINISH,
    ): JsonObject = buildJsonObject {
        put(
            "msg",
            buildJsonObject {
                // 出站消息的 from 由服务端按 bot 身份填，客户端传空
                put("from_user_id", "")
                put("to_user_id", toUserId)
                put("client_id", clientId)
                put("message_type", 2)
                put("message_state", messageState)
                put("context_token", contextToken)
                put(
                    "item_list",
                    JsonArray(
                        listOf(
                            buildJsonObject {
                                put("type", 1)
                                put("text_item", buildJsonObject { put("text", text) })
                            }
                        )
                    ),
                )
            },
        )
        put("base_info", buildBaseInfo(channelVersion))
    }

    /** 消息状态：1 生成中，2 完成。 */
    const val STATE_GENERATING = 1
    const val STATE_FINISH = 2

    /**
     * 按 2000 字符切分，优先在空行、换行、空格处断开，避免把一句话劈成两半。
     * 太靠前的断点（不足一半长度）不用，否则每片都会被切得很碎。
     */
    fun splitText(text: String, limit: Int = MAX_TEXT): List<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.length <= limit) return listOf(trimmed)

        val chunks = mutableListOf<String>()
        var rest = trimmed
        while (rest.length > limit) {
            val window = rest.substring(0, limit)
            val cut = listOf(window.lastIndexOf("\n\n"), window.lastIndexOf('\n'), window.lastIndexOf(' '))
                .firstOrNull { it > limit / 2 } ?: -1
            val end = if (cut > 0) cut else limit
            val piece = rest.substring(0, end).trimEnd()
            if (piece.isNotEmpty()) chunks += piece
            rest = rest.substring(end).trimStart()
        }
        if (rest.isNotEmpty()) chunks += rest
        return chunks
    }

    /**
     * 判定一次 sendmessage 的结果。
     *
     * 实证（官方 issue #261 / #264 / #278 / #322）：只有响应里带 `message_id` 才算
     * 真正投递到微信客户端；只回 `{"ret":0}` 表示服务端收下了请求但没进下行队列，
     * 微信侧永远看不到。这条判定是分清「微信侧限制」与「我们写错」的关键。
     */
    fun judgeSend(code: Int, body: JsonObject?): WeChatSendResult {
        if (code !in 200..299) return WeChatSendResult(false, false, "HTTP $code")
        if (body == null) return WeChatSendResult(false, false, "HTTP $code 非 JSON 响应")
        val ret = body["ret"]?.jsonPrimitive?.longOrNull
        val errcode = body["errcode"]?.jsonPrimitive?.longOrNull
        val errmsg = body["errmsg"]?.jsonPrimitive?.contentOrNull
        if ((ret != null && ret != 0L) || (errcode != null && errcode != 0L)) {
            val parts = mutableListOf("HTTP $code")
            if (ret != null) parts += "ret=$ret"
            if (errcode != null) parts += "errcode=$errcode"
            if (!errmsg.isNullOrBlank()) parts += errmsg
            return WeChatSendResult(false, false, parts.joinToString(" "))
        }
        val messageId = body["message_id"]?.jsonPrimitive?.contentOrNull
        return if (messageId.isNullOrBlank()) {
            WeChatSendResult(true, false, "ret=0 但无 message_id")
        } else {
            WeChatSendResult(true, true, "message_id=$messageId")
        }
    }

    fun parseQrStatus(body: JsonObject): WeChatQrStatus {
        val status = body["status"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val redirectHost = body["redirect_host"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val credentials = if (status == "confirmed") {
            val token = body["bot_token"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (token.isBlank()) {
                null
            } else {
                WeChatCredentials(
                    token = token,
                    botId = body["ilink_bot_id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    userId = body["ilink_user_id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    baseUrl = normalizeBaseUrl(
                        body["baseurl"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    ),
                )
            }
        } else {
            null
        }
        return WeChatQrStatus(status, redirectHost, credentials)
    }

    fun parseUpdates(body: JsonObject): WeChatBatch {
        val ret = body["ret"]?.jsonPrimitive?.longOrNull ?: 0L
        val errcode = body["errcode"]?.jsonPrimitive?.longOrNull ?: 0L
        val cursor = body["get_updates_buf"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val messages = body["msgs"]?.jsonArray?.mapNotNull { parseMessage(it.jsonObject) }.orEmpty()
        return WeChatBatch(
            cursor = cursor,
            messages = messages,
            // -14 = session timeout，只能重新扫码
            sessionExpired = ret == -14L || errcode == -14L,
        )
    }

    fun parseMessage(obj: JsonObject): WeChatMessage? {
        // message_type：1 用户，2 bot。自己发出去的消息也会回到上行流，必须跳过。
        val type = obj["message_type"]?.jsonPrimitive?.intOrNull ?: 1
        if (type == 2) return null
        // message_state：1 = 生成中。只处理完成态，避免拿到半截文本重复回复
        if (obj["message_state"]?.jsonPrimitive?.intOrNull == 1) return null
        val from = obj["from_user_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val contextToken = obj["context_token"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (from.isBlank() || contextToken.isBlank()) return null

        val text = StringBuilder()
        var hasMedia = false
        obj["item_list"]?.jsonArray?.forEach { element ->
            val item = element.jsonObject
            when (item["type"]?.jsonPrimitive?.intOrNull) {
                1 -> text.append(
                    item["text_item"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull.orEmpty(),
                )
                else -> hasMedia = true
            }
        }
        val body = text.toString().trim()
        if (body.isEmpty() && !hasMedia) return null
        return WeChatMessage(
            fromUserId = from,
            text = body,
            contextToken = contextToken,
            messageId = obj["message_id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            hasMedia = hasMedia,
        )
    }

    /** 测试与调试用：把 JSON 文本解析成对象，失败返回 null。 */
    fun parseObject(raw: String): JsonObject? =
        runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()

    private const val HEX = "0123456789abcdef"
}
