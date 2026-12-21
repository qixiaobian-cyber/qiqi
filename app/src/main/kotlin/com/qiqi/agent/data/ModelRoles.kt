package com.qiqi.agent.data

import android.content.Context
import com.qiqi.agent.provider.ModelKind
import com.qiqi.agent.provider.ModelModality
import com.qiqi.agent.provider.ModelProfile
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 按用途分工的模型。
 *
 * 每种用途只记「哪个供应商的哪个模型」，为空表示没有单独指定：
 * 快速模型退回主对话，其余用途表示不使用。
 */
@Serializable
data class ModelRoles(
    val fastProviderId: String? = null,
    val fastModel: String? = null,
    val visionProviderId: String? = null,
    val visionModel: String? = null,
    val embeddingProviderId: String? = null,
    val embeddingModel: String? = null,
    val imageProviderId: String? = null,
    val imageModel: String? = null,
    val videoProviderId: String? = null,
    val videoModel: String? = null,
) {
    val hasFast: Boolean
        get() = !fastProviderId.isNullOrBlank() && !fastModel.isNullOrBlank()

    fun providerId(role: ModelRole): String? = when (role) {
        ModelRole.FAST -> fastProviderId
        ModelRole.VISION -> visionProviderId
        ModelRole.EMBEDDING -> embeddingProviderId
        ModelRole.IMAGE -> imageProviderId
        ModelRole.VIDEO -> videoProviderId
    }

    fun model(role: ModelRole): String? = when (role) {
        ModelRole.FAST -> fastModel
        ModelRole.VISION -> visionModel
        ModelRole.EMBEDDING -> embeddingModel
        ModelRole.IMAGE -> imageModel
        ModelRole.VIDEO -> videoModel
    }

    fun with(role: ModelRole, providerId: String?, model: String?): ModelRoles {
        val id = providerId?.takeIf { it.isNotBlank() }
        val name = model?.takeIf { it.isNotBlank() }
        val pair = if (id != null && name != null) id to name else null
        return when (role) {
            ModelRole.FAST -> copy(fastProviderId = pair?.first, fastModel = pair?.second)
            ModelRole.VISION -> copy(visionProviderId = pair?.first, visionModel = pair?.second)
            ModelRole.EMBEDDING -> copy(embeddingProviderId = pair?.first, embeddingModel = pair?.second)
            ModelRole.IMAGE -> copy(imageProviderId = pair?.first, imageModel = pair?.second)
            ModelRole.VIDEO -> copy(videoProviderId = pair?.first, videoModel = pair?.second)
        }
    }
}

/** 模型的用途。顺序即界面上的顺序。 */
enum class ModelRole(
    val label: String,
    val icon: String,
    /** 没有单独指定时的说明。 */
    val emptyLabel: String,
    /** 用途说明，选择页顶部显示。 */
    val hint: String,
) {
    FAST("快速模型", "⚡", "跟随主对话", "给会话起标题、提炼人格这类短调用"),
    VISION("视觉模型", "👁", "未选择", "理解图片内容"),
    EMBEDDING("向量化模型", "🛢", "未选择", "把文字转成向量，用于检索"),
    IMAGE("生图模型", "🖼", "未选择", "根据描述生成图片"),
    VIDEO("视频模型", "🎬", "未选择", "把 Bot 形象图片转成动作视频"),
    ;

    /** 没有指定时是否退回主对话。 */
    val fallsBackToChat: Boolean get() = this == FAST

    fun accepts(model: ModelProfile): Boolean = when (this) {
        FAST -> model.kind == ModelKind.CHAT && ModelModality.TEXT in model.outputModalities
        VISION -> model.kind == ModelKind.CHAT && model.acceptsImage
        EMBEDDING -> model.kind == ModelKind.EMBEDDING
        IMAGE -> model.supportsImageGeneration
        VIDEO -> model.supportsImageToVideo
    }
}

class ModelRolesStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("qiqi_roles", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(): ModelRoles {
        val raw = prefs.getString(KEY, null) ?: return ModelRoles()
        return runCatching {
            json.decodeFromString(ModelRoles.serializer(), raw)
        }.getOrElse { ModelRoles() }
    }

    fun save(roles: ModelRoles) {
        prefs.edit()
            .putString(KEY, json.encodeToString(ModelRoles.serializer(), roles))
            .apply()
    }

    private companion object {
        const val KEY = "roles"
    }
}
