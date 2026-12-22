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

enum class VoiceCallPhase {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    ERROR,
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

/** 独立的 TTS 服务配置。不同服务的地址、模型、音色和凭据互不覆盖。 */
data class VoiceProviderProfile(
    val id: String,
    val name: String,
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
) {
    val activeVoiceProvider: VoiceProviderProfile
        get() = voiceProviders.firstOrNull { it.id == activeVoiceProviderId }
            ?: voiceProviders.firstOrNull()
            ?: VoiceProviderProfile.default()

    companion object {
        const val MIN_RATE = 0.5f
        const val MAX_RATE = 2.0f
        const val MIN_PITCH = 0.5f
        const val MAX_PITCH = 2.0f
    }
}

@Serializable
private data class StoredVoiceProvider(
    val id: String,
    val name: String,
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
        )
    }

    fun save(settings: VoiceSettings) {
        saveProviders(settings.voiceProviders, settings.activeVoiceProviderId)
        prefs.edit()
            .putString(KEY_ENGINE, settings.engine.name)
            .putBoolean(KEY_AUTO_SPEAK, settings.autoSpeak)
            .putFloat(KEY_RATE, settings.rate)
            .putFloat(KEY_PITCH, settings.pitch)
            .putString(KEY_EDGE_VOICE, settings.edgeVoice)
            .putBoolean(KEY_FALLBACK, settings.fallbackToSystem)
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

    private fun saveProviders(providers: List<VoiceProviderProfile>, activeId: String) {
        providers.forEach { profile ->
            secure.edit().putString(keyName(profile.id), profile.apiKey).apply()
        }
        val stored = providers.map { profile ->
            StoredVoiceProvider(
                id = profile.id,
                name = profile.name,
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
        const val LEGACY_PROVIDER_ID = "legacy-openai"
    }
}
