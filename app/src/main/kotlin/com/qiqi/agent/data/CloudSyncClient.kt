package com.qiqi.agent.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.addJsonObject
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
    /** 服务端给的备份配额；老服务端不返回时按 0 处理（表示未知）。 */
    val quotaBytes: Long = 0,
    val usedBytes: Long = 0,
)

/** 云端备份的元信息。 */
data class CloudSyncMeta(
    val version: Int,
    val updatedAt: Long,
    val size: Long,
)

/** 服务端下发的七站接入信息。 */
data class QizhanCredentials(
    val baseUrl: String,
    val apiKey: String,
    val model: String?,
    val username: String = "",
    val quota: Long = 0,
    val usedQuota: Long = 0,
)

/** 云端代发的一条提醒：文案由 Bot 提前写好，服务器只负责准时交出。 */
data class CloudNotice(
    val id: String,
    val fireAt: Long,
    val title: String,
    val body: String,
    val sessionId: String = "",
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

    /** 注册要邮箱验证码——验证码由七站发出，这里只是转发请求。 */
    /**
     * 请求发验证码。
     *
     * 服务端是异步发的（七站发信要十几秒，同步等会被网关超时），
     * 这里拿到 job 号后轮询结果，直到发出或超时。
     */
    suspend fun sendCode(email: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = buildJsonObject { put("email", email.trim()) }
            val request = Request.Builder()
                .url("${requireBase()}/v1/auth/send-code")
                .post(body.toString().toRequestBody(JSON_MEDIA))
                .build()
            val job = http.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(errorText(text, "发送失败（HTTP ${resp.code}）"))
                json.parseToJsonElement(text).jsonObject["job"]
                    ?.jsonPrimitive?.contentOrNull.orEmpty()
            }
            if (job.isBlank()) return@runCatching  // 老服务端同步返回，直接当成功

            // 轮询：最多等 40 秒
            repeat(40) {
                kotlinx.coroutines.delay(1_000)
                val status = checkCodeJob(job)
                when (status.first) {
                    "sent" -> return@runCatching
                    "failed" -> error(status.second ?: "验证码发送失败")
                }
            }
            error("验证码发送超时，请稍后重试")
        }
    }

    /** 查发码任务状态，返回 (state, error)。 */
    private fun checkCodeJob(job: String): Pair<String, String?> {
        val request = Request.Builder()
            .url("${requireBase()}/v1/auth/code-status?job=$job")
            .get()
            .build()
        return runCatching {
            http.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@runCatching "sending" to null
                val obj = json.parseToJsonElement(text).jsonObject
                val state = obj["state"]?.jsonPrimitive?.contentOrNull ?: "sending"
                val err = obj["error"]?.jsonPrimitive?.contentOrNull
                state to err
            }
        }.getOrDefault("sending" to null)
    }

    suspend fun register(email: String, password: String, code: String): Result<CloudAccount> =
        auth("register", email, password, code)

    /** 绑定已有的七站账号：用七站的用户名密码登录，本地建同邮箱账号。 */
    suspend fun linkQizhan(
        email: String,
        password: String,
        qzUsername: String,
        qzPassword: String,
    ): Result<CloudAccount> = withContext(Dispatchers.IO) {
        runCatching {
            val base = requireBase()
            val body = buildJsonObject {
                put("email", email.trim())
                put("password", password)
                put("qzUsername", qzUsername.trim())
                put("qzPassword", qzPassword)
            }
            val request = Request.Builder()
                .url("$base/v1/auth/link-qizhan")
                .post(body.toString().toRequestBody(JSON_MEDIA))
                .build()
            http.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(errorText(text, "绑定失败（HTTP ${resp.code}）"))
                val obj = json.parseToJsonElement(text).jsonObject
                val token = obj["token"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val userId = obj["userId"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val userEmail = obj["email"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (token.isBlank() || userId.isBlank()) error("服务端返回缺少 token")
                configure(base, token, userId, userEmail)
                CloudAccount(userId = userId, email = userEmail)
            }
        }
    }

    suspend fun login(email: String, password: String): Result<CloudAccount> =
        auth("login", email, password)

    private suspend fun auth(
        path: String,
        email: String,
        password: String,
        code: String? = null,
    ): Result<CloudAccount> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = baseUrl
                require(base.isNotBlank()) { "先填服务器地址" }
                val body = buildJsonObject {
                    put("email", email.trim())
                    put("password", password)
                    if (code != null) put("code", code.trim())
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
                    CloudAccount(
                        userId = userId,
                        email = userEmail,
                        quotaBytes = obj["quotaBytes"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                        usedBytes = obj["usedBytes"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                    )
                }
            }
        }

    /** 重新拉账号信息（主要为了刷新已用配额）。 */
    suspend fun me(): Result<CloudAccount> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("${requireBase()}/v1/auth/me")
                .header("Authorization", "Bearer ${requireToken()}")
                .get()
                .build()
            http.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(errorText(text, "查询失败（HTTP ${resp.code}）"))
                val obj = json.parseToJsonElement(text).jsonObject
                CloudAccount(
                    userId = obj["userId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    email = obj["email"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    quotaBytes = obj["quotaBytes"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                    usedBytes = obj["usedBytes"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                )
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

    /**
     * 把提醒交给服务器代发。
     *
     * 只上传「什么时候发」与「发什么」，文案已经由 Bot 提前写好；
     * 服务器不调模型、不生成内容，只在到点时把这几行字交回手机。
     */
    suspend fun putNotices(notices: List<CloudNotice>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (notices.isEmpty()) return@runCatching 0
            val body = buildJsonObject {
                putJsonArray("notices") {
                    notices.forEach { notice ->
                        addJsonObject {
                            put("id", notice.id)
                            put("fireAt", notice.fireAt)
                            put("title", notice.title)
                            put("body", notice.body)
                            put("sessionId", notice.sessionId)
                        }
                    }
                }
            }
            postJson("${requireBase()}/v1/notices/put", body)
            notices.size
        }
    }

    suspend fun deleteNotices(ids: List<String>): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (ids.isEmpty()) return@runCatching
            val body = buildJsonObject {
                putJsonArray("ids") { ids.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
            }
            postJson("${requireBase()}/v1/notices/delete", body)
        }
    }

    /** 告诉服务器这些已经弹出过了，不用再给我补。 */
    suspend fun ackNotices(ids: List<String>): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (ids.isEmpty()) return@runCatching
            val body = buildJsonObject {
                putJsonArray("ids") { ids.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
            }
            postJson("${requireBase()}/v1/notices/ack", body)
        }
    }

    /**
     * 拉取 [since] 之后到 [until] 之前应该弹的提醒。
     *
     * 手机开机/重装/系统清掉闹钟后，用这段时间窗把漏掉的补上。
     */
    suspend fun dueNotices(since: Long, until: Long): Result<List<CloudNotice>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url("${requireBase()}/v1/notices?since=$since&until=$until")
                    .header("Authorization", "Bearer ${requireToken()}")
                    .get()
                    .build()
                http.newCall(request).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error(errorText(text, "拉取提醒失败（HTTP ${resp.code}）"))
                    val arr = json.parseToJsonElement(text).jsonObject["notices"]
                        as? kotlinx.serialization.json.JsonArray
                        ?: return@runCatching emptyList()
                    arr.mapNotNull { element ->
                        val obj = element.jsonObject
                        val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                        CloudNotice(
                            id = id,
                            fireAt = obj["fireAt"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                            title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                            body = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                            sessionId = obj["sessionId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        )
                    }
                }
            }
        }

    /** 取七站凭据：首次调用时服务端会替这个账号在七站建号并签发令牌。 */
    suspend fun qizhanCredentials(): Result<QizhanCredentials> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("${requireBase()}/v1/qizhan/credentials")
                .header("Authorization", "Bearer ${requireToken()}")
                .get()
                .build()
            http.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(errorText(text, "取七站凭据失败（HTTP ${resp.code}）"))
                val obj = json.parseToJsonElement(text).jsonObject
                val baseUrl = obj["baseUrl"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val apiKey = obj["apiKey"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (baseUrl.isBlank() || apiKey.isBlank()) error("服务端没有返回七站凭据")
                QizhanCredentials(
                    baseUrl = baseUrl,
                    apiKey = apiKey,
                    model = obj["model"]?.jsonPrimitive?.contentOrNull,
                    username = obj["username"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    quota = obj["quota"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                    usedQuota = obj["usedQuota"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                )
            }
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
    }.getOrNull()?.takeIf { it.isNotBlank() }?.let(::localizeError) ?: fallback

    /**
     * 服务端已经把七站的英文报错翻过了，这里再兑一层。
     *
     * 因为服务端可能没更新、或者七站新增了没收录的文案——
     * 直接把英文推到用户面前是最差的体验。
     */
    private fun localizeError(msg: String): String {
        val text = msg.trim()
        ERROR_ZH.entries.firstOrNull { text.equals(it.key, ignoreCase = true) }
            ?.let { return it.value }
        ERROR_ZH.entries.firstOrNull { text.contains(it.key, ignoreCase = true) }
            ?.let { return it.value }
        return text
    }

    companion object {
        /**
         * 内置的七七后端服务器。
         *
         * 部署 server.py 后把这里换成实际地址（形如 http://IP:端口），
         * 所有用户装完即可直接注册登录与云同步，不用自己填。
         */
        const val DEFAULT_BASE_URL = "https://qiqi.go.altare.global"

        /** 七站的英文报错 → 中文。服务端已经翻过一层，这里再兑一层。 */
        private val ERROR_ZH = mapOf(
            "Email address is already in use" to "这个邮箱已经注册过了，直接登录",
            "Email is already in use" to "这个邮箱已经注册过了，直接登录",
            "Verification code is incorrect or has expired" to "验证码不对或已过期，请重新获取",
            "Email verification is enabled, please enter email address and verification code" to
                "请填邮箱和验证码",
            "Username is already taken" to "这个用户名已被占用",
            "Password must be at least 8 characters" to "密码至少 8 位",
            "Invalid email format" to "邮箱格式不对",
            "User registration is disabled" to "七站目前关闭了注册",
            "Too many requests" to "操作太频繁，请稍后再试",
            "Invalid token" to "七站令牌无效，请重新登录",
            "Username or password is incorrect, or user has been banned" to
                "七站的用户名或密码不对（或者账号已被封）",
            "Invalid username or password" to "七站的用户名或密码不对",
        )

        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private val ZIP_MEDIA = "application/zip".toMediaType()
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_TOKEN = "token"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_EMAIL = "email"
    }
}
