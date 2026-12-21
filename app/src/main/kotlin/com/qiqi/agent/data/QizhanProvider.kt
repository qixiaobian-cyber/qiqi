package com.qiqi.agent.data

import com.qiqi.agent.provider.ModelProfile
import com.qiqi.agent.provider.ProviderCatalogState
import com.qiqi.agent.provider.ProviderProfile
import com.qiqi.agent.provider.ProviderProtocol

/**
 * 内置的「七站」供应商。
 *
 * 登录七七账号后由服务端下发七站的 baseUrl 与令牌，这里把它注入成一个普通供应商，
 * 用户不用自己填任何东西。与用户自建供应商的区别只有两点：
 * - id 固定，重复注入时覆盖而不是新增
 * - 界面上不给编辑入口（改了也没用，下次登录会覆盖回去）
 */
object QizhanProvider {

    const val ID = "qizhan_builtin"
    const val NAME = "七站"

    /** 服务端没给模型列表时的兜底，取自「七大编」分组里实际存在的模型。 */
    private val FALLBACK_MODELS = listOf(
        "Tokenrouter/DeepSeek-v4.1-flash-1214-free",
        "codebuddy-cn/deepseek-v4-pro",
        "codebuddy-cn/deepseek-v4.1-flash",
        "codebuddy-cn/glm-5.4",
        "codebuddy-cn/hy4flash-free",
        "codebuddy-cn/kimi-k3.1-pro",
        "codebuddy-cn/mimo-v2.6-pro",
        "codebuddy-cn/minimax-m4",
        "codebuddy-cn/step-5",
        "codebuddy-global/deepseek-v4.1-flash",
        "loomy/deepseek-v4.1-flash-1214",
        "onesearch/gemini-2.5-pro",
        "onesearch/gpt-5-mini",
        "raccoon/sn-deepseek-v4-1-flash-1017",
        "raccoon/sn-kimi-k3-1-pro",
        "raccoon/sn-minimax-m4",
        "raccoon/sn-qwen4-max",
        "trae-cn/Doubao-Seed-2.1-Pro",
        "trae-cn/deepseek-v4.1-flash",
        "trae-cn/glm-5.4",
        "trae-cn/kimi-k3",
        "trae-cn/kimi-k3.1-pro",
        "trae-cn/minimax-m4",
        "trae-cn/qwen3.8-max",
    )

    fun build(baseUrl: String, apiKey: String, model: String?): ProviderProfile {
        val models = buildList {
            if (!model.isNullOrBlank()) add(model)
            FALLBACK_MODELS.forEach { if (it !in this) add(it) }
        }
        return ProviderProfile(
            id = ID,
            name = NAME,
            protocol = ProviderProtocol.OPENAI,
            baseUrl = baseUrl.trimEnd('/'),
            apiKey = apiKey,
            modelProfiles = models.map { ModelProfile(id = it, name = it) },
            enabled = true,
            queryBalance = true,
        )
    }

    /** 把七站写进供应商列表：已存在就替换，不存在就追加。 */
    fun inject(
        state: ProviderCatalogState,
        baseUrl: String,
        apiKey: String,
        model: String?,
    ): ProviderCatalogState {
        val profile = build(baseUrl, apiKey, model)
        val exists = state.profiles.any { it.id == ID }
        val profiles = if (exists) {
            state.profiles.map { if (it.id == ID) profile else it }
        } else {
            state.profiles + profile
        }
        // 首次注入时把选中项也指过去，否则用户还得手动选一次
        val selection = if (exists) state.selection else state.selection.copy(
            providerId = ID,
            model = profile.modelProfiles.firstOrNull()?.name,
        )
        return state.copy(profiles = profiles, selection = selection)
    }

    /** 退出登录时把七站从列表里摘掉，避免带着失效令牌继续发请求。 */
    fun remove(state: ProviderCatalogState): ProviderCatalogState {
        val profiles = state.profiles.filterNot { it.id == ID }
        val selection = if (state.selection.providerId == ID) {
            state.selection.copy(providerId = null, model = null)
        } else {
            state.selection
        }
        return state.copy(profiles = profiles, selection = selection)
    }

    fun isBuiltin(providerId: String?): Boolean = providerId == ID
}
