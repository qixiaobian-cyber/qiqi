package com.qiqi.agent.provider

import java.util.UUID

/** 接口协议类型。决定请求体与鉴权头的构造方式。 */
enum class ProviderProtocol(val id: String, val label: String) {
    OPENAI("openai", "OpenAI 兼容"),
    ANTHROPIC("anthropic", "Anthropic"),
    GEMINI("gemini", "Gemini"),
    ;

    companion object {
        fun from(id: String?): ProviderProtocol =
            entries.firstOrNull { it.id == id } ?: OPENAI
    }
}

/** 模型的用途分类。决定界面上的分组，不影响请求。 */
enum class ModelKind(val id: String, val label: String) {
    CHAT("chat", "聊天"),
    IMAGE("image", "图像"),
    VIDEO("video", "视频"),
    EMBEDDING("embedding", "嵌入"),
    ;

    companion object {
        fun from(id: String?): ModelKind = entries.firstOrNull { it.id == id } ?: CHAT
    }
}

/** 模型能接收或产出的内容形态。 */
enum class ModelModality(val id: String, val label: String) {
    TEXT("text", "文本"),
    IMAGE("image", "图片"),
    VIDEO("video", "视频"),
    ;

    companion object {
        fun from(ids: Collection<String>): Set<ModelModality> =
            ids.mapNotNull { id -> entries.firstOrNull { it.id == id } }.toSet()
    }
}

/** 模型能力。用于决定是否把工具、图片交给它。 */
enum class ModelCapability(val id: String, val label: String) {
    TOOLS("tools", "工具"),
    REASONING("reasoning", "推理"),
    VISION("vision", "视觉"),
    SEARCH("search", "搜索"),
    ;

    companion object {
        fun from(ids: Collection<String>): Set<ModelCapability> =
            ids.mapNotNull { id -> entries.firstOrNull { it.id == id } }.toSet()
    }
}

/**
 * 单个模型的配置。
 *
 * 模型不是一串名字——同一个供应商下不同模型的上下文窗口、是否支持工具、
 * 要不要额外的请求头都不同。这些差异只能按模型记，记在供应商上会串味。
 */
data class ModelProfile(
    val id: String,
    /** 发给接口的模型 id，例如 `deepseek-v4.1-flash`。 */
    val name: String,
    val kind: ModelKind = ModelKind.CHAT,
    val capabilities: Set<ModelCapability> = setOf(ModelCapability.TOOLS),
    /** 能接收的模态。图片不在其中时，调用方不应把截图塞给它。 */
    val inputModalities: Set<ModelModality> = setOf(ModelModality.TEXT),
    /** 能产出的模态。 */
    val outputModalities: Set<ModelModality> = setOf(ModelModality.TEXT),
    /** 上下文窗口；null 表示由服务端决定。 */
    val contextWindow: Int? = null,
    /** 单次最大输出；null 表示不显式设置。 */
    val maxOutputTokens: Int? = null,
    /** 额外请求头，例如网关需要的自定义鉴权字段。 */
    val headers: Map<String, String> = emptyMap(),
    /** 合并进请求体的额外字段。 */
    val extraBody: Map<String, String> = emptyMap(),
) {
    /** 界面上显示的标题，缺配置时退回模型 id。 */
    val displayName: String get() = name.substringAfterLast('/')

    /** 能否读图。旧配置只有 vision 能力、没有模态，这里一并认。 */
    val acceptsImage: Boolean
        get() = ModelModality.IMAGE in inputModalities || ModelCapability.VISION in capabilities

    val supportsImageGeneration: Boolean
        get() = ModelModality.IMAGE in outputModalities

    val supportsVideoGeneration: Boolean
        get() = ModelModality.VIDEO in outputModalities

    val supportsImageToVideo: Boolean
        get() = supportsVideoGeneration && ModelModality.IMAGE in inputModalities
}

/**
 * 一个模型供应商配置。
 *
 * [apiKey] 只存在于内存与加密存储中，不随普通偏好落盘，也不进备份。
 * [modelProfiles] 是「获取模型」得到的缓存与用户的逐模型配置。
 */
data class ProviderProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val protocol: ProviderProtocol = ProviderProtocol.OPENAI,
    val baseUrl: String,
    val apiKey: String = "",
    /**
     * 备用 Key。第一个 Key 触发 401/403/429 时按顺序换下一个再试。
     *
     * 主 Key 仍是 [apiKey]（界面上的那一个），这里只放备用，避免两个地方都能改。
     */
    val extraKeys: List<String> = emptyList(),
    val modelProfiles: List<ModelProfile> = emptyList(),
    val enabled: Boolean = true,
    /** 对话请求路径，拼在 baseUrl 之后。仅 OpenAI 兼容协议使用。 */
    val apiPath: String = DEFAULT_API_PATH,
    /** 供应商级额外请求头，合并进每一次请求。 */
    val headers: Map<String, String> = emptyMap(),
    /** 走 OpenAI 的 /responses 接口，而不是 /chat/completions。 */
    val responsesApi: Boolean = false,
    /** 把历史里的思考过程作为 reasoning_content 回传给模型。 */
    val resendReasoning: Boolean = false,
    /** 允许在编辑页查询该供应商的账户余额。 */
    val queryBalance: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
) {
    /** 可用的全部 Key：主 Key 在前，备用在后，去掉空值与重复。 */
    val allKeys: List<String>
        get() = (listOf(apiKey) + extraKeys)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    /** 模型 id 列表，兼容只关心名字的调用方。 */
    val models: List<String> get() = modelProfiles.map { it.name }

    /** 可用于发起对话：有地址、有 Key、有至少一个模型。 */
    val isUsable: Boolean
        get() = enabled && baseUrl.isNotBlank() && apiKey.isNotBlank() && modelProfiles.isNotEmpty()

    /** 已填 Key 但还没获取过模型——列表页提示用户去点「获取模型」。 */
    val needsModelFetch: Boolean
        get() = baseUrl.isNotBlank() && apiKey.isNotBlank() && modelProfiles.isEmpty()

    fun modelProfile(name: String): ModelProfile? =
        modelProfiles.firstOrNull { it.name == name }

    /** 用一批模型 id 覆盖配置，已有的逐模型设置保留。 */
    fun withModelNames(names: List<String>): ProviderProfile {
        val existing = modelProfiles.associateBy { it.name }
        val rebuilt = names.map { name ->
            existing[name] ?: ModelProfile(id = UUID.randomUUID().toString(), name = name)
        }
        return copy(modelProfiles = rebuilt)
    }

    /** 请求路径归一化：空值退回默认，缺前导斜杠补上。 */
    val effectiveApiPath: String
        get() {
            val path = apiPath.trim()
            if (path.isEmpty()) return DEFAULT_API_PATH
            return if (path.startsWith("/")) path else "/$path"
        }

    companion object {
        const val DEFAULT_API_PATH = "/chat/completions"
    }
}

/** 当前选中的供应商与模型。会话级的默认选择。 */
data class ActiveSelection(
    val providerId: String? = null,
    val model: String? = null,
)

/** 供应商目录快照，UI 只读它。 */
data class ProviderCatalogState(
    val profiles: List<ProviderProfile> = emptyList(),
    val selection: ActiveSelection = ActiveSelection(),
) {
    val activeProvider: ProviderProfile?
        get() = profiles.firstOrNull { it.id == selection.providerId }

    /** 实际生效的供应商：选中项可用就用它，否则退回第一个可用项。 */
    val effectiveProvider: ProviderProfile?
        get() = activeProvider?.takeIf { it.isUsable } ?: profiles.firstOrNull { it.isUsable }

    val effectiveModel: String?
        get() {
            val provider = effectiveProvider ?: return null
            return selection.model?.takeIf { m -> provider.modelProfiles.any { it.name == m } }
                ?: provider.modelProfiles.firstOrNull()?.name
        }

    /** 当前生效模型的完整配置。 */
    val effectiveModelProfile: ModelProfile?
        get() {
            val provider = effectiveProvider ?: return null
            val name = effectiveModel ?: return null
            return provider.modelProfile(name)
        }
}
