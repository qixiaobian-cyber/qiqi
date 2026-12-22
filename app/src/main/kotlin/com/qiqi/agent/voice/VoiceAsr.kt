package com.qiqi.agent.voice

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

/** OpenAI 兼容的语音转写（/audio/transcriptions）；按当前选中的识别供应商发请求。 */
object VoiceAsr {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    data class Result(val text: String?, val error: String?)

    suspend fun transcribe(audio: File, settings: VoiceSettings): Result = withContext(Dispatchers.IO) {
        val profile = settings.activeSpeechProvider
        if (profile.baseUrl.isBlank()) return@withContext Result(null, "没有填写识别服务地址")
        val url = VoiceCatalogClient.endpoint(profile.baseUrl, profile.transcribePath.ifBlank { "/audio/transcriptions" })
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", audio.name, audio.asRequestBody("audio/mp4".toMediaType()))
            .addFormDataPart("model", profile.model.ifBlank { "whisper-1" })
            .apply {
                if (profile.language.isNotBlank()) addFormDataPart("language", profile.language.trim())
            }
            .build()
        val request = Request.Builder()
            .url(url)
            .apply {
                profile.headers.filterKeys { it.isNotBlank() }.forEach { (name, value) -> header(name, value) }
                val key = profile.apiKey.trim()
                if (key.isNotEmpty() && profile.apiKeyHeader.isNotBlank()) {
                    header(profile.apiKeyHeader, profile.apiKeyPrefix + key)
                }
            }
            .post(body)
            .build()
        try {
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result(
                        null,
                        when (response.code) {
                            401, 403 -> "识别服务鉴权失败（${response.code}），检查 Key"
                            404 -> "识别服务地址不对（404）：$url"
                            else -> "语音识别失败（${response.code}）${raw.take(160).let { if (it.isBlank()) "" else "：$it" }}"
                        },
                    )
                }
                val text = parseText(raw)
                if (text.isBlank()) Result(null, "识别服务没有返回文字") else Result(text, null)
            }
        } catch (error: Exception) {
            val host = runCatching { java.net.URI(url).host }.getOrNull()
            val reason = if (error is java.net.UnknownHostException && host != null) {
                "无法解析主机 $host，请检查识别服务地址是否写错"
            } else {
                error.message ?: "网络异常"
            }
            Result(null, "连不上识别服务：$reason")
        }
    }

    /** 兼容 {text} 与 {data:{text}} 两种常见返回。 */
    internal fun parseText(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        val root = runCatching { json.parseToJsonElement(trimmed) }.getOrNull() as? JsonObject ?: return trimmed
        (root["text"] as? JsonPrimitive)?.content?.let { if (it.isNotBlank()) return it.trim() }
        val data = root["data"] as? JsonObject
        (data?.get("text") as? JsonPrimitive)?.content?.let { if (it.isNotBlank()) return it.trim() }
        return trimmed
    }
}
