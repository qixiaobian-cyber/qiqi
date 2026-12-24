package com.qiqi.agent.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.qiqi.agent.provider.ProviderProtocol
import com.qiqi.agent.provider.ProviderProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/** nanoMuse 形象工作室可用的图像服务商与模型。 */
data class FaceModelOption(
    val providerId: String,
    val providerName: String,
    val model: String,
    val protocol: ProviderProtocol,
) {
    val label: String get() = "$providerName · $model"
}

/**
 * 形象工作室使用用户已配置的图像模型。
 *
 * OpenAI 兼容服务使用 `/images/generations` 与 `/images/edits`；Gemini 使用原生
 * `generateContent`；百炼使用 DashScope 的 `multimodal-generation` 原生接口。
 */
object FaceImageGen {
    private const val PREFS = "qiqi_face_studio"
    private const val KEY_PROVIDER = "provider_id"
    private const val KEY_MODEL = "model"

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    fun imageModels(providers: List<ProviderProfile>): List<FaceModelOption> =
        providers.asSequence()
            .filter { it.enabled && it.baseUrl.isNotBlank() && it.allKeys.isNotEmpty() }
            .filter { it.protocol == ProviderProtocol.OPENAI || it.protocol == ProviderProtocol.GEMINI }
            .flatMap { provider ->
                provider.modelProfiles.asSequence()
                    .filter(::looksLikeImageModel)
                    .filterNot { provider.protocol == ProviderProtocol.GEMINI && it.name.startsWith("imagen", true) }
                    .map { model -> FaceModelOption(provider.id, provider.name, model.name, provider.protocol) }
            }
            .toList()

    fun looksLikeImageModel(model: com.qiqi.agent.provider.ModelProfile): Boolean =
        model.supportsImageGeneration

    fun savedSelection(context: Context): Pair<String?, String?> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getString(KEY_PROVIDER, null) to prefs.getString(KEY_MODEL, null)
    }

    fun saveSelection(context: Context, providerId: String, model: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_PROVIDER, providerId)
            .putString(KEY_MODEL, model)
            .apply()
    }

    fun clearSelection(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_PROVIDER)
            .remove(KEY_MODEL)
            .apply()
    }

    suspend fun generate(provider: ProviderProfile, model: String, prompt: String): Bitmap =
        withContext(Dispatchers.IO) {
            when {
                speaksDashScope(provider.baseUrl) -> generateDashScope(provider, model, prompt)
                provider.protocol == ProviderProtocol.GEMINI -> gemini(provider, model, prompt, null)
                else -> openAiGenerate(provider, model, prompt)
            }
        }

    suspend fun edit(
        provider: ProviderProfile,
        model: String,
        reference: Bitmap,
        prompt: String,
    ): Bitmap = withContext(Dispatchers.IO) {
        when {
            speaksDashScope(provider.baseUrl) -> editDashScope(provider, model, reference, prompt)
            provider.protocol == ProviderProtocol.GEMINI -> gemini(provider, model, prompt, reference)
            else -> openAiEdit(provider, model, reference, prompt)
        }
    }

    private fun openAiGenerate(provider: ProviderProfile, model: String, prompt: String): Bitmap {
        val body = JSONObject()
            .put("model", model)
            .put("prompt", prompt)
            .put("n", 1)
            .put("size", "1024x1024")
            .put("response_format", "b64_json")
            .toString()
            .toRequestBody(JSON)
        val json = executeJson(provider, provider.baseUrl.trimEnd('/') + "/images/generations", body)
        return decodeDataImage(json)
    }

    private fun openAiEdit(
        provider: ProviderProfile,
        model: String,
        reference: Bitmap,
        prompt: String,
    ): Bitmap {
        val png = pngBytes(reference)
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("model", model)
            .addFormDataPart("prompt", prompt)
            .addFormDataPart("n", "1")
            .addFormDataPart("size", "1024x1024")
            .addFormDataPart("response_format", "b64_json")
            .addFormDataPart("image", "reference.png", png.toRequestBody(PNG))
            .build()
        val json = executeJson(provider, provider.baseUrl.trimEnd('/') + "/images/edits", body)
        return decodeDataImage(json)
    }

    private fun gemini(provider: ProviderProfile, model: String, prompt: String, reference: Bitmap?): Bitmap {
        val parts = JSONArray()
        if (reference != null) {
            parts.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", "image/png")
                        .put("data", Base64.encodeToString(pngBytes(reference), Base64.NO_WRAP)),
                ),
            )
        }
        parts.put(JSONObject().put("text", prompt))
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            .put(
                "generationConfig",
                JSONObject().put("responseModalities", JSONArray().put("TEXT").put("IMAGE")),
            )
            .toString()
            .toRequestBody(JSON)
        val url = provider.baseUrl.trimEnd('/') + "/models/${model.removePrefix("models/")}:generateContent"
        val json = executeJson(provider, url, body)
        val candidates = json.optJSONArray("candidates")
        val responseParts = candidates?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts")
            ?: throw IllegalStateException(json.optString("promptFeedback").ifBlank { "Gemini 没有返回图片" })
        for (i in 0 until responseParts.length()) {
            val inline = responseParts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
            val b64 = inline.optString("data")
            if (b64.isNotBlank()) return decode(Base64.decode(b64, Base64.DEFAULT))
        }
        val text = (0 until responseParts.length()).mapNotNull {
            responseParts.optJSONObject(it)?.optString("text")?.takeIf(String::isNotBlank)
        }.joinToString(" ")
        throw IllegalStateException(text.ifBlank { "Gemini 没有返回图片" })
    }

    private fun generateDashScope(provider: ProviderProfile, model: String, prompt: String): Bitmap {
        val parameters = JSONObject().put("size", "1024*1024").put("watermark", false)
        if (model.startsWith("qwen-image")) parameters.put("prompt_extend", false)
        val content = JSONArray().put(JSONObject().put("text", prompt))
        return callDashScope(provider, model, content, parameters, "生成")
    }

    private fun editDashScope(
        provider: ProviderProfile,
        model: String,
        reference: Bitmap,
        prompt: String,
    ): Bitmap {
        val newerModel = model.startsWith("qwen-image-3") || model.startsWith("wan") || model.contains("edit")
        val editModel = if (newerModel) model else "qwen-image-edit-max"
        val parameters = if (model.startsWith("qwen-image-3") || model.startsWith("wan")) {
            JSONObject().put("size", "1024*1024").put("prompt_extend", false).put("watermark", false)
        } else {
            JSONObject().put("n", 1).put("watermark", false)
        }
        val content = JSONArray()
            .put(
                JSONObject().put(
                    "image",
                    "data:image/png;base64,${Base64.encodeToString(pngBytes(reference), Base64.NO_WRAP)}",
                ),
            )
            .put(JSONObject().put("text", prompt))
        return callDashScope(provider, editModel, content, parameters, "改图")
    }

    private fun callDashScope(
        provider: ProviderProfile,
        model: String,
        content: JSONArray,
        parameters: JSONObject,
        action: String,
    ): Bitmap {
        val host = provider.baseUrl.substringBefore("/compatible-mode")
            .substringBefore("/api/v1")
            .trimEnd('/')
        val body = JSONObject()
            .put("model", model)
            .put(
                "input",
                JSONObject().put(
                    "messages",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("content", content),
                    ),
                ),
            )
            .put("parameters", parameters)
            .toString()
            .toRequestBody(JSON)
        val request = baseRequest(provider, "$host/api/v1/services/aigc/multimodal-generation/generation")
            .post(body)
            .build()
        val json = executeJson(request, action)
        val url = json.optJSONObject("output")?.optJSONArray("choices")?.optJSONObject(0)
            ?.optJSONObject("message")?.optJSONArray("content")?.optJSONObject(0)?.optString("image")
            ?.takeIf(String::isNotBlank)
            ?: throw IllegalStateException(json.optString("message").ifBlank { "$action 没有返回图片" })
        val download = Request.Builder().url(url).get().build()
        http.newCall(download).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("图片下载失败（${response.code}）")
            return decode(response.body?.bytes() ?: throw IllegalStateException("图片内容为空"))
        }
    }

    private fun executeJson(provider: ProviderProfile, url: String, body: RequestBody): JSONObject =
        executeJson(baseRequest(provider, url).post(body).build(), "生成图片")

    private fun executeJson(request: Request, action: String): JSONObject =
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = runCatching {
                    JSONObject(text).optJSONObject("error")?.optString("message")
                        ?: JSONObject(text).optString("message")
                }.getOrNull().orEmpty()
                throw IllegalStateException(message.ifBlank { "${action}失败（HTTP ${response.code}）：${text.take(200)}" })
            }
            runCatching { JSONObject(text) }
                .getOrElse { throw IllegalStateException("${action}响应不是合法 JSON") }
        }

    private fun baseRequest(provider: ProviderProfile, url: String): Request.Builder {
        val key = provider.allKeys.firstOrNull().orEmpty()
        return Request.Builder()
            .url(url)
            .apply {
                if (provider.protocol == ProviderProtocol.GEMINI) header("x-goog-api-key", key)
                else header("Authorization", "Bearer $key")
                provider.headers.forEach { (name, value) -> header(name, value) }
            }
    }

    private fun decodeDataImage(json: JSONObject): Bitmap {
        val item = json.optJSONArray("data")?.optJSONObject(0)
            ?: throw IllegalStateException("服务商没有返回图片")
        val b64 = item.optString("b64_json")
        if (b64.isNotBlank()) return decode(Base64.decode(b64, Base64.DEFAULT))
        val url = item.optString("url")
        if (url.isBlank()) throw IllegalStateException("返回里既没有图片数据也没有地址")
        val request = Request.Builder().url(url).get().build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("图片下载失败（${response.code}）")
            return decode(response.body?.bytes() ?: throw IllegalStateException("图片内容为空"))
        }
    }

    private fun speaksDashScope(baseUrl: String): Boolean =
        baseUrl.contains("aliyuncs.com", ignoreCase = true) || baseUrl.contains("dashscope", ignoreCase = true)

    private fun pngBytes(bitmap: Bitmap): ByteArray = ByteArrayOutputStream().use { output ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        output.toByteArray()
    }

    private fun decode(bytes: ByteArray): Bitmap =
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw IllegalStateException("图片解码失败")

    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val PNG = "image/png".toMediaType()
}

/** 自定义风格的选项名；选中它时用用户自己填写的风格描述。 */
const val CUSTOM_FACE_STYLE = "自定义风格"

/** 不指定风格：由模型根据形象描述自行判断。 */
const val AUTO_FACE_STYLE = ""

/** nanoMuse Android 形象工作室的风格，外加真人写实一类。chibi=true 时用 Q 版措辞。 */
enum class FaceStyle(val id: String, val label: String, val phrase: String, val chibi: Boolean = true) {
    MUSE(
        "muse", "3D 玩偶",
        "cute 3D character render in the style of a collectible vinyl toy, soft matte materials " +
            "with subtle sheen, rounded simplified forms, big friendly eyes, soft studio lighting " +
            "with gentle shadows, pastel accents",
    ),
    FLAT("flat", "扁平插画", "flat vector illustration, soft pastel colours, clean simple shapes, subtle shading"),
    CLAY("clay", "3D 黏土", "3D clay render, soft studio lighting, matte rounded forms, gentle colours"),
    WATERCOLOR("watercolor", "水彩", "gentle watercolour painting, soft edges, light paper texture"),
    PIXEL("pixel", "像素", "crisp pixel art, limited palette, clean silhouette"),
    LINE("line", "线条", "minimal line drawing with two accent colours on cream, confident strokes"),
    STICKER("sticker", "贴纸", "glossy sticker style, thick white outline, bold saturated colours"),
    REALISTIC("realistic", "真人写实", "photorealistic portrait of a real person, lifelike anatomy and proportions, natural skin texture, detailed eyes and hair, soft natural light", chibi = false),
    PHOTO("photo", "真实摄影", "real photograph shot on a DSLR, true-to-life colours, natural lighting, sharp detail, shallow depth of field", chibi = false),
    LIFESTYLE("lifestyle", "生活纪实", "candid documentary photograph, everyday real-life setting, natural window light, unposed, subtle film tones", chibi = false),
    CINEMA("cinema", "电影质感", "cinematic film still, dramatic lighting, anamorphic lens, subtle film grain, rich colour grading", chibi = false),
    RENDER3D("render3d", "3D 写实", "realistic 3D render, physically based materials, detailed textures and shading, studio lighting", chibi = false),
    ;

    companion object {
        fun byLabel(label: String): FaceStyle? = entries.firstOrNull { it.label == label }
    }
}

/**
 * 生成适合小尺寸头像显示的近景主体像；只有用户明确要求全身时才按全身构图。
 *
 * stylePhrase 为空表示不指定风格，由模型按描述自行判断；chibi=null 用中性措辞（自定义风格用）。
 */
fun faceCandidatePrompt(
    description: String,
    stylePhrase: String,
    index: Int,
    chibi: Boolean? = true,
): String {
    val variation = when (index % 4) {
        0 -> "a calm, natural expression"
        1 -> "a gentle, confident expression"
        2 -> "a warm, slightly playful expression"
        else -> "a thoughtful, relaxed expression"
    }
    val subject = description.trim().trimEnd('.', '。', '!', '！', ',', '，')
    val stylePart = if (stylePhrase.isBlank()) "" else "$stylePhrase. "
    val subjectLead = if (chibi == true) "A charming character avatar based on: " else "A faithful portrait avatar based on: "
    val wantsFullBody = Regex("全身|从头到脚|full[- ]body|full[- ]length", RegexOption.IGNORE_CASE)
        .containsMatchIn(description)
    val framing = if (wantsFullBody) {
        "Full-body portrait, head to toe visible, centered with a small margin; preserve the described proportions and outfit."
    } else {
        when (chibi) {
            true -> "Close-up head-and-shoulders mascot portrait; make the head and face large, clear, and readable at small icon size."
            false -> "Head-and-shoulders portrait with lifelike proportions; keep the face clearly visible and the primary focus."
            null -> "Square profile-avatar portrait; choose a close-up or upper-body crop that best fits the described subject, with the face or defining feature clearly readable at small icon size."
        }
    }
    return "$subjectLead$subject. $stylePart$framing $variation. " +
        "Keep the described identity, hair, clothing, age, and details faithful; do not invent accessories, props, or outfit changes. " +
        "Centered composition, simple clean background, softly lit, one subject only. " +
        "No text, no watermark, no border."
}

/** 按 nanoMuse 规则锁住角色外观，只改变姿势和道具。 */
fun faceMoodPrompt(mood: FaceMood): String {
    val keep = "Keep this exact character — same face, colours, outfit, art style, proportions, " +
        "framing, camera angle and pure white background. Change only the pose and props described. "
    return keep + when (mood) {
        FaceMood.WORKING -> "It now wears over-ear headphones and sits typing on a small open laptop in front of it, focused and content, a faint glow from the screen on its face."
        FaceMood.WAITING -> "It now holds a small glowing crystal ball in both hands at chest height and gazes into it with wide curious eyes, waiting for an answer."
        FaceMood.HAPPY -> "It is now celebrating, hugging a big glowing yellow five-pointed star, eyes closed with a wide smile. Same white background; no confetti, no night sky, no extra decoration."
        FaceMood.ERROR -> "It now looks sheepish and apologetic, a small sweat drop beside its head, one hand behind its head, shoulders slightly raised."
        FaceMood.IDLE -> "No change."
    }
}
