package com.qiqi.agent.voice

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** 按供应商协议执行语音转写：OpenAI multipart、天翼短语音 HTTP 或 Xing WebSocket。 */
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
        when (profile.protocol) {
            SpeechApiProtocol.OPENAI -> transcribeOpenAi(audio, profile)
            SpeechApiProtocol.TELEAI_SHORT -> transcribeTeleAiShort(audio, profile)
            SpeechApiProtocol.TELEAI_XING_STREAM -> transcribeTeleAiXing(audio, profile)
        }
    }

    private fun transcribeOpenAi(audio: File, profile: SpeechProviderProfile): Result {
        val url = VoiceCatalogClient.endpoint(profile.baseUrl, profile.transcribePath.ifBlank { "/audio/transcriptions" })
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", audio.name, audio.asRequestBody("audio/wav".toMediaType()))
            .addFormDataPart("model", profile.model.ifBlank { "whisper-1" })
            .apply { if (profile.language.isNotBlank()) addFormDataPart("language", profile.language.trim()) }
            .build()
        return executeHttp(url, profile, body)
    }

    private fun transcribeTeleAiShort(audio: File, profile: SpeechProviderProfile): Result {
        val pcm = readPcm16MonoWav(audio) ?: return Result(null, "录音格式不是 16 kHz 单声道 PCM WAV")
        if (pcm.size > 3 * 1024 * 1024) return Result(null, "录音超过天翼短语音接口大小限制，请缩短到一分钟内")
        val body = buildJsonObject {
            put("req_id", UUID.randomUUID().toString())
            put("audio_data", java.util.Base64.getEncoder().encodeToString(pcm))
            put("sample_rate", 16_000)
            put("enable_punc", true)
            put("enable_itn", true)
            put("enable_s2t", false)
        }.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val url = VoiceCatalogClient.endpoint(
            profile.baseUrl,
            profile.transcribePath.ifBlank { "/aipaas/voice/v1/asr/short" },
        )
        val response = executeHttpRaw(url, profile, body)
        if (response.raw == null) return Result(null, response.error ?: "天翼短语音请求失败")
        return parseTeleAiResult(response.raw)
    }

    private data class HttpRawResult(val raw: String? = null, val error: String? = null)

    private fun executeHttpRaw(url: String, profile: SpeechProviderProfile, body: RequestBody): HttpRawResult {
        val request = request(url, profile).post(body).build()
        try {
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return HttpRawResult(error = httpError(response.code, raw, url))
                }
                return HttpRawResult(raw = raw)
            }
        } catch (error: Exception) {
            return HttpRawResult(error = networkError(error, url))
        }
    }

    private fun executeHttp(url: String, profile: SpeechProviderProfile, body: RequestBody): Result {
        val request = request(url, profile).post(body).build()
        try {
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) return Result(null, httpError(response.code, raw, url))
                val text = parseText(raw)
                return if (text.isBlank()) Result(null, "识别服务没有返回文字") else Result(text, null)
            }
        } catch (error: Exception) {
            return Result(null, networkError(error, url))
        }
    }

    private fun request(url: String, profile: SpeechProviderProfile) = Request.Builder()
        .url(url)
        .apply {
            profile.headers.filterKeys { it.isNotBlank() }.forEach { (name, value) -> header(name, value) }
            val key = profile.apiKey.trim()
            if (key.isNotEmpty() && profile.apiKeyHeader.isNotBlank()) {
                header(profile.apiKeyHeader, profile.apiKeyPrefix + key)
            }
        }

    private suspend fun transcribeTeleAiXing(audio: File, profile: SpeechProviderProfile): Result {
        val pcm = readPcm16MonoWav(audio) ?: return Result(null, "录音格式不是 16 kHz 单声道 PCM WAV")
        val url = VoiceCatalogClient.endpoint(
            profile.baseUrl.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://"),
            profile.transcribePath.ifBlank { "/aipaas/voice/v1/xingAsrStreaming/llm-asr" },
        )
        val queue = LinkedBlockingQueue<String>()
        val request = request(url, profile).build()
        val socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                queue.offer(OPEN_MARKER)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                queue.offer(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                queue.offer("$FAIL_MARKER${response?.code ?: 0}:${t.message.orEmpty()}")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                queue.offer(CLOSED_MARKER)
            }
        })

        try {
            when (val opened = queue.poll(20, TimeUnit.SECONDS)) {
                OPEN_MARKER -> Unit
                null -> return Result(null, "天翼 Xing WebSocket 连接超时")
                else -> return Result(null, websocketError(opened))
            }
            val reqId = UUID.randomUUID().toString()
            val config = buildJsonObject {
                put("req_id", reqId)
                put("audio", buildJsonObject {
                    put("format", "pcm")
                    put("sample_rate", 16_000)
                    put("num_channels", 1)
                    put("bit_depth", 16)
                })
                put("option", buildJsonObject { put("smart_level", 0) })
            }.toString().toByteArray(Charsets.UTF_8)
            if (!socket.send(xingFrame(messageType = 1, serialization = 1, sequence = 1, payload = config).toByteString())) {
                return Result(null, "天翼 Xing WebSocket 配置发送失败")
            }
            val readyRaw = queue.poll(20, TimeUnit.SECONDS) ?: return Result(null, "天翼 Xing 识别服务没有确认就绪")
            websocketError(readyRaw)?.let { return Result(null, it) }
            val ready = parseXingResponse(readyRaw)
            if (ready.error != null) return Result(null, ready.error)
            if (ready.status != "ready") return Result(null, "天翼 Xing 识别服务未进入就绪状态：${ready.status}")

            var sequence = 2
            var offset = 0
            var resultText = linkedMapOf<Int, String>()
            while (offset < pcm.size) {
                val end = minOf(offset + STREAM_CHUNK_BYTES, pcm.size)
                val chunk = pcm.copyOfRange(offset, end)
                val sentAt = System.nanoTime()
                if (!socket.send(xingFrame(messageType = 2, serialization = 0, sequence = sequence++, payload = chunk).toByteString())) {
                    return Result(null, "天翼 Xing 音频发送中断")
                }
                offset = end
                val deadline = sentAt + TimeUnit.MILLISECONDS.toNanos(STREAM_CHUNK_MS.toLong())
                while (true) {
                    val remaining = deadline - System.nanoTime()
                    if (remaining <= 0) break
                    val response = queue.poll(remaining, TimeUnit.NANOSECONDS) ?: break
                    websocketError(response)?.let { return Result(null, it) }
                    val parsed = parseXingResponse(response)
                    if (parsed.error != null) return Result(null, parsed.error)
                    parsed.segments.forEach { (sn, text) -> if (text.isNotBlank()) resultText[sn] = text }
                }
            }
            while (true) {
                val response = queue.poll() ?: break
                websocketError(response)?.let { return Result(null, it) }
                val parsed = parseXingResponse(response)
                if (parsed.error != null) return Result(null, parsed.error)
                parsed.segments.forEach { (sn, text) -> if (text.isNotBlank()) resultText[sn] = text }
            }
            socket.send(xingFrame(messageType = 8, serialization = 0, sequence = sequence, payload = byteArrayOf()).toByteString())
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
            while (System.nanoTime() < deadline) {
                val response = queue.poll(2, TimeUnit.SECONDS) ?: continue
                websocketError(response)?.let { return Result(null, it) }
                val parsed = parseXingResponse(response)
                if (parsed.error != null) return Result(null, parsed.error)
                parsed.segments.forEach { (sn, text) -> if (text.isNotBlank()) resultText[sn] = text }
                if (parsed.status == "eos") break
                if (response == CLOSED_MARKER) break
            }
            val finalText = resultText.toSortedMap().values.joinToString("").trim()
            return if (finalText.isBlank()) Result(null, "天翼 Xing 识别服务没有返回文字") else Result(finalText, null)
        } catch (error: Exception) {
            return Result(null, networkError(error, url))
        } finally {
            socket.close(1000, "done")
        }
    }

    private fun xingFrame(messageType: Int, serialization: Int, sequence: Int, payload: ByteArray): ByteArray =
        ByteBuffer.allocate(12 + payload.size).order(ByteOrder.BIG_ENDIAN).apply {
            put(0x11)
            put(((messageType shl 4) or serialization).toByte())
            putShort(0)
            putInt(sequence)
            putInt(payload.size)
            put(payload)
        }.array()

    private data class XingResponse(
        val status: String = "",
        val segments: List<Pair<Int, String>> = emptyList(),
        val error: String? = null,
    )

    private fun parseXingResponse(raw: String): XingResponse {
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull() as? JsonObject
            ?: return XingResponse(error = "天翼 Xing 返回格式无法识别")
        val code = (root["code"] as? JsonPrimitive)?.content?.toIntOrNull()
        if (code != null && code != 10000) {
            val message = (root["message"] as? JsonPrimitive)?.content.orEmpty()
            return XingResponse(error = "天翼 Xing 识别失败（$code）${message.takeIf { it.isNotBlank() }?.let { "：$it" }.orEmpty()}")
        }
        val status = (root["res_status"] as? JsonPrimitive)?.content.orEmpty()
        val segments = ((root["result"] as? JsonObject)?.get("segments") as? JsonArray).orEmpty().mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val index = (obj["sn"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0
            val text = sequenceOf("smart_text", "refined_text", "raw_text")
                .mapNotNull { (obj[it] as? JsonPrimitive)?.content }
                .firstOrNull { it.isNotBlank() }.orEmpty()
            index to text
        }
        return XingResponse(status, segments)
    }

    private fun websocketError(raw: String): String? = when {
        raw.startsWith(FAIL_MARKER) -> "天翼 Xing WebSocket 连接失败：${raw.removePrefix(FAIL_MARKER)}"
        raw == CLOSED_MARKER -> "天翼 Xing WebSocket 提前关闭"
        raw == OPEN_MARKER -> null
        else -> null
    }

    private fun readPcm16MonoWav(file: File): ByteArray? = runCatching {
        val bytes = file.readBytes()
        if (bytes.size < 44 || String(bytes, 0, 4, Charsets.US_ASCII) != "RIFF" ||
            String(bytes, 8, 4, Charsets.US_ASCII) != "WAVE"
        ) return null
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var channels = 0
        var sampleRate = 0
        var bits = 0
        var dataOffset = -1
        var dataLength = 0
        var offset = 12
        while (offset + 8 <= bytes.size) {
            val tag = String(bytes, offset, 4, Charsets.US_ASCII)
            val length = buffer.getInt(offset + 4).coerceAtLeast(0)
            val body = offset + 8
            if (body + length > bytes.size) break
            when (tag) {
                "fmt " -> if (length >= 16) {
                    channels = buffer.getShort(body + 2).toInt() and 0xffff
                    sampleRate = buffer.getInt(body + 4)
                    bits = buffer.getShort(body + 14).toInt() and 0xffff
                }
                "data" -> {
                    dataOffset = body
                    dataLength = length
                    break
                }
            }
            offset = body + length + (length and 1)
        }
        if (channels != 1 || sampleRate != 16_000 || bits != 16 || dataOffset < 0) return null
        bytes.copyOfRange(dataOffset, dataOffset + dataLength)
    }.getOrNull()

    private fun httpError(code: Int, raw: String, url: String): String = when (code) {
        401, 403 -> "识别服务鉴权失败（$code），检查 Key"
        404 -> "识别服务地址不对（404）：$url"
        else -> "语音识别失败（$code）${raw.take(160).let { if (it.isBlank()) "" else "：$it" }}"
    }

    private fun networkError(error: Exception, url: String): String {
        val host = runCatching { java.net.URI(url).host }.getOrNull()
        val reason = if (error is java.net.UnknownHostException && host != null) {
            "无法解析主机 $host，请检查识别服务地址是否写错"
        } else {
            error.message ?: "网络异常"
        }
        return "连不上识别服务：$reason"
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

    /** 天翼短语音接口返回 result.sentences[].texts。 */
    internal fun parseTeleAiText(raw: String): String = parseTeleAiResult(raw).text.orEmpty()

    internal fun parseTeleAiResult(raw: String): Result {
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull() as? JsonObject
            ?: return Result(null, "天翼短语音返回格式无法识别")
        val code = (root["code"] as? JsonPrimitive)?.content?.toIntOrNull()
        if (code != null && code != 10000) {
            val message = (root["message"] as? JsonPrimitive)?.content.orEmpty()
            return Result(null, "天翼短语音识别失败（$code）${message.takeIf { it.isNotBlank() }?.let { "：$it" }.orEmpty()}")
        }
        val sentences = ((root["result"] as? JsonObject)?.get("sentences") as? JsonArray).orEmpty()
        val text = sentences.mapNotNull { item ->
            ((item as? JsonObject)?.get("texts") as? JsonPrimitive)?.content?.takeIf(String::isNotBlank)
        }.joinToString("").trim()
        return if (text.isBlank()) Result(null, "天翼短语音识别没有返回文字") else Result(text, null)
    }

    private const val OPEN_MARKER = "__qiqi_ws_open__"
    private const val CLOSED_MARKER = "__qiqi_ws_closed__"
    private const val FAIL_MARKER = "__qiqi_ws_fail__:"
    private const val STREAM_CHUNK_BYTES = 6_400
    private const val STREAM_CHUNK_MS = 200
}
