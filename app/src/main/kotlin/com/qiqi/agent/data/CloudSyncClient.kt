package com.qiqi.agent.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit

/** 云端账号信息。token 只存在加密存储里。 */
data class CloudAccount(
    val userId: String,
    val email: String,
)

/** 云端备份的元信息。 */
data class CloudSyncMeta(
    val version: Int,
    val updatedAt: Long,
    val size: Long,
)

/**
 * 云端同步客户端。
 *
 * 账号：注册 / 登录拿 Bearer token；同步：把本地备份 zip 原样推到服务器，
 * 换机时拉回来直接交给 [BackupManager.import]。
 *
 * 服务器地址由用户填（默认空）：不预置任何域名，装完不配就不联网。
 */
class CloudSyncClient(context: Context) {

    private val app = context.applicationContext
    private val plain = app.getSharedPreferences("qiqi_cloud", Context.MODE_PRIVATE)

    private val secure by lazy {
        val key = MasterKey.Builder(app)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            app,
            "qiqi_cloud_secrets",
            key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    /** 用户填过的地址优先，没填过用内置的默认服务器。 */
    var baseUrl: String
        get() = plain.getString(KEY_BASE_URL, null)?.takeIf { it.isNotBlank() }?.trimEnd('/')
            ?: DEFAULT_BASE_URL
        set(value) = plain.edit().putString(KEY_BASE_URL, value.trim().trimEnd('/')).apply()

    fun token(): String? = runCatching { secure.getString(KEY_TOKEN, null) }.getOrNull()

    fun account(): CloudAccount? {
        val userId = plain.getString(KEY_USER_ID, null) ?: return null
        val email = plain.getString(KEY_EMAIL, null) ?: return null
        return CloudAccount(userId, email)
    }

    /** 只改内存态，不发请求；服务器可用时用 [register] / [login]。 */
    fun clear() {
        plain.edit().remove(KEY_USER_ID).remove(KEY_EMAIL).apply()
        runCatching { secure.edit().remove(KEY_TOKEN).apply() }
    }

    fun configure(baseUrl: String, token: String, userId: String, email: String) {
        this.baseUrl = baseUrl
        plain.edit().putString(KEY_USER_ID, userId).putString(KEY_EMAIL, email).apply()
        runCatching { secure.edit().putString(KEY_TOKEN, token).apply() }
    }

    suspend fun register(email: String, password: String): Result<CloudAccount> =
        auth("register", email, password)

    suspend fun login(email: String, password: String): Result<CloudAccount> =
        auth("login", email, password)

    private suspend fun auth(path: String, email: String, password: String): Result<CloudAccount> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = baseUrl
                require(base.isNotBlank()) { "先填服务器地址" }
                val body = buildJsonObject {
                    put("email", email.trim())
                    put("password", password)
                }
                val request = Request.Builder()
                    .url("$base/v1/auth/$path")
                    .post(body.toString().toRequestBody(JSON_MEDIA))
                    .build()
                http.newCall(request).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        error(errorText(text, "请求失败（HTTP ${resp.code}）"))
                    }
                    val obj = json.parseToJsonElement(text).jsonObject
                    val token = obj["token"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val userId = obj["userId"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val userEmail = obj["email"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (token.isBlank() || userId.isBlank()) error("服务器返回缺少 token")
                    configure(base, token, userId, userEmail)
                    CloudAccount(userId, userEmail)
                }
            }
        }

    suspend fun meta(): Result<CloudSyncMeta> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("${requireBase()}/v1/sync/meta")
                .header("Authorization", "Bearer ${requireToken()}")
                .get()
                .build()
            http.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(errorText(text, "查询失败（HTTP ${resp.code}）"))
                val obj = json.parseToJsonElement(text).jsonObject
                CloudSyncMeta(
                    version = obj["version"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                    updatedAt = obj["updatedAt"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                    size = obj["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                )
            }
        }
    }

    /** 把本地备份 zip 推到云端，返回新版本号。 */
    suspend fun push(zip: ByteArray): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("${requireBase()}/v1/sync/push")
                .header("Authorization", "Bearer ${requireToken()}")
                .post(zip.toRequestBody(ZIP_MEDIA))
                .build()
            http.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(errorText(text, "上传失败（HTTP ${resp.code}）"))
                json.parseToJsonElement(text).jsonObject["version"]
                    ?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            }
        }
    }

    /** 拉云端备份 zip。 */
    suspend fun pull(): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("${requireBase()}/v1/sync/pull")
                .header("Authorization", "Bearer ${requireToken()}")
                .get()
                .build()
            http.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val text = resp.body?.string().orEmpty()
                    error(errorText(text, "下载失败（HTTP ${resp.code}）"))
                }
                resp.body?.byteStream()?.use { it.readBytes() } ?: error("响应为空")
            }
        }
    }

    /** 把 Telegram Bot Token 注册到云端网关（服务器替手机长轮询）。 */
    suspend fun registerTelegram(token: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = buildJsonObject {
                put("channel", "telegram")
                put("token", token.trim())
            }
            postJson("${requireBase()}/v1/im/register", body)
        }
    }

    suspend fun unregisterTelegram(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            postJson("${requireBase()}/v1/im/unregister", buildJsonObject { put("channel", "telegram") })
        }
    }

    /** 把模型配置推给云端：云端 IM 收到消息后直接用模型回复，手机不用开着。 */
    suspend fun uploadAgentConfig(
        baseUrl: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = buildJsonObject {
                put("baseUrl", baseUrl)
                put("apiKey", apiKey)
                put("model", model)
                put("systemPrompt", systemPrompt)
            }
            postJson("${requireBase()}/v1/im/agent-config", body)
        }
    }

    private fun postJson(url: String, body: kotlinx.serialization.json.JsonObject) {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${requireToken()}")
            .post(body.toString().toRequestBody(JSON_MEDIA))
            .build()
        http.newCall(request).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error(errorText(text, "请求失败（HTTP ${resp.code}）"))
        }
    }

    /** 把本地备份 zip 导出到字节数组（同步上传用）。 */
    fun exportZip(manager: BackupManager, options: BackupOptions): ByteArray {
        val out = ByteArrayOutputStream()
        manager.export(out, options)
        return out.toByteArray()
    }

    /** 把云端拉下来的 zip 交给 [BackupManager.import]。 */
    fun importZip(manager: BackupManager, zip: ByteArray) {
        manager.import(zip.inputStream())
    }

    private fun requireBase(): String = baseUrl.ifBlank { error("先填服务器地址") }

    private fun requireToken(): String = token()?.takeIf { it.isNotBlank() } ?: error("请先登录")

    private fun errorText(body: String, fallback: String): String = runCatching {
        json.parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.contentOrNull
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallback

    companion object {
        /**
         * 内置的七七后端服务器。
         *
         * 部署 server.py 后把这里换成实际地址（形如 http://IP:端口），
         * 所有用户装完即可直接注册登录与云同步，不用自己填。
         */
        const val DEFAULT_BASE_URL = "http://127.0.0.1:8080"

        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private val ZIP_MEDIA = "application/zip".toMediaType()
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_TOKEN = "token"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_EMAIL = "email"
    }
}
