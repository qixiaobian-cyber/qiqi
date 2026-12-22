package com.qiqi.agent.voice

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** OpenAI 兼容语音服务的目录发现；音色接口是可选的，因为标准 API 没有统一约定。 */
class VoiceCatalogClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    data class Result<T>(val value: T? = null, val error: String? = null)

    suspend fun fetchModels(profile: VoiceProviderProfile): Result<List<VoiceModelOption>> =
        fetch(profile, profile.modelsPath, ::parseModels)

    suspend fun fetchVoices(profile: VoiceProviderProfile): Result<List<VoiceOption>> {
        if (profile.voicesPath.isBlank()) {
            return Result(error = "未填写音色接口；该服务没有统一的音色发现标准，请直接填写音色 ID")
        }
        return fetch(profile, profile.voicesPath, ::parseVoices)
    }

    private suspend fun <T> fetch(
        profile: VoiceProviderProfile,
        path: String,
        parse: (JSONObject) -> T,
    ): Result<T> = withContext(Dispatchers.IO) {
        val base = profile.baseUrl.trim().trimEnd('/')
        if (base.isBlank()) return@withContext Result(error = "先填写服务地址")
        val url = endpoint(base, path)
        val request = Request.Builder()
            .url(url)
            .get()
            .apply { applyHeaders(this, profile) }
            .build()
        try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result(error = "目录请求失败（${response.code}）${body.take(160)}")
                }
                val root = runCatching { JSONObject(body) }.getOrElse {
                    return@withContext Result(error = "目录返回的不是 JSON")
                }
                Result(value = parse(root))
            }
        } catch (error: Exception) {
            Result(error = "连不上目录服务：${error.message ?: "网络异常"}")
        }
    }

    companion object {
        internal fun parseModels(root: JSONObject): List<VoiceModelOption> {
            val array = root.optJSONArray("data") ?: root.optJSONArray("models") ?: root.optJSONArray("items") ?: JSONArray()
            return buildList {
                for (index in 0 until array.length()) {
                    val item = array.opt(index)
                    val obj = item as? JSONObject
                    val id = when {
                        obj != null -> obj.optString("id").ifBlank { obj.optString("name") }
                        item != null -> item.toString()
                        else -> ""
                    }.trim()
                    if (id.isNotBlank()) add(VoiceModelOption(id, obj?.optString("name").orEmpty().ifBlank { id }))
                }
            }.distinctBy { it.id }
        }

        internal fun parseVoices(root: JSONObject): List<VoiceOption> {
            val array = root.optJSONArray("data") ?: root.optJSONArray("voices") ?: root.optJSONArray("items") ?: JSONArray()
            return buildList {
                for (index in 0 until array.length()) {
                    val obj = array.optJSONObject(index) ?: continue
                    val id = firstNonBlank(obj, "id", "voice_id", "voice", "name")
                    if (id.isBlank()) continue
                    val label = firstNonBlank(obj, "name", "display_name", "label", "voice", "id")
                    val locale = firstNonBlank(obj, "locale", "language", "lang")
                    val description = firstNonBlank(obj, "description", "gender", "style")
                    add(VoiceOption(id, label, locale, description))
                }
            }.distinctBy { it.id }
        }

        fun endpoint(baseUrl: String, path: String): String {
            val normalized = baseUrl.trim().trimEnd('/')
            if (path.startsWith("http://") || path.startsWith("https://")) return path
            val normalizedPath = path.trim()
            if (normalizedPath.isBlank()) return normalized
            if (normalized.endsWith(normalizedPath)) return normalized
            return "$normalized/${normalizedPath.trimStart('/')}"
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

        private fun firstNonBlank(obj: JSONObject, vararg names: String): String =
            names.asSequence().map { obj.optString(it).trim() }.firstOrNull { it.isNotBlank() }.orEmpty()
    }
}
