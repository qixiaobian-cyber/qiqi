package com.qiqi.agent.browser

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.UUID

/** 搜索服务接口协议：不同厂商的请求格式和鉴权方式不一样。 */
enum class SearchApiProtocol(val id: String, val label: String) {
    /** OpenAI 兼容之外最常见的一类：JSON 请求体 + 结果数组。 */
    JSON("json", "JSON 搜索接口"),

    /** SearXNG 的 /search?format=json。 */
    SEARXNG("searxng", "SearXNG 实例"),

    /** 内置 Bing HTML 结果页，不需要任何配置。 */
    BING_HTML("bing", "内置 Bing 网页"),
    ;

    companion object {
        fun from(id: String?): SearchApiProtocol = entries.firstOrNull { it.id == id } ?: JSON
    }
}

/**
 * 一家搜索服务的配置。可以同时保存多家（Keenable、Tavily、自建 SearXNG……），
 * 只使用当前选中的这一家。
 */
data class SearchProviderProfile(
    val id: String,
    val name: String,
    val protocol: SearchApiProtocol = SearchApiProtocol.JSON,
    val baseUrl: String = "",
    val apiKey: String = "",
    /** 搜索接口路径，例如 /v1/search 或 /search。 */
    val searchPath: String = "/v1/search",
    /** Key 放在哪个请求头里。 */
    val apiKeyHeader: String = "X-API-Key",
    val apiKeyPrefix: String = "",
    /** 额外请求头，例如 Keenable 无 Key 时需要 X-Keenable-Title。 */
    val headers: Map<String, String> = emptyMap(),
    /** 请求方式：POST JSON 还是 GET 查询串。 */
    val method: String = "POST",
    /** 结果里取哪个字段做摘要。 */
    val snippetField: String = "snippet",
) {
    /** 当前配置能不能真的发起搜索。 */
    val isUsable: Boolean
        get() = when (protocol) {
            SearchApiProtocol.BING_HTML -> true
            SearchApiProtocol.SEARXNG -> baseUrl.trim().startsWith("http")
            SearchApiProtocol.JSON -> baseUrl.trim().startsWith("http")
        }

    /** 设置页副标题。 */
    fun describe(): String = when {
        !isUsable -> "$name 还缺配置"
        protocol == SearchApiProtocol.BING_HTML -> "内置 Bing，无需配置"
        else -> "$name 已配置"
    }

    /** 切换接口类型时按协议补默认路径、请求方式和 Key 头，已填的地址与 Key 保留。 */
    fun withProtocol(next: SearchApiProtocol): SearchProviderProfile = when (next) {
        SearchApiProtocol.JSON -> copy(
            protocol = next,
            searchPath = if (searchPath.isBlank() || searchPath == "/search") "/v1/search" else searchPath,
            method = "POST",
            apiKeyHeader = if (apiKeyHeader.isBlank()) "X-API-Key" else apiKeyHeader,
        )
        SearchApiProtocol.SEARXNG -> copy(
            protocol = next,
            searchPath = "/search",
            method = "GET",
            apiKeyHeader = "",
            apiKeyPrefix = "",
        )
        SearchApiProtocol.BING_HTML -> copy(
            protocol = next,
            baseUrl = "https://www.bing.com",
            searchPath = "/search",
            method = "GET",
            apiKeyHeader = "",
            apiKeyPrefix = "",
        )
    }

    companion object {
        fun bing() = SearchProviderProfile(
            id = "builtin-bing",
            name = "内置 Bing",
            protocol = SearchApiProtocol.BING_HTML,
            baseUrl = "https://www.bing.com",
            searchPath = "/search",
            method = "GET",
            apiKeyHeader = "",
        )

        fun custom(index: Int) = SearchProviderProfile(
            id = UUID.randomUUID().toString(),
            name = "搜索服务 $index",
            baseUrl = "",
        )

        fun keenable() = SearchProviderProfile(
            id = UUID.randomUUID().toString(),
            name = "Keenable",
            baseUrl = "https://api.keenable.ai",
            searchPath = "/v1/search",
            apiKeyHeader = "X-API-Key",
            apiKeyPrefix = "",
            method = "POST",
            headers = mapOf("X-Keenable-Title" to "QiQi"),
        )

        fun tavily() = SearchProviderProfile(
            id = UUID.randomUUID().toString(),
            name = "Tavily",
            baseUrl = "https://api.tavily.com",
            searchPath = "/search",
            apiKeyHeader = "Authorization",
            apiKeyPrefix = "Bearer ",
            method = "POST",
        )

        fun searxng() = SearchProviderProfile(
            id = UUID.randomUUID().toString(),
            name = "SearXNG",
            protocol = SearchApiProtocol.SEARXNG,
            baseUrl = "",
            searchPath = "/search",
            method = "GET",
            apiKeyHeader = "",
        )
    }
}

/** 搜索服务配置：多家供应商 + 当前选中项 + 返回条数。 */
data class SearchConfig(
    val providers: List<SearchProviderProfile> = listOf(SearchProviderProfile.bing()),
    val activeProviderId: String = "builtin-bing",
    /** 每次返回几条结果。 */
    val limit: Int = 6,
) {
    val activeProvider: SearchProviderProfile
        get() = providers.firstOrNull { it.id == activeProviderId }
            ?: providers.firstOrNull()
            ?: SearchProviderProfile.bing()

    /** 当前配置能不能真的发起搜索。 */
    val isUsable: Boolean get() = activeProvider.isUsable

    /** 设置页副标题。 */
    fun describe(): String = activeProvider.describe()
}

@Serializable
private data class StoredSearchProvider(
    val id: String,
    val name: String,
    val protocol: String = SearchApiProtocol.JSON.id,
    val baseUrl: String = "",
    val searchPath: String = "/v1/search",
    val apiKeyHeader: String = "X-API-Key",
    val apiKeyPrefix: String = "",
    val headers: Map<String, String> = emptyMap(),
    val method: String = "POST",
    val snippetField: String = "snippet",
)

@Serializable
private data class StoredSearch(
    val providers: List<StoredSearchProvider> = emptyList(),
    val activeProviderId: String = "builtin-bing",
    val limit: Int = 6,
)

/**
 * 搜索配置的持久化。API Key 与其它供应商一样放在加密偏好里，
 * 普通偏好里只留不含 Key 的配置。
 */
class SearchStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("qiqi_search", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val secure by lazy {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            "qiqi_search_keys",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    fun load(): SearchConfig {
        val raw = prefs.getString(KEY, null) ?: return SearchConfig()
        val stored = runCatching { json.decodeFromString<StoredSearch>(raw) }
            .getOrElse { StoredSearch() }
        val providers = stored.providers.map { it.toProfile() }.ifEmpty { listOf(SearchProviderProfile.bing()) }
        val activeId = stored.activeProviderId.takeIf { id -> providers.any { it.id == id } }
            ?: providers.first().id
        return SearchConfig(
            providers = providers,
            activeProviderId = activeId,
            limit = stored.limit.coerceIn(1, 10),
        )
    }

    fun save(config: SearchConfig) {
        config.providers.forEach { profile ->
            secure.edit().putString(keyName(profile.id), profile.apiKey).apply()
        }
        val stored = StoredSearch(
            providers = config.providers.map { profile ->
                StoredSearchProvider(
                    id = profile.id,
                    name = profile.name,
                    protocol = profile.protocol.id,
                    baseUrl = profile.baseUrl.trim(),
                    searchPath = profile.searchPath.trim(),
                    apiKeyHeader = profile.apiKeyHeader.trim(),
                    apiKeyPrefix = profile.apiKeyPrefix,
                    headers = profile.headers,
                    method = profile.method,
                    snippetField = profile.snippetField,
                )
            },
            activeProviderId = config.activeProviderId,
            limit = config.limit.coerceIn(1, 10),
        )
        prefs.edit().putString(KEY, json.encodeToString(StoredSearch.serializer(), stored)).apply()

        val liveIds = config.providers.map { keyName(it.id) }.toSet()
        val editor = secure.edit()
        secure.all.keys.filter { it.startsWith(KEY_PREFIX) && it !in liveIds }.forEach(editor::remove)
        editor.apply()
    }

    private fun StoredSearchProvider.toProfile() = SearchProviderProfile(
        id = id,
        name = name,
        protocol = SearchApiProtocol.from(protocol),
        baseUrl = baseUrl,
        apiKey = secure.getString(keyName(id), "").orEmpty(),
        searchPath = searchPath,
        apiKeyHeader = apiKeyHeader,
        apiKeyPrefix = apiKeyPrefix,
        headers = headers,
        method = method,
        snippetField = snippetField,
    )

    private fun keyName(id: String) = "$KEY_PREFIX$id"

    private companion object {
        const val KEY = "config"
        const val KEY_PREFIX = "provider_key_"
    }
}
