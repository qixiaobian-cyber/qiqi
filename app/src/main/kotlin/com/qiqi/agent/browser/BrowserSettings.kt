package com.qiqi.agent.browser

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.URLEncoder

/**
 * 浏览器里用的搜索引擎。
 *
 * 和 [SearchProvider] 不是一回事：那个是给模型调 `web_search` 工具用的后端，
 * 这个只决定「用户或模型丢来一句查询时，把它拼成哪个站点的搜索地址」。
 */
enum class SearchEngine(val id: String, val label: String, private val template: String) {
    BAIDU("baidu", "百度", "https://www.baidu.com/s?wd=%s"),
    BING("bing", "必应", "https://www.bing.com/search?q=%s"),
    GOOGLE("google", "Google", "https://www.google.com/search?q=%s"),
    DUCKDUCKGO("duckduckgo", "DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    ;

    /** 把查询词拼成搜索地址。 */
    fun searchUrl(query: String): String =
        template.format(URLEncoder.encode(query, "UTF-8"))

    companion object {
        fun from(id: String?): SearchEngine = entries.firstOrNull { it.id == id } ?: BING
    }
}

/** 浏览器偏好。 */
data class BrowserSettings(
    val searchEngine: SearchEngine = SearchEngine.BING,
    /** 桌面版 UA 会让站点返回电脑端布局，部分页面在手机上反而更好用。 */
    val desktopUserAgent: Boolean = false,
) {
    val userAgent: String
        get() = if (desktopUserAgent) DESKTOP_UA else MOBILE_UA

    fun describe(): String = "${searchEngine.label} · ${if (desktopUserAgent) "桌面版" else "移动版"}"

    companion object {
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/124.0.0.0 Safari/537.36"

        private const val MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/124.0.0.0 Mobile Safari/537.36"
    }
}

@Serializable
private data class StoredBrowser(
    val searchEngine: String = "bing",
    val desktopUserAgent: Boolean = false,
)

class BrowserSettingsStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("qiqi_browser", Context.MODE_PRIVATE)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(): BrowserSettings {
        val raw = prefs.getString(KEY, null) ?: return BrowserSettings()
        val stored = runCatching { json.decodeFromString<StoredBrowser>(raw) }
            .getOrElse { StoredBrowser() }
        return BrowserSettings(
            searchEngine = SearchEngine.from(stored.searchEngine),
            desktopUserAgent = stored.desktopUserAgent,
        )
    }

    fun save(settings: BrowserSettings) {
        val stored = StoredBrowser(
            searchEngine = settings.searchEngine.id,
            desktopUserAgent = settings.desktopUserAgent,
        )
        prefs.edit().putString(KEY, json.encodeToString(StoredBrowser.serializer(), stored)).apply()
    }

    private companion object {
        const val KEY = "settings"
    }
}
