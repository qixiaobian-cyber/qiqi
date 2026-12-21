package com.qiqi.agent.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.qiqi.agent.provider.ActiveSelection
import com.qiqi.agent.provider.ModelCapability
import com.qiqi.agent.provider.ModelKind
import com.qiqi.agent.provider.ModelModality
import com.qiqi.agent.provider.ModelProfile
import com.qiqi.agent.provider.ProviderCatalogState
import com.qiqi.agent.provider.ProviderProfile
import com.qiqi.agent.provider.ProviderProtocol
import com.qiqi.agent.provider.inferModelMetadata
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class StoredModel(
    val name: String,
    val kind: String = ModelKind.CHAT.id,
    val capabilities: List<String> = listOf(ModelCapability.TOOLS.id),
    /** 旧版本没有模态字段，缺失时由能力推导。 */
    val inputModalities: List<String> = emptyList(),
    val outputModalities: List<String> = emptyList(),
    val contextWindow: Int? = null,
    val maxOutputTokens: Int? = null,
    val headers: Map<String, String> = emptyMap(),
    val extraBody: Map<String, String> = emptyMap(),
)

/** 落盘的供应商元数据，不含 Key。 */
@Serializable
private data class StoredProvider(
    val id: String,
    val name: String,
    val protocol: String,
    val baseUrl: String,
    val models: List<String> = emptyList(),
    /** 逐模型配置。旧版本没有这个字段，缺失时按纯名字补齐。 */
    val modelProfiles: List<StoredModel> = emptyList(),
    val enabled: Boolean = true,
    val apiPath: String = ProviderProfile.DEFAULT_API_PATH,
    val headers: Map<String, String> = emptyMap(),
    val createdAt: Long = 0,
)

/**
 * 供应商存储。
 *
 * 元数据存普通偏好（可读、可导出），API Key 按 provider id 单独存进
 * [EncryptedSharedPreferences]。这样列表页无需解密即可渲染，Key 只在真正
 * 发起请求时才读出来。
 */
class ProviderStore(context: Context) {

    private val appContext = context.applicationContext
    private val plain = appContext.getSharedPreferences("qiqi_providers", Context.MODE_PRIVATE)

    private val secure by lazy {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            "qiqi_provider_keys",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(): ProviderCatalogState {
        val profiles = decodeProfiles().map { stored ->
            ProviderProfile(
                id = stored.id,
                name = stored.name,
                protocol = ProviderProtocol.from(stored.protocol),
                baseUrl = stored.baseUrl,
                apiKey = secure.getString(keyName(stored.id), null).orEmpty(),
                extraKeys = secure.getString(extraKeyName(stored.id), null)
                    ?.lineSequence()
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() }
                    ?.toList()
                    .orEmpty(),
                modelProfiles = stored.toModelProfiles(),
                enabled = stored.enabled,
                apiPath = stored.apiPath,
                headers = stored.headers,
                createdAt = stored.createdAt,
            )
        }
        val selection = ActiveSelection(
            providerId = plain.getString(KEY_SELECTED_PROVIDER, null),
            model = plain.getString(KEY_SELECTED_MODEL, null),
        )
        return ProviderCatalogState(profiles = profiles, selection = selection)
    }

    fun save(state: ProviderCatalogState) {
        val stored = state.profiles.map { profile ->
            StoredProvider(
                id = profile.id,
                name = profile.name,
                protocol = profile.protocol.id,
                baseUrl = profile.baseUrl.trim(),
                models = profile.models,
                modelProfiles = profile.modelProfiles.map { m ->
                    StoredModel(
                        name = m.name,
                        kind = m.kind.id,
                        capabilities = m.capabilities.map { it.id },
                        inputModalities = m.inputModalities.map { it.id },
                        outputModalities = m.outputModalities.map { it.id },
                        contextWindow = m.contextWindow,
                        maxOutputTokens = m.maxOutputTokens,
                        headers = m.headers,
                        extraBody = m.extraBody,
                    )
                },
                enabled = profile.enabled,
                apiPath = profile.apiPath,
                headers = profile.headers,
                createdAt = profile.createdAt,
            )
        }
        plain.edit()
            .putString(
                KEY_PROFILES,
                json.encodeToString(
                    kotlinx.serialization.builtins.ListSerializer(StoredProvider.serializer()),
                    stored,
                ),
            )
            .putString(KEY_SELECTED_PROVIDER, state.selection.providerId)
            .putString(KEY_SELECTED_MODEL, state.selection.model)
            .apply()

        // Key 单独写；被删掉的供应商要一并清理，避免密钥残留
        val secureEditor = secure.edit()
        val liveIds = state.profiles.map { it.id }.toSet()
        secure.all.keys
            .filter { key ->
                key.startsWith(KEY_PREFIX) &&
                    key.removePrefix(KEY_PREFIX).substringBefore('#') !in liveIds
            }
            .forEach { secureEditor.remove(it) }
        state.profiles.forEach { profile ->
            secureEditor.putString(keyName(profile.id), profile.apiKey.trim())
            // 一行一个，比塞 JSON 少一层转义，肉眼也能对得上
            secureEditor.putString(extraKeyName(profile.id), profile.extraKeys.joinToString("\n"))
        }
        secureEditor.apply()
    }

    private fun decodeProfiles(): List<StoredProvider> {
        val raw = plain.getString(KEY_PROFILES, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<StoredProvider>>(raw) }
            .getOrElse { emptyList() }
    }

    /**
     * 旧版本只存了模型名，没有逐模型配置。
     * 两边都读：有 modelProfiles 用新的，否则用 models 兜底。
     */
    private fun StoredProvider.toModelProfiles(): List<ModelProfile> {
        if (modelProfiles.isNotEmpty()) {
            return modelProfiles.map { m ->
                val capabilities = ModelCapability.from(m.capabilities)
                val profile = ModelProfile(
                    id = m.name,
                    name = m.name,
                    kind = ModelKind.from(m.kind),
                    capabilities = capabilities,
                    inputModalities = modalities(m.inputModalities, capabilities, fallback = true),
                    outputModalities = modalities(m.outputModalities, capabilities, fallback = false),
                    contextWindow = m.contextWindow,
                    maxOutputTokens = m.maxOutputTokens,
                    headers = m.headers,
                    extraBody = m.extraBody,
                )
                val inferred = inferModelMetadata(m.name)
                if (inferred.kind == ModelKind.VIDEO) inferred.applyTo(profile) else profile
            }
        }
        return models.map { ModelProfile(id = it, name = it) }
    }

    /**
     * 缺失的模态按能力补：旧配置只记了 vision 能力，读出来要能读图。
     */
    private fun modalities(
        ids: List<String>,
        capabilities: Set<ModelCapability>,
        fallback: Boolean,
    ): Set<ModelModality> {
        val parsed = ModelModality.from(ids)
        if (parsed.isNotEmpty()) return parsed
        val base = setOf(ModelModality.TEXT)
        return if (fallback && ModelCapability.VISION in capabilities) base + ModelModality.IMAGE else base
    }

    private fun keyName(id: String) = "$KEY_PREFIX$id"

    /** 备用 Key 也走加密存储，和主 Key 分开一个键，避免互相覆盖。 */
    private fun extraKeyName(id: String) = "$KEY_PREFIX$id#extra"

    private companion object {
        const val KEY_PROFILES = "profiles"
        const val KEY_SELECTED_PROVIDER = "selected_provider"
        const val KEY_SELECTED_MODEL = "selected_model"
        const val KEY_PREFIX = "key_"
    }
}
