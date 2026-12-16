package com.qiqi.agent.im

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** 一次扫码绑定任务：task_id 用来查结果，key 用来解凭据密文。 */
data class QqBindTask(val taskId: String, val key: String)

/** 轮询结果。[status] 2 = 已完成，3 = 已过期。 */
data class QqBindResult(
    val status: Int,
    val appId: String,
    val encryptedSecret: String,
    val userOpenId: String?,
)

/**
 * QQ 机器人扫码绑定。
 *
 * 走 QQ 官方给第三方 Agent 的扫码通道（`q.qq.com/lite` 两个接口）：
 * 1. `create_bind_task` 领任务，自己生成 32 字节 AES 密钥随请求带上；
 * 2. 把 `connect.html?task_id=…` 交给浏览器，页面再拉起 QQ，用户在 QQ 里选机器人确认；
 * 3. 轮询 `poll_bind_result`，完成后拿 `bot_appid` 与密文，用第 1 步的密钥解出 AppSecret。
 *
 * 密钥只在本进程内存在，不上报任何第三方；AppSecret 解出来直接进加密偏好。
 */
class QqQrLogin(private val client: OkHttpClient = defaultClient()) {

    private val json = Json { ignoreUnknownKeys = true }

    /** 领一个绑定任务。失败时抛异常，由调用方转成页面提示。 */
    suspend fun createTask(): QqBindTask = withContext(Dispatchers.IO) {
        val key = generateKey()
        val response = post("create_bind_task", buildJsonObject { put("key", key) })
        val data = response.data()
        val taskId = data["task_id"]?.jsonPrimitive?.contentOrNull
        if (taskId.isNullOrBlank()) throw IllegalStateException("QQ 没有返回绑定任务")
        QqBindTask(taskId = taskId, key = key)
    }

    /** 查一次扫码结果。网络失败时抛异常，由轮询方决定是否继续。 */
    suspend fun poll(taskId: String): QqBindResult = withContext(Dispatchers.IO) {
        val response = post("poll_bind_result", buildJsonObject { put("task_id", taskId) })
        val data = response.data()
        QqBindResult(
            status = data["status"]?.jsonPrimitive?.intOrNull ?: STATUS_NONE,
            appId = data["bot_appid"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            encryptedSecret = data["bot_encrypt_secret"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            userOpenId = data["user_openid"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
        )
    }

    private fun JsonObject.data(): JsonObject {
        val code = this["retcode"]?.jsonPrimitive?.intOrNull
        if (code != 0) throw IllegalStateException("QQ 扫码接口返回失败（$code）")
        return this["data"]?.jsonObject ?: throw IllegalStateException("QQ 扫码接口返回格式不对")
    }

    private fun post(endpoint: String, body: JsonObject): JsonObject {
        val request = Request.Builder()
            .url("https://$HOST/lite/$endpoint")
            .post(body.toString().toRequestBody(JSON))
            .build()
        val text = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("QQ 扫码接口 HTTP ${response.code}")
            response.body?.string().orEmpty()
        }
        if (text.isBlank()) throw IllegalStateException("QQ 扫码接口返回空响应")
        return json.parseToJsonElement(text).jsonObject
    }

    companion object {
        private const val HOST = "q.qq.com"
        private const val SOURCE = "qiqi"
        private val JSON = "application/json; charset=utf-8".toMediaType()

        const val STATUS_NONE = 0
        const val STATUS_PENDING = 1
        const val STATUS_COMPLETED = 2
        const val STATUS_EXPIRED = 3

        /** 官方二维码有效期；过期就重新领一个任务。 */
        const val TASK_TIMEOUT_MS = 300_000L

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()

        private fun generateKey(): String {
            val bytes = ByteArray(32)
            SecureRandom().nextBytes(bytes)
            return Base64.getEncoder().encodeToString(bytes)
        }

        /** 浏览器打开这个地址，页面会再拉起 QQ。 */
        fun connectUrl(taskId: String): String =
            "https://$HOST/qqbot/openclaw/connect.html" +
                "?task_id=${encode(taskId)}&source=${encode(SOURCE)}&_wv=2"

        private fun encode(value: String): String =
            java.net.URLEncoder.encode(value, "UTF-8")

        /**
         * 解出 AppSecret。
         *
         * 官方密文布局是 `12 字节 IV + ciphertext + 16 字节 GCM tag`，
         * 而 JCE 的 GCM 解密要求把 tag 接在密文末尾一起喂给 doFinal，
         * 所以这里只切掉前 12 字节 IV，剩下的原样传进去。
         */
        fun decryptSecret(encryptedBase64: String, keyBase64: String): String? = runCatching {
            val keyBytes = Base64.getDecoder().decode(keyBase64)
            if (keyBytes.size != 32) return null
            val data = Base64.getDecoder().decode(encryptedBase64)
            // 至少要 IV(12) + 一个分组 + tag(16)
            if (data.size <= 28) return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(128, data.copyOfRange(0, 12)),
            )
            val plain = cipher.doFinal(data.copyOfRange(12, data.size))
            val secret = String(plain, Charsets.UTF_8).trim()
            secret.ifBlank { null }
        }.getOrNull()
    }
}
