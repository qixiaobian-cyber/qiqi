package com.qiqi.agent.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.RectF
import com.qiqi.agent.provider.ProviderProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

/** DashScope Wan image-to-video used by nanoMuse's avatar motion generator. */
object FaceMotionGen {
    sealed interface Progress {
        data object Uploading : Progress
        data object Submitted : Progress
        data class Running(val elapsedSeconds: Int) : Progress
        data object Downloading : Progress
    }

    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .build()
    }

    fun supports(provider: ProviderProfile): Boolean =
        provider.baseUrl.contains("aliyuncs.com", ignoreCase = true) ||
            provider.baseUrl.contains("dashscope", ignoreCase = true)

    suspend fun imageToVideo(
        provider: ProviderProfile,
        model: String,
        image: Bitmap,
        prompt: String,
        onProgress: (Progress) -> Unit,
    ): ByteArray = withContext(Dispatchers.IO) {
        if (!supports(provider)) throw IOException("形象动作视频目前接入百炼 DashScope Wan 模型")
        val apiKey = provider.allKeys.firstOrNull()?.takeIf(String::isNotBlank)
            ?: throw IOException("视频服务商没有可用的 API Key")
        val host = provider.baseUrl.substringBefore("/compatible-mode")
            .substringBefore("/api/v1").trimEnd('/').removeSuffix("/v1")
        val modelId = videoModelFor(model)
        onProgress(Progress.Uploading)
        val imageUrl = uploadFrame(host, apiKey, modelId, pngBytes(fitFrame(image)))
        val taskId = submit(host, apiKey, modelId, imageUrl, prompt)
        onProgress(Progress.Submitted)
        val resultUrl = poll(host, apiKey, taskId, onProgress)
        onProgress(Progress.Downloading)
        http.newCall(Request.Builder().url(resultUrl).get().build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("视频下载失败（HTTP ${response.code}）")
            response.body?.bytes()?.takeIf { it.isNotEmpty() } ?: throw IOException("视频服务返回空文件")
        }
    }

    internal fun videoModelFor(model: String): String {
        val normalized = model.trim().ifBlank { "wan2.2-i2v-flash" }
        if (!normalized.startsWith("wan", ignoreCase = true)) return normalized
        return when {
            normalized.startsWith("wan2.7", ignoreCase = true) ->
                if (normalized.contains("i2v", ignoreCase = true)) normalized else "wan2.7-i2v"
            normalized.contains("t2v", ignoreCase = true) -> normalized.replace("t2v", "i2v", ignoreCase = true)
            else -> normalized
        }
    }

    private fun uploadFrame(host: String, apiKey: String, model: String, png: ByteArray): String {
        val encodedModel = java.net.URLEncoder.encode(model, Charsets.UTF_8.name())
        val policyRequest = Request.Builder()
            .url("$host/api/v1/uploads?action=getPolicy&model=$encodedModel")
            .header("Authorization", "Bearer $apiKey")
            .get()
            .build()
        val policy = http.newCall(policyRequest).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException(apiError("首帧上传凭据获取失败", response.code, text))
            JSONObject(text).optJSONObject("data") ?: throw IOException("视频服务没有返回首帧上传凭据")
        }
        val name = "qiqi-face-${UUID.randomUUID()}.png"
        val objectKey = policy.getString("upload_dir") + "/" + name
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("OSSAccessKeyId", policy.getString("oss_access_key_id"))
            .addFormDataPart("Signature", policy.getString("signature"))
            .addFormDataPart("policy", policy.getString("policy"))
            .addFormDataPart("x-oss-object-acl", policy.optString("x_oss_object_acl", "private"))
            .addFormDataPart("x-oss-forbid-overwrite", policy.optString("x_oss_forbid_overwrite", "true"))
            .addFormDataPart("key", objectKey)
            .addFormDataPart("file", name, png.toRequestBody("image/png".toMediaType()))
            .build()
        http.newCall(Request.Builder().url(policy.getString("upload_host")).post(form).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("首帧上传失败（HTTP ${response.code}）")
        }
        return "oss://$objectKey"
    }

    private fun isWan(model: String) = model.startsWith("wan", ignoreCase = true)

    private fun isWan27(model: String) = model.startsWith("wan2.7", ignoreCase = true)

    internal fun durationFor(model: String, seconds: Int): Int? = when {
        model.startsWith("wan2.2") -> null
        model.startsWith("wan2.5") -> if (seconds <= 7) 5 else 10
        isWan(model) -> seconds.coerceIn(2, 15)
        else -> seconds.coerceIn(4, 15)
    }

    internal fun buildBody(model: String, imageUrl: String, prompt: String, seconds: Int = 4): JsonObject {
        val media = buildJsonArray { add(buildJsonObject { put("type", "first_frame"); put("url", imageUrl) }) }
        val input = buildJsonObject {
            put("prompt", prompt)
            if (isWan27(model) || !isWan(model)) put("media", media) else put("img_url", imageUrl)
        }
        val parameters = buildJsonObject {
            put("watermark", false)
            put(
                "resolution",
                when {
                    isWan27(model) -> "720P"
                    isWan(model) -> if (model.startsWith("wan2.2")) "480P" else "720P"
                    else -> "768P"
                },
            )
            durationFor(model, seconds)?.let { put("duration", it) }
        }
        return buildJsonObject {
            put("model", model)
            put("input", input)
            put("parameters", parameters)
        }
    }

    private fun submit(host: String, apiKey: String, model: String, imageUrl: String, prompt: String): String {
        val body = buildBody(model, imageUrl, prompt)
            .toString()
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url("$host/api/v1/services/aigc/video-generation/video-synthesis")
            .header("Authorization", "Bearer $apiKey")
            .header("X-DashScope-Async", "enable")
            .header("X-DashScope-OssResourceResolve", "enable")
            .post(body)
            .build()
        return http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException(apiError("视频任务提交失败", response.code, text))
            JSONObject(text).optJSONObject("output")?.optString("task_id")
                ?.takeIf(String::isNotBlank) ?: throw IOException("视频服务没有返回任务编号")
        }
    }

    private suspend fun poll(
        host: String,
        apiKey: String,
        taskId: String,
        onProgress: (Progress) -> Unit,
    ): String {
        val started = System.currentTimeMillis()
        while (true) {
            delay(10_000L)
            val request = Request.Builder()
                .url("$host/api/v1/tasks/$taskId")
                .header("Authorization", "Bearer $apiKey")
                .get()
                .build()
            val json = http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw IOException(apiError("视频任务查询失败", response.code, text))
                JSONObject(text)
            }
            val output = json.optJSONObject("output") ?: JSONObject()
            when (output.optString("task_status")) {
                "SUCCEEDED" -> return output.optString("video_url").takeIf(String::isNotBlank)
                    ?: throw IOException("完成的视频任务没有返回文件地址")
                "FAILED", "CANCELED", "UNKNOWN" -> throw IOException(
                    output.optString("message").ifBlank { "视频任务${output.optString("task_status").lowercase()}" },
                )
            }
            val elapsed = ((System.currentTimeMillis() - started) / 1000L).toInt()
            onProgress(Progress.Running(elapsed))
            if (System.currentTimeMillis() - started > 12 * 60_000L) {
                throw IOException("视频任务等待超时，请稍后重试")
            }
        }
    }

    private fun apiError(prefix: String, code: Int, text: String): String {
        val detail = runCatching {
            val json = JSONObject(text)
            json.optString("message").ifBlank { json.optJSONObject("error")?.optString("message").orEmpty() }
        }.getOrNull().orEmpty()
        return "$prefix（HTTP $code）" + detail.takeIf(String::isNotBlank)?.let { "：$it" }.orEmpty()
    }

    private fun fitFrame(bitmap: Bitmap): Bitmap {
        val side = minOf(1024, maxOf(256, maxOf(bitmap.width, bitmap.height)))
        val fitted = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        Canvas(fitted).drawBitmap(bitmap, null, RectF(0f, 0f, side.toFloat(), side.toFloat()), null)
        return fitted
    }

    private fun pngBytes(bitmap: Bitmap): ByteArray = ByteArrayOutputStream().use { output ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        output.toByteArray()
    }
}
