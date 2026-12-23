package com.qiqi.agent.voice

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.UUID

/** 朗读引擎。 */
enum class VoiceEngine {
    SYSTEM,
    EDGE,
    OPENAI,
}

/** 第三方语音服务的接口协议；不同厂商的模型、音色和朗读接口并不通用。 */
enum class VoiceApiProtocol(val id: String, val label: String) {
    OPENAI("openai", "OpenAI 兼容"),
    BREEZE("breeze", "Breeze Developer API");

    companion object {
        fun from(id: String?): VoiceApiProtocol = entries.firstOrNull { it.id == id } ?: OPENAI
    }
}

enum class VoiceCallPhase {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    ERROR,
}

/** 语音输入识别方式：默认为 Android 系统识别。 */
enum class SpeechEngine {
    SYSTEM,
    OPENAI,
}

@Serializable
data class VoiceModelOption(val id: String, val label: String = id)

@Serializable
data class VoiceOption(
    val id: String,
    val label: String = id,
    val locale: String = "",
    val description: String = "",
)

/** 语音识别的独立协议；天翼短语音使用 PCM Base64，不走 OpenAI 的 multipart。 */
enum class SpeechApiProtocol(val id: String, val label: String) {
    OPENAI("openai", "OpenAI 兼容"),
    TELEAI_SHORT("teleai-short", "天翼短语音识别"),
    TELEAI_XING_STREAM("teleai-xing-stream", "天翼 Xing 实时识别");

    companion object {
        fun from(id: String?): SpeechApiProtocol = entries.firstOrNull { it.id == id } ?: OPENAI
    }
}

/**
 * 独立的语音识别服务配置。和 TTS 一样可以同时保存多家，
 * 每家的地址、Key、模型和语言互不覆盖。
 */
data class SpeechProviderProfile(
    val id: String,
    val name: String,
    val baseUrl: String,
    val protocol: SpeechApiProtocol = SpeechApiProtocol.OPENAI,
    val apiKey: String = "",
    val model: String = "whisper-1",
    val transcribePath: String = "/audio/transcriptions",
    val modelsPath: String = "/models",
    val apiKeyHeader: String = "Authorization",
    val apiKeyPrefix: String = "Bearer ",
    val headers: Map<String, String> = emptyMap(),
    val language: String = "zh",
    val models: List<VoiceModelOption> = emptyList(),
) {
    companion object {
        fun default(
            id: String = "default",
            name: String = "OpenAI 兼容转写",
        ) = SpeechProviderProfile(
            id = id,
            name = name,
            baseUrl = "https://api.openai.com/v1",
        )

        fun custom(index: Int) = default(
            id = UUID.randomUUID().toString(),
            name = "识别服务 $index",
        ).copy(baseUrl = "")

        fun teleai() = SpeechProviderProfile(
            id = UUID.randomUUID().toString(),
            name = "天翼 AI 短语音识别",
            baseUrl = "https://api-maas.teleai.com.cn",
            protocol = SpeechApiProtocol.TELEAI_SHORT,
            model = "2202011",
            transcribePath = "/aipaas/voice/v1/asr/short",
            modelsPath = "",
            apiKeyHeader = "Authorization",
            apiKeyPrefix = "Bearer ",
            language = "zh",
            models = listOf(VoiceModelOption("2202011", "短语音识别（60 秒内）")),
        )

        fun teleaiXingStreaming() = teleai().copy(
            id = UUID.randomUUID().toString(),
            name = "天翼 Xing-Audio4.0-ASR-Streaming",
            protocol = SpeechApiProtocol.TELEAI_XING_STREAM,
            model = "8005200076",
            transcribePath = "/aipaas/voice/v1/xingAsrStreaming/llm-asr",
            models = listOf(VoiceModelOption("8005200076", "Xing-Audio4.0-ASR-Streaming")),
        )

        fun xingAudioPreview() = SpeechProviderProfile(
            id = UUID.randomUUID().toString(),
            name = "Xing-Audio4.0-ASR（硅基流动）",
            baseUrl = "https://api.siliconflow.cn/v1",
            protocol = SpeechApiProtocol.OPENAI,
            model = "XingChenAGI/Xing-Audio4.0-ASR-Preview",
            transcribePath = "/audio/transcriptions",
            modelsPath = "",
            language = "zh",
            models = listOf(VoiceModelOption("XingChenAGI/Xing-Audio4.0-ASR-Preview")),
        )
    }

    fun withProtocol(next: SpeechApiProtocol): SpeechProviderProfile = when (next) {
        SpeechApiProtocol.OPENAI -> copy(
            protocol = next,
            baseUrl = if (baseUrl.contains("teleai.com.cn")) "https://api.openai.com/v1" else baseUrl,
            model = if (model == "2202011" || model == "8005200076") "whisper-1" else model,
            transcribePath = "/audio/transcriptions",
            modelsPath = "/models",
            apiKeyHeader = "Authorization",
            apiKeyPrefix = "Bearer ",
            models = emptyList(),
        )
        SpeechApiProtocol.TELEAI_SHORT -> copy(
            protocol = next,
            baseUrl = teleAiBaseUrl(baseUrl),
            model = "2202011",
            transcribePath = "/aipaas/voice/v1/asr/short",
            modelsPath = "",
            apiKeyHeader = "Authorization",
            apiKeyPrefix = "Bearer ",
            models = listOf(VoiceModelOption("2202011", "短语音识别（60 秒内）")),
        )
        SpeechApiProtocol.TELEAI_XING_STREAM -> copy(
            protocol = next,
            baseUrl = teleAiBaseUrl(baseUrl),
            model = "8005200076",
            transcribePath = "/aipaas/voice/v1/xingAsrStreaming/llm-asr",
            modelsPath = "",
            apiKeyHeader = "Authorization",
            apiKeyPrefix = "Bearer ",
            models = listOf(VoiceModelOption("8005200076", "Xing-Audio4.0-ASR-Streaming")),
        )
    }

    private fun teleAiBaseUrl(current: String): String {
        val base = current.trim().trimEnd('/')
        if (base.isBlank() || base.contains("openai.com")) return "https://api-maas.teleai.com.cn"
        return base.removeSuffix("/v1")
    }
}

/** 独立的 TTS 服务配置。不同服务的地址、模型、音色和凭据互不覆盖。 */
data class VoiceProviderProfile(
    val id: String,
    val name: String,
    val protocol: VoiceApiProtocol = VoiceApiProtocol.OPENAI,
    val baseUrl: String,
    val apiKey: String = "",
    val model: String = "tts-1",
    val voice: String = "alloy",
    val speechPath: String = "/audio/speech",
    val modelsPath: String = "/models",
    val voicesPath: String = "",
    val responseFormat: String = "mp3",
    val apiKeyHeader: String = "Authorization",
    val apiKeyPrefix: String = "Bearer ",
    val headers: Map<String, String> = emptyMap(),
    val instructions: String = "",
    val models: List<VoiceModelOption> = emptyList(),
    val voices: List<VoiceOption> = emptyList(),
) {
    companion object {
        fun default(
            id: String = "default",
            name: String = "OpenAI 兼容服务",
        ) = VoiceProviderProfile(
            id = id,
            name = name,
            baseUrl = "https://api.openai.com/v1",
        )

        fun custom(index: Int) = default(
            id = UUID.randomUUID().toString(),
            name = "语音服务 $index",
        ).copy(baseUrl = "")

        fun breeze() = VoiceProviderProfile(
            id = UUID.randomUUID().toString(),
            name = "Breeze Blue",
            protocol = VoiceApiProtocol.BREEZE,
            baseUrl = "https://api.breeze.blue",
            model = "breeze-tts-2",
            voice = "",
            speechPath = "/v1/text-to-speech",
            modelsPath = "/v1/models",
            voicesPath = "/v1/voices",
            responseFormat = "mp3",
            apiKeyHeader = "xi-api-key",
            apiKeyPrefix = "",
        )
    }

    fun withProtocol(next: VoiceApiProtocol): VoiceProviderProfile = when (next) {
        VoiceApiProtocol.BREEZE -> copy(
            protocol = next,
            baseUrl = if (baseUrl.isBlank() || baseUrl.contains("openai.com")) "https://api.breeze.blue" else baseUrl,
            model = if (model.isBlank() || model == "tts-1") "breeze-tts-2" else model,
            speechPath = "/v1/text-to-speech",
            modelsPath = "/v1/models",
            voicesPath = "/v1/voices",
            apiKeyHeader = "xi-api-key",
            apiKeyPrefix = "",
        )
        VoiceApiProtocol.OPENAI -> copy(
            protocol = next,
            baseUrl = if (baseUrl.isBlank() || baseUrl.contains("breeze.blue")) "https://api.openai.com/v1" else baseUrl,
            model = if (model.isBlank() || model == "breeze-tts-2") "tts-1" else model,
            speechPath = "/audio/speech",
            modelsPath = "/models",
            voicesPath = "",
            apiKeyHeader = "Authorization",
            apiKeyPrefix = "Bearer ",
        )
    }
}

/**
 * 语音播报偏好。供应商列表各自保存模型和音色，旧版单供应商配置由 VoiceStore 迁移。
 */
data class VoiceSettings(
    val engine: VoiceEngine = VoiceEngine.SYSTEM,
    val autoSpeak: Boolean = false,
    val rate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val edgeVoice: String = EdgeProtocol.DEFAULT_VOICE,
    val fallbackToSystem: Boolean = true,
    val voiceProviders: List<VoiceProviderProfile> = emptyList(),
    val activeVoiceProviderId: String = "",
    val asrEngine: SpeechEngine = SpeechEngine.SYSTEM,
    val speechProviders: List<SpeechProviderProfile> = emptyList(),
    val activeSpeechProviderId: String = "",
) {
    val activeVoiceProvider: VoiceProviderProfile
        get() = voiceProviders.firstOrNull { it.id == activeVoiceProviderId }
            ?: voiceProviders.firstOrNull()
            ?: VoiceProviderProfile.default()

    val activeSpeechProvider: SpeechProviderProfile
        get() = speechProviders.firstOrNull { it.id == activeSpeechProviderId }
            ?: speechProviders.firstOrNull()
            ?: SpeechProviderProfile.default()

    companion object {
        const val MIN_RATE = 0.5f
        const val MAX_RATE = 2.0f
        const val MIN_PITCH = 0.5f
        const val MAX_PITCH = 2.0f
    }
}

@Serializable
private data class StoredSpeechProvider(
    val id: String,
    val name: String,
    val baseUrl: String,
    val protocol: String = SpeechApiProtocol.OPENAI.id,
    val model: String,
    val transcribePath: String,
    val modelsPath: String,
    val apiKeyHeader: String,
    val apiKeyPrefix: String,
    val headers: Map<String, String>,
    val language: String,
    val models: List<VoiceModelOption>,
)

@Serializable
private data class StoredVoiceProvider(
    val id: String,
    val name: String,
    val protocol: String = VoiceApiProtocol.OPENAI.id,
    val baseUrl: String,
    val model: String,
    val voice: String,
    val speechPath: String,
    val modelsPath: String,
    val voicesPath: String,
    val responseFormat: String,
    val apiKeyHeader: String,
    val apiKeyPrefix: String,
    val headers: Map<String, String>,
    val instructions: String,
    val models: List<VoiceModelOption>,
    val voices: List<VoiceOption>,
)

class VoiceStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("qiqi_voice", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val secure by lazy {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            "qiqi_voice_keys",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    fun load(): VoiceSettings {
        val providers = loadProviders().ifEmpty { listOf(VoiceProviderProfile.default()) }
        val activeProviderId = prefs.getString(KEY_ACTIVE_PROVIDER, null)
            ?.takeIf { id -> providers.any { it.id == id } }
            ?: providers.firstOrNull()?.id.orEmpty()
        val speechProviders = loadSpeechProviders().ifEmpty { listOf(SpeechProviderProfile.default()) }
        val activeSpeechId = prefs.getString(KEY_ACTIVE_SPEECH_PROVIDER, null)
            ?.takeIf { id -> speechProviders.any { it.id == id } }
            ?: speechProviders.firstOrNull()?.id.orEmpty()
        return VoiceSettings(
            engine = runCatching {
                VoiceEngine.valueOf(prefs.getString(KEY_ENGINE, VoiceEngine.SYSTEM.name)!!)
            }.getOrElse { VoiceEngine.SYSTEM },
            autoSpeak = prefs.getBoolean(KEY_AUTO_SPEAK, false),
            rate = prefs.getFloat(KEY_RATE, 1.0f).coerceIn(VoiceSettings.MIN_RATE, VoiceSettings.MAX_RATE),
            pitch = prefs.getFloat(KEY_PITCH, 1.0f).coerceIn(VoiceSettings.MIN_PITCH, VoiceSettings.MAX_PITCH),
            edgeVoice = prefs.getString(KEY_EDGE_VOICE, EdgeProtocol.DEFAULT_VOICE)
                ?.takeIf { it.isNotBlank() } ?: EdgeProtocol.DEFAULT_VOICE,
            fallbackToSystem = prefs.getBoolean(KEY_FALLBACK, true),
            voiceProviders = providers,
            activeVoiceProviderId = activeProviderId,
            asrEngine = runCatching {
                SpeechEngine.valueOf(prefs.getString(KEY_ASR_ENGINE, SpeechEngine.SYSTEM.name)!!)
            }.getOrElse { SpeechEngine.SYSTEM },
            speechProviders = speechProviders,
            activeSpeechProviderId = activeSpeechId,
        )
    }

    fun save(settings: VoiceSettings) {
        saveProviders(settings.voiceProviders, settings.activeVoiceProviderId)
        saveSpeechProviders(settings.speechProviders, settings.activeSpeechProviderId)
        prefs.edit()
            .putString(KEY_ENGINE, settings.engine.name)
            .putBoolean(KEY_AUTO_SPEAK, settings.autoSpeak)
            .putFloat(KEY_RATE, settings.rate)
            .putFloat(KEY_PITCH, settings.pitch)
            .putString(KEY_EDGE_VOICE, settings.edgeVoice)
            .putBoolean(KEY_FALLBACK, settings.fallbackToSystem)
            .putString(KEY_ASR_ENGINE, settings.asrEngine.name)
            .apply()
    }

    private fun loadProviders(): List<VoiceProviderProfile> {
        val stored = prefs.getString(KEY_PROVIDERS, null)
            ?.let { runCatching { json.decodeFromString(ListSerializer(StoredVoiceProvider.serializer()), it) }.getOrNull() }
        if (!stored.isNullOrEmpty()) return stored.map { it.toProfile() }

        if (!prefs.contains(KEY_OPENAI_BASE) && !prefs.contains(KEY_OPENAI_MODEL)) return emptyList()
        val profile = VoiceProviderProfile(
            id = LEGACY_PROVIDER_ID,
            name = "OpenAI 兼容服务",
            baseUrl = prefs.getString(KEY_OPENAI_BASE, "https://api.openai.com/v1")
                ?.takeIf { it.isNotBlank() } ?: "https://api.openai.com/v1",
            apiKey = prefs.getString(KEY_OPENAI_KEY, "").orEmpty(),
            model = prefs.getString(KEY_OPENAI_MODEL, "tts-1")?.takeIf { it.isNotBlank() } ?: "tts-1",
            voice = prefs.getString(KEY_OPENAI_VOICE, "alloy")?.takeIf { it.isNotBlank() } ?: "alloy",
            instructions = prefs.getString(KEY_OPENAI_INSTRUCTIONS, "").orEmpty(),
        )
        saveProviders(listOf(profile), profile.id)
        prefs.edit()
            .remove(KEY_OPENAI_BASE)
            .remove(KEY_OPENAI_KEY)
            .remove(KEY_OPENAI_MODEL)
            .remove(KEY_OPENAI_VOICE)
            .remove(KEY_OPENAI_INSTRUCTIONS)
            .apply()
        return listOf(profile)
    }

    /** 旧版只有一组识别地址/Key/模型，读到时迁成一家供应商，之后不再写回旧键。 */
    private fun loadSpeechProviders(): List<SpeechProviderProfile> {
        val stored = prefs.getString(KEY_SPEECH_PROVIDERS, null)
            ?.let { runCatching { json.decodeFromString(ListSerializer(StoredSpeechProvider.serializer()), it) }.getOrNull() }
        if (!stored.isNullOrEmpty()) return stored.map { it.toSpeechProfile() }

        if (!prefs.contains(KEY_ASR_BASE) && !prefs.contains(KEY_ASR_MODEL)) return emptyList()
        val profile = SpeechProviderProfile(
            id = LEGACY_ASR_PROVIDER_ID,
            name = "第三方转写",
            baseUrl = prefs.getString(KEY_ASR_BASE, "https://api.openai.com/v1")
                ?.takeIf { it.isNotBlank() } ?: "https://api.openai.com/v1",
            apiKey = secure.getString(KEY_ASR_KEY, "").orEmpty(),
            model = prefs.getString(KEY_ASR_MODEL, "whisper-1")?.takeIf { it.isNotBlank() } ?: "whisper-1",
            language = prefs.getString(KEY_ASR_LANGUAGE, "zh")?.takeIf { it.isNotBlank() } ?: "zh",
        )
        saveSpeechProviders(listOf(profile), profile.id)
        prefs.edit()
            .remove(KEY_ASR_BASE)
            .remove(KEY_ASR_MODEL)
            .remove(KEY_ASR_LANGUAGE)
            .apply()
        secure.edit().remove(KEY_ASR_KEY).apply()
        return listOf(profile)
    }

    private fun saveSpeechProviders(providers: List<SpeechProviderProfile>, activeId: String) {
        providers.forEach { profile ->
            secure.edit().putString(speechKeyName(profile.id), profile.apiKey).apply()
        }
        val stored = providers.map { profile ->
            StoredSpeechProvider(
                id = profile.id,
                name = profile.name,
                baseUrl = profile.baseUrl,
                protocol = profile.protocol.id,
                model = profile.model,
                transcribePath = profile.transcribePath,
                modelsPath = profile.modelsPath,
                apiKeyHeader = profile.apiKeyHeader,
                apiKeyPrefix = profile.apiKeyPrefix,
                headers = profile.headers,
                language = profile.language,
                models = profile.models,
            )
        }
        prefs.edit()
            .putString(KEY_SPEECH_PROVIDERS, json.encodeToString(ListSerializer(StoredSpeechProvider.serializer()), stored))
            .putString(KEY_ACTIVE_SPEECH_PROVIDER, activeId)
            .apply()

        val liveIds = providers.map { speechKeyName(it.id) }.toSet()
        val editor = secure.edit()
        secure.all.keys.filter { it.startsWith(KEY_SPEECH_PROVIDER_KEY_PREFIX) && it !in liveIds }
            .forEach(editor::remove)
        editor.apply()
    }

    private fun StoredSpeechProvider.toSpeechProfile() = SpeechProviderProfile(
        id = id,
        name = name,
        baseUrl = baseUrl,
        protocol = SpeechApiProtocol.from(protocol),
        apiKey = secure.getString(speechKeyName(id), "").orEmpty(),
        model = model,
        transcribePath = transcribePath,
        modelsPath = modelsPath,
        apiKeyHeader = apiKeyHeader,
        apiKeyPrefix = apiKeyPrefix,
        headers = headers,
        language = language,
        models = models,
    )

    private fun speechKeyName(id: String) = "$KEY_SPEECH_PROVIDER_KEY_PREFIX$id"

    private fun saveProviders(providers: List<VoiceProviderProfile>, activeId: String) {
        providers.forEach { profile ->
            secure.edit().putString(keyName(profile.id), profile.apiKey).apply()
        }
        val stored = providers.map { profile ->
            StoredVoiceProvider(
                id = profile.id,
                name = profile.name,
                protocol = profile.protocol.id,
                baseUrl = profile.baseUrl,
                model = profile.model,
                voice = profile.voice,
                speechPath = profile.speechPath,
                modelsPath = profile.modelsPath,
                voicesPath = profile.voicesPath,
                responseFormat = profile.responseFormat,
                apiKeyHeader = profile.apiKeyHeader,
                apiKeyPrefix = profile.apiKeyPrefix,
                headers = profile.headers,
                instructions = profile.instructions,
                models = profile.models,
                voices = profile.voices,
            )
        }
        prefs.edit()
            .putString(KEY_PROVIDERS, json.encodeToString(ListSerializer(StoredVoiceProvider.serializer()), stored))
            .putString(KEY_ACTIVE_PROVIDER, activeId)
            .apply()

        val liveIds = providers.map { keyName(it.id) }.toSet()
        val editor = secure.edit()
        secure.all.keys.filter { it.startsWith(KEY_PROVIDER_KEY_PREFIX) && it !in liveIds }
            .forEach(editor::remove)
        editor.apply()
    }

    private fun StoredVoiceProvider.toProfile() = VoiceProviderProfile(
        id = id,
        name = name,
        protocol = VoiceApiProtocol.from(protocol),
        baseUrl = baseUrl,
        apiKey = secure.getString(keyName(id), "").orEmpty(),
        model = model,
        voice = voice,
        speechPath = speechPath,
        modelsPath = modelsPath,
        voicesPath = voicesPath,
        responseFormat = responseFormat,
        apiKeyHeader = apiKeyHeader,
        apiKeyPrefix = apiKeyPrefix,
        headers = headers,
        instructions = instructions,
        models = models,
        voices = voices,
    )

    private fun keyName(id: String) = "$KEY_PROVIDER_KEY_PREFIX$id"

    private companion object {
        const val KEY_ENGINE = "engine"
        const val KEY_AUTO_SPEAK = "auto_speak"
        const val KEY_RATE = "rate"
        const val KEY_PITCH = "pitch"
        const val KEY_EDGE_VOICE = "edge_voice"
        const val KEY_FALLBACK = "fallback"
        const val KEY_PROVIDERS = "voice_providers"
        const val KEY_ACTIVE_PROVIDER = "active_voice_provider"
        const val KEY_PROVIDER_KEY_PREFIX = "provider_key_"
        const val KEY_OPENAI_BASE = "openai_base"
        const val KEY_OPENAI_KEY = "openai_key"
        const val KEY_OPENAI_MODEL = "openai_model"
        const val KEY_OPENAI_VOICE = "openai_voice"
        const val KEY_OPENAI_INSTRUCTIONS = "openai_instructions"
        const val KEY_SPEECH_PROVIDERS = "speech_providers"
        const val KEY_ACTIVE_SPEECH_PROVIDER = "active_speech_provider"
        const val KEY_SPEECH_PROVIDER_KEY_PREFIX = "speech_provider_key_"
        const val LEGACY_ASR_PROVIDER_ID = "legacy-asr"
        const val KEY_ASR_ENGINE = "asr_engine"
        const val KEY_ASR_BASE = "asr_base"
        const val KEY_ASR_KEY = "asr_key"
        const val KEY_ASR_MODEL = "asr_model"
        const val KEY_ASR_LANGUAGE = "asr_language"
        const val LEGACY_PROVIDER_ID = "legacy-openai"
    }
}
