package com.qiqi.agent.im

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** 一条从 IM 收到的文本消息，已归一化成与渠道无关的形状。 */
data class ImIncoming(
    val channelId: String,
    /** 渠道内会话标识：Telegram 是 chat_id，QQ 是用户 openid。 */
    val conversationId: String,
    /** 显示名，仅用于日志与状态提示。 */
    val senderLabel: String,
    val text: String,
    /** 渠道侧要回引用用的消息 id（QQ 必填，Telegram 可空）。 */
    val messageId: String = "",
)

/** 一批更新与「下一批从哪开始」。 */
data class TelegramBatch(
    val messages: List<ImIncoming>,
    /** 已确认消费到的 update_id + 1；没有更新时保持原值。 */
    val nextOffset: Long,
)

/**
 * Telegram Bot API 客户端。
 *
 * 用 getUpdates 长轮询而不是 webhook：手机上没有固定公网地址，长轮询不需要
 * 任何入站端口，纯本地就能跑。代价是必须有一个常驻协程，由 [ImService] 负责。
 */
class TelegramClient(
    private val token: String,
    private val client: OkHttpClient = defaultClient(),
) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * 拉一批新消息。
     *
     * 一并返回 `nextOffset`：图片、语音这类非文本消息不会进入 [messages]，
     * 但它们的 update_id 必须照样越过，否则下一轮又会拉回来，永远停在同一条上。
     */
    suspend fun getUpdates(offset: Long, timeoutSec: Int = 25): TelegramBatch =
        withContext(Dispatchers.IO) {
            val body = buildJsonObject {
                put("offset", offset)
                put("timeout", timeoutSec)
                put("allowed_updates", JsonArray(listOf(JsonPrimitive("message"))))
            }
            val response = post("getUpdates", body)
                ?: return@withContext TelegramBatch(emptyList(), offset)
            if (!response.bool("ok")) return@withContext TelegramBatch(emptyList(), offset)
            val result = response["result"]?.jsonArray
                ?: return@withContext TelegramBatch(emptyList(), offset)

            var next = offset
            val messages = result.mapNotNull { element ->
                val update = element.jsonObject
                update["update_id"]?.jsonPrimitive?.longOrNull?.let { next = it + 1 }
                val message = update["message"]?.jsonObject ?: return@mapNotNull null
                val text = message["text"]?.jsonPrimitive?.contentOrNull
                if (text.isNullOrBlank()) return@mapNotNull null
                val chat = message["chat"]?.jsonObject ?: return@mapNotNull null
                val chatId = chat["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                val from = message["from"]?.jsonObject
                val label = from?.get("username")?.jsonPrimitive?.contentOrNull
                    ?: from?.get("first_name")?.jsonPrimitive?.contentOrNull
                    ?: chatId.toString()
                ImIncoming(
                    channelId = ImChannel.TELEGRAM.id,
                    conversationId = chatId.toString(),
                    senderLabel = label,
                    text = text,
                    messageId = message["message_id"]?.jsonPrimitive?.longOrNull?.toString().orEmpty(),
                )
            }
            TelegramBatch(messages, next)
        }

    /** 发一条文本回复。返回是否成功。 */
    suspend fun sendMessage(chatId: String, text: String): Boolean =
        withContext(Dispatchers.IO) {
            val body = buildJsonObject {
                put("chat_id", chatId)
                put("text", text.take(MAX_TEXT))
                // 不用 Markdown：模型输出里的下划线、星号经常把整条消息变成解析失败
                put("disable_web_page_preview", true)
            }
            val response = post("sendMessage", body) ?: return@withContext false
            response.bool("ok")
        }

    /** 校验 token 是否可用，返回 bot 用户名；失败返回 null。 */
    suspend fun me(): String? = withContext(Dispatchers.IO) {
        val response = post("getMe", buildJsonObject {}) ?: return@withContext null
        if (!response.bool("ok")) return@withContext null
        response["result"]?.jsonObject?.get("username")?.jsonPrimitive?.contentOrNull
    }

    /** Telegram 的 ok 是 JSON 布尔值，不能当字符串比。 */
    private fun JsonObject.bool(key: String): Boolean =
        this[key]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false

    private fun post(method: String, body: JsonObject): JsonObject? {
        val request = Request.Builder()
            .url("$BASE_URL/bot$token/$method")
            .post(body.toString().toRequestBody(JSON))
            .build()
        return runCatching {
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (text.isBlank()) return@use null
                runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            }
        }.getOrNull()
    }

    companion object {
        private const val BASE_URL = "https://api.telegram.org"
        private const val MAX_TEXT = 4000
        private val JSON = "application/json; charset=utf-8".toMediaType()

        /** 长轮询要等满 timeout，readTimeout 必须比它长，否则每次都被掐断。 */
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()

        /** 校验 token 形状：`123456:ABC-DEF...`，避免明显写错还去请求。 */
        fun looksValid(token: String): Boolean =
            Regex("^\\d+:[A-Za-z0-9_-]{30,}$").matches(token.trim())
    }
}
