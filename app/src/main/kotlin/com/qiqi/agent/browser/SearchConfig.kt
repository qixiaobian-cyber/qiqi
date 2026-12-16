package com.qiqi.agent.browser

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 搜索后端。 */
enum class SearchProvider(val id: String, val label: String, val hint: String) {
    /** 内置 Bing HTML 页面，不需要 Key。 */
    BING("bing", "内置 Bing", "无需配置，直接可用"),

    /** 自建 SearXNG 实例，需要填地址。 */
    SEARXNG("searxng", "SearXNG", "自建实例地址，形如 https://searx.example.com"),

    /** Tavily，需要 API Key。 */
    TAVILY("tavily", "Tavily", "需要 API Key，每月有免费额度"),
    ;

    companion object {
        fun from(id: String?): SearchProvider = entries.firstOrNull { it.id == id } ?: BING
    }
}

/** 搜索服务配置。 */
data class SearchConfig(
    val provider: SearchProvider = SearchProvider.BING,
    /** SearXNG 的实例地址。 */
    val baseUrl: String = "",
    /** Tavily 等需要 Key 的后端。 */
    val apiKey: String = "",
    /** 每次返回几条结果。 */
    val limit: Int = 6,
) {
    /** 当前配置能不能真的发起搜索。 */
    val isUsable: Boolean
        get() = when (provider) {
            SearchProvider.BING -> true
            SearchProvider.SEARXNG -> baseUrl.startsWith("http")
            SearchProvider.TAVILY -> apiKey.isNotBlank()
        }

    /** 设置页副标题。 */
    fun describe(): String = when {
        !isUsable -> "${provider.label} 还缺配置"
        provider == SearchProvider.BING -> "内置 Bing，无需配置"
        else -> "${provider.label} 已配置"
    }
}

@Serializable
private data class StoredSearch(
    val provider: String = "bing",
    val baseUrl: String = "",
    val apiKey: String = "",
    val limit: Int = 6,
)

/** 搜索配置的持久化。Key 与其它供应商的 Key 一样单独存，不进普通偏好。 */
class SearchStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("qiqi_search", Context.MODE_PRIVATE)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(): SearchConfig {
        val raw = prefs.getString(KEY, null) ?: return SearchConfig()
        val stored = runCatching { json.decodeFromString<StoredSearch>(raw) }
            .getOrElse { StoredSearch() }
        return SearchConfig(
            provider = SearchProvider.from(stored.provider),
            baseUrl = stored.baseUrl,
            apiKey = stored.apiKey,
            limit = stored.limit.coerceIn(1, 10),
        )
    }

    fun save(config: SearchConfig) {
        val stored = StoredSearch(
            provider = config.provider.id,
            baseUrl = config.baseUrl.trim(),
            apiKey = config.apiKey.trim(),
            limit = config.limit.coerceIn(1, 10),
        )
        prefs.edit().putString(KEY, json.encodeToString(StoredSearch.serializer(), stored)).apply()
    }

    private companion object {
        const val KEY = "config"
    }
}
