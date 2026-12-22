package com.qiqi.agent.voice

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** 语音服务的目录发现；OpenAI 兼容与 Breeze 的返回结构不同，解析全部走 kotlinx.serialization。 */
class VoiceCatalogClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    data class Result<T>(val value: T? = null, val error: String? = null)

    suspend fun fetchModels(profile: VoiceProviderProfile): Result<List<VoiceModelOption>> =
        fetch(profile, profile.modelsPath) { root ->
            when (profile.protocol) {
                VoiceApiProtocol.BREEZE -> parseBreezeModels(root)
                VoiceApiProtocol.OPENAI -> parseModels(root)
            }
        }

    suspend fun fetchVoices(profile: VoiceProviderProfile): Result<List<VoiceOption>> {
        if (profile.voicesPath.isBlank()) {
            return Result(error = "未填写音色接口；该服务没有统一的音色发现标准，请直接填写音色 ID")
        }
        return fetch(profile, profile.voicesPath) { root ->
            when (profile.protocol) {
                VoiceApiProtocol.BREEZE -> parseBreezeVoices(root)
                VoiceApiProtocol.OPENAI -> parseVoices(root)
            }
        }
    }

    /** 识别供应商的模型拉取：默认 GET /models，鉴权按各供应商自己的请求头发。 */
    suspend fun fetchSpeechModels(profile: SpeechProviderProfile): Result<List<VoiceModelOption>> =
        fetchRaw(profile.baseUrl, profile.modelsPath, profile) { root -> parseModels(root) }

    private suspend fun <T> fetchRaw(
        base: String,
        path: String,
        profile: SpeechProviderProfile,
        parse: (JsonElement) -> T,
    ): Result<T> = withContext(Dispatchers.IO) {
        val normalized = base.trim().trimEnd('/')
        if (normalized.isBlank()) return@withContext Result(error = "先填写识别服务地址")
        val request = Request.Builder()
            .url(endpoint(normalized, path.ifBlank { "/models" }))
            .get()
            .apply {
                profile.headers.filterKeys { it.isNotBlank() }.forEach { (name, value) -> header(name, value) }
                val key = profile.apiKey.trim()
                if (key.isNotEmpty() && profile.apiKeyHeader.isNotBlank()) {
                    header(profile.apiKeyHeader, profile.apiKeyPrefix + key)
                }
            }
            .build()
        try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result(error = "目录请求失败（${response.code}）${body.take(200)}")
                }
                val root = runCatching { json.parseToJsonElement(body) }.getOrElse {
                    return@withContext Result(error = "目录返回的不是 JSON")
                }
                runCatching { parse(root) }.fold(
                    onSuccess = { Result(value = it) },
                    onFailure = { Result(error = "目录返回格式无法识别" ) },
                )
            }
        } catch (error: Exception) {
            val host = runCatching { java.net.URI(request.url.toString()).host }.getOrNull()
            val reason = if (error is java.net.UnknownHostException && host != null) {
                "无法解析主机 $host，请检查识别服务地址是否写错"
            } else {
                error.message ?: "网络异常"
            }
            Result(error = "连不上目录服务：$reason")
        }
    }

    private suspend fun <T> fetch(
        profile: VoiceProviderProfile,
        path: String,
        parse: (JsonElement) -> T,
    ): Result<T> = withContext(Dispatchers.IO) {
        val base = profile.baseUrl.trim().trimEnd('/')
        if (base.isBlank()) return@withContext Result(error = "先填写服务地址")
        val request = Request.Builder()
            .url(endpoint(base, path))
            .get()
            .apply { applyHeaders(this, profile) }
            .build()
        try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result(error = "目录请求失败（${response.code}）${body.take(200)}")
                }
                val root = runCatching { json.parseToJsonElement(body) }.getOrElse {
                    return@withContext Result(error = "目录返回的不是 JSON")
                }
                runCatching { parse(root) }.fold(
                    onSuccess = { Result(value = it) },
                    onFailure = { Result(error = "目录返回格式无法识别") },
                )
            }
        } catch (error: Exception) {
            // 只报主机名，DNS 失败时一眼能看出地址写错（少一个字母就解析不了）
            val host = runCatching { java.net.URI(request.url.toString()).host }.getOrNull()
            val reason = if (error is java.net.UnknownHostException && host != null) {
                "无法解析主机 $host，请检查服务地址是否写错"
            } else {
                error.message ?: "网络异常"
            }
            Result(error = "连不上目录服务：$reason")
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        /** OpenAI 兼容的 /models：data 数组，元素是 id / name。 */
        internal fun parseModels(root: JsonElement): List<VoiceModelOption> {
            val array = root.arrayOf("data", "models", "items") ?: return emptyList()
            return parseModelArray(array)
        }

        /** Breeze 的 /v1/models 直接返回数组，元素是 model_id / name。 */
        internal fun parseBreezeModels(root: JsonElement): List<VoiceModelOption> {
            val array = (root as? JsonArray) ?: root.arrayOf("data", "models", "items") ?: return emptyList()
            return parseModelArray(array)
        }

        internal fun parseVoices(root: JsonElement): List<VoiceOption> {
            val array = root.arrayOf("data", "voices", "items") ?: return emptyList()
            return parseVoiceArray(array)
        }

        /** Breeze 的 /v1/voices 返回 {voices: [...]}，元素是 voice_id / name / language_code。 */
        internal fun parseBreezeVoices(root: JsonElement): List<VoiceOption> {
            val array = root.arrayOf("voices", "data", "items") ?: return emptyList()
            return parseVoiceArray(array)
        }

        private fun parseModelArray(array: JsonArray): List<VoiceModelOption> = buildList {
            array.forEach { item ->
                val obj = item as? JsonObject
                val id = obj?.str("id", "model_id", "model", "name")?.ifBlank { null }
                    ?: (item as? JsonPrimitive)?.content?.trim()?.ifBlank { null }
                    ?: return@forEach
                add(VoiceModelOption(id, obj.str("name", "display_name", "model_id", "id").ifBlank { id }))
            }
        }.distinctBy { it.id }

        private fun parseVoiceArray(array: JsonArray): List<VoiceOption> = buildList {
            array.forEach { item ->
                val obj = item as? JsonObject ?: return@forEach
                val id = obj.str("voice_id", "id", "voice", "name")
                if (id.isBlank()) return@forEach
                val label = obj.str("name", "display_name", "label", "voice", "voice_id", "id").ifBlank { id }
                val locale = obj.str("locale", "language_code", "language", "lang")
                val description = listOf(
                    obj.str("description", "gender", "style"),
                    obj.stringArray("tags").take(2).joinToString(" / "),
                ).filter { it.isNotBlank() }.joinToString(" · ")
                add(VoiceOption(id, label, locale, description))
            }
        }.distinctBy { it.id }

        fun endpoint(baseUrl: String, path: String): String {
            val normalized = baseUrl.trim().trimEnd('/')
            if (path.startsWith("http://") || path.startsWith("https://")) return path
            val normalizedPath = path.trim()
            if (normalizedPath.isBlank()) return normalized
            if (normalized.endsWith(normalizedPath)) return normalized
            val relative = normalizedPath.trimStart('/')
            // 地址已经带 /v1 而路径也以 /v1 开头时，不重复拼成 /v1/v1/...
            val firstSegment = relative.substringBefore('/')
            if (firstSegment.isNotEmpty() && normalized.endsWith("/$firstSegment")) {
                val rest = relative.removePrefix(firstSegment).trimStart('/')
                return if (rest.isBlank()) normalized else "$normalized/$rest"
            }
            return "$normalized/$relative"
        }

        fun applyHeaders(builder: Request.Builder, profile: VoiceProviderProfile) {
            profile.headers.filterKeys { it.isNotBlank() }.forEach { (name, value) ->
                builder.header(name, value)
            }
            val key = profile.apiKey.trim()
            if (key.isNotEmpty() && profile.apiKeyHeader.isNotBlank()) {
                builder.header(profile.apiKeyHeader, profile.apiKeyPrefix + key)
            }
        }

        private fun JsonElement.arrayOf(vararg names: String): JsonArray? {
            val obj = this as? JsonObject ?: return null
            return names.firstNotNullOfOrNull { obj[it] as? JsonArray }
        }

        private fun JsonObject?.str(vararg names: String): String =
            this?.let { obj ->
                names.firstNotNullOfOrNull { name ->
                    (obj[name] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotBlank() }
                }
            }.orEmpty()

        private fun JsonObject.stringArray(name: String): List<String> =
            (this[name] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content?.takeIf(String::isNotBlank) }.orEmpty()
    }
}
