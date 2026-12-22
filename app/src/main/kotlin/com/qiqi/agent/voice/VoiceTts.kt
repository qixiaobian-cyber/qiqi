package com.qiqi.agent.voice

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** 把当前选中的语音服务合成成音频字节；OpenAI 兼容与 Breeze 分别组请求。 */
object VoiceTts {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    data class Output(val bytes: ByteArray?, val error: String?)

    fun synthesize(text: String, settings: VoiceSettings): Output {
        val profile = settings.activeVoiceProvider
        return when (profile.protocol) {
            VoiceApiProtocol.BREEZE -> breeze(text, settings, profile)
            VoiceApiProtocol.OPENAI -> openAi(text, settings, profile)
        }
    }

    private fun openAi(text: String, settings: VoiceSettings, profile: VoiceProviderProfile): Output {
        if (profile.baseUrl.isBlank()) return Output(null, "没有填写语音服务地址")
        val url = VoiceCatalogClient.endpoint(profile.baseUrl, profile.speechPath)
        val body = JSONObject().apply {
            put("model", profile.model.ifBlank { "tts-1" })
            put("voice", profile.voice.ifBlank { "alloy" })
            put("input", text)
            put("response_format", profile.responseFormat.ifBlank { "mp3" })
            put("speed", settings.rate.toDouble().coerceIn(0.25, 4.0))
            if (profile.instructions.isNotBlank()) put("instructions", profile.instructions.trim())
        }
        return post(url, profile, body.toString())
    }

    private fun breeze(text: String, settings: VoiceSettings, profile: VoiceProviderProfile): Output {
        if (profile.baseUrl.isBlank()) return Output(null, "没有填写 Breeze 服务地址")
        if (profile.voice.isBlank()) return Output(null, "Breeze 需要先填写或拉取音色 ID（voice_id）")
        val path = profile.speechPath.ifBlank { "/v1/text-to-speech" }
        val url = "${VoiceCatalogClient.endpoint(profile.baseUrl, path).trimEnd('/')}/${profile.voice.trim()}"
        val voiceSettings = JSONObject().apply {
            put("speed", settings.rate.toDouble().coerceIn(0.5, 2.0))
        }
        val body = JSONObject().apply {
            put("text", text)
            if (profile.model.isNotBlank()) put("model_id", profile.model.trim())
            if (profile.instructions.isNotBlank()) put("instructions", profile.instructions.trim())
            put("voice_settings", voiceSettings)
        }
        val format = profile.responseFormat.ifBlank { "mp3" }
        val finalUrl = url + "?output_format=" + format
        return post(finalUrl, profile, body.toString())
    }

    private fun post(url: String, profile: VoiceProviderProfile, payload: String): Output {
        val request = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .apply { VoiceCatalogClient.applyHeaders(this, profile) }
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                val bytes = response.body?.bytes()
                if (!response.isSuccessful || bytes == null || bytes.isEmpty()) {
                    val text = bytes?.toString(Charsets.UTF_8)?.take(200).orEmpty()
                    Output(
                        null,
                        when (response.code) {
                            401, 403 -> "语音服务鉴权失败（${response.code}），检查 Key"
                            404 -> "语音服务地址不对（404）：$url"
                            else -> "语音合成失败（${response.code}）${if (text.isBlank()) "" else "：$text"}"
                        },
                    )
                } else {
                    Output(bytes, null)
                }
            }
        } catch (error: Exception) {
            Output(null, "连不上语音服务：${error.message ?: "网络异常"}")
        }
    }
}
