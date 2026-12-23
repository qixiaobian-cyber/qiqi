package com.qiqi.agent.browser

import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.core.tool.Tool
import com.qiqi.agent.core.tool.ToolRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** 一条搜索结果。 */
data class SearchHit(
    val title: String,
    val url: String,
    val snippet: String,
)

/**
 * 联网搜索。
 *
 * 后端可切换：内置 Bing 不需要任何配置，SearXNG 适合自建，
 * Tavily 适合要更高质量结果的场景。统一返回「标题 + 链接 + 摘要」，
 * 正文交给 web_fetch 按需抓，免得一次搜索就把几十 KB 塞进上下文。
 */
class WebSearchTool(
    private val configProvider: () -> SearchConfig = { SearchConfig() },
    private val client: OkHttpClient = defaultClient(),
) : Tool {

    override val spec = ToolSpec(
        name = "web_search",
        description = "联网搜索，返回若干条结果的标题、链接和摘要。" +
            "需要最新信息、你不确定的事实时用它；拿到链接后再用 web_fetch 读正文。",
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("query") {
                    put("type", "string")
                    put("description", "搜索关键词")
                }
                putJsonObject("limit") {
                    put("type", "integer")
                    put("description", "返回几条，默认 6，最多 10")
                }
            }
            put("required", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("query")) })
            put("additionalProperties", false)
        },
        risk = ToolRisk.READ_ONLY,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val args = runCatching { Json.parseToJsonElement(arguments).jsonObject }.getOrNull()
        val query = args?.get("query")?.jsonPrimitive?.contentOrNull?.trim()
            ?: return ToolResult("", "缺少参数 query", isError = true)
        if (query.isBlank()) return ToolResult("", "query 不能为空", isError = true)

        val config = configProvider()
        val limit = runCatching { args?.get("limit")?.jsonPrimitive?.contentOrNull?.toInt() }
            .getOrNull()?.coerceIn(1, 10) ?: config.limit
        val provider = config.activeProvider

        if (!provider.isUsable) {
            return ToolResult(
                "",
                "搜索服务没配置好：${provider.name} 需要填写地址。" +
                    "请让用户到设置 → 搜索服务里补上，或改用内置 Bing。",
                isError = true,
            )
        }

        return withContext(Dispatchers.IO) {
            val hits = runCatching {
                when (provider.protocol) {
                    SearchApiProtocol.BING_HTML -> searchBing(query, limit)
                    SearchApiProtocol.SEARXNG -> searchSearxng(provider, query, limit)
                    SearchApiProtocol.JSON -> searchJson(provider, query, limit)
                }
            }.getOrElse {
                return@withContext ToolResult("", "搜索失败：${it.message}", isError = true)
            }

            if (hits.isEmpty()) {
                ToolResult("", "没有搜到「$query」的结果。可以换个说法，或用 web_fetch 直接打开某个网址。")
            } else {
                ToolResult("", render(hits))
            }
        }
    }

    private fun render(hits: List<SearchHit>): String = buildString {
        appendLine("搜索到 ${hits.size} 条结果：")
        hits.forEachIndexed { index, hit ->
            appendLine()
            appendLine("${index + 1}. ${hit.title}")
            appendLine("   ${hit.url}")
            if (hit.snippet.isNotBlank()) appendLine("   ${hit.snippet}")
        }
        appendLine()
        append("需要细节就用 web_fetch 打开其中某个链接。")
    }

    // ---------- Bing ----------

    private fun searchBing(query: String, limit: Int): List<SearchHit> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val request = Request.Builder()
            .url("https://www.bing.com/search?q=$encoded&setlang=zh-CN&count=$limit")
            .header("User-Agent", USER_AGENT)
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
            return parseBing(response.body?.string().orEmpty(), limit)
        }
    }

    /** 用正则而不是 HTML 解析库：只认三种固定结构，Jsoup 会给包加几百 KB。 */
    private fun parseBing(html: String, limit: Int): List<SearchHit> {
        val hits = mutableListOf<SearchHit>()
        val blocks = Regex("""<li class="b_algo".*?</li>""", RegexOption.DOT_MATCHES_ALL).findAll(html)

        for (block in blocks) {
            if (hits.size >= limit) break
            val chunk = block.value
            val title = Regex(
                """<h2[^>]*>\s*<a[^>]*href="([^"]+)"[^>]*>(.*?)</a>""",
                RegexOption.DOT_MATCHES_ALL,
            ).find(chunk) ?: continue

            val url = title.groupValues[1]
            val titleText = clean(title.groupValues[2])
            if (url.startsWith("javascript:") || titleText.isBlank()) continue

            val snippet = Regex("""<p[^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
                .find(chunk)?.groupValues?.get(1)?.let { clean(it) }.orEmpty()

            hits += SearchHit(title = titleText, url = url, snippet = snippet.take(200))
        }
        return hits
    }

    // ---------- SearXNG ----------

    private fun searchSearxng(profile: SearchProviderProfile, query: String, limit: Int): List<SearchHit> {
        val base = profile.baseUrl.trim().trimEnd('/')
        val path = profile.searchPath.ifBlank { "/search" }
        val url = "$base$path?q=${URLEncoder.encode(query, "UTF-8")}&format=json"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException(
                    if (response.code == 403) {
                        "实例返回 403，可能没开 JSON 输出（需在 settings.yml 里允许 format=json）"
                    } else {
                        "HTTP ${response.code}"
                    },
                )
            }
            val root = runCatching { Json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject }
                .getOrElse { throw IllegalStateException("返回的不是 JSON") }

            val results = root["results"]?.jsonArray ?: return emptyList()
            return results.take(limit).mapNotNull { element ->
                val item = element.jsonObject
                val link = item["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                SearchHit(
                    title = item["title"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { link },
                    url = link,
                    snippet = item["content"]?.jsonPrimitive?.contentOrNull.orEmpty().take(200),
                )
            }
        }
    }

    // ---------- 通用 JSON 搜索接口（Keenable、Tavily 及自定义） ----------

    private fun searchJson(profile: SearchProviderProfile, query: String, limit: Int): List<SearchHit> {
        val base = profile.baseUrl.trim().trimEnd('/')
        val path = jsonPath(profile)
        val url = "$base$path"
        val body = buildJsonObject {
            put("query", query)
            put("max_results", limit)
            put("snippet_max_length", 240)
        }
        val builder = Request.Builder().header("User-Agent", USER_AGENT).header("Accept", "application/json")
        if (profile.apiKey.isNotBlank() && profile.apiKeyHeader.isNotBlank()) {
            builder.header(profile.apiKeyHeader, profile.apiKeyPrefix + profile.apiKey)
        }
        profile.headers.forEach { (name, value) -> if (name.isNotBlank()) builder.header(name, value) }
        if (profile.method.equals("GET", ignoreCase = true)) {
            builder.url("$url?query=${URLEncoder.encode(query, "UTF-8")}&max_results=$limit").get()
        } else {
            builder.url(url).post(body.toString().toRequestBody("application/json".toMediaType()))
        }

        client.newCall(builder.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = runCatching {
                    val err = Json.parseToJsonElement(raw).jsonObject
                    err.string("message") ?: err.string("error") ?: err.string("detail")
                }.getOrNull()
                val code = when (response.code) {
                    401 -> "API Key 无效"
                    402 -> "余额不足"
                    429 -> "请求太频繁或额度用完"
                    else -> "HTTP ${response.code}"
                }
                throw IllegalStateException(if (detail.isNullOrBlank()) code else "$code：$detail")
            }
            val root = runCatching { Json.parseToJsonElement(raw) }.getOrNull()
                ?: throw IllegalStateException("返回的不是 JSON")
            val items = findResults(root)
            return items.take(limit).mapNotNull { element ->
                val item = element as? JsonObject ?: return@mapNotNull null
                val link = item.string("url") ?: item.string("link") ?: return@mapNotNull null
                val snippet = item.string(profile.snippetField)
                    ?: item.string("snippet")
                    ?: item.string("content")
                    ?: item.string("description")
                    ?: item.string("text")
                    ?: ""
                SearchHit(
                    title = item.string("title").orEmpty().ifBlank { link },
                    url = link,
                    snippet = clean(snippet).take(200),
                )
            }
        }
    }

    /** Keenable 没有 Key 时只能走 /public 路径。 */
    private fun jsonPath(profile: SearchProviderProfile): String {
        val path = profile.searchPath.ifBlank { "/v1/search" }
        val keenable = profile.baseUrl.contains("keenable.ai")
        if (keenable && profile.apiKey.isBlank() && path == "/v1/search") return "/v1/search/public"
        return path
    }

    /** 兼容 {results:[...]}、{data:{results:[...]}}、{data:[...]}、顶层数组这几种形状。 */
    private fun findResults(root: JsonElement): List<JsonElement> {
        if (root is JsonArray) return root
        val obj = root as? JsonObject ?: return emptyList()
        obj["results"]?.let { return it.jsonArrayOrEmpty() }
        obj["data"]?.let { data ->
            if (data is JsonArray) return data
            (data as? JsonObject)?.get("results")?.let { return it.jsonArrayOrEmpty() }
        }
        obj["items"]?.let { return it.jsonArrayOrEmpty() }
        obj["organic"]?.let { return it.jsonArrayOrEmpty() }
        return emptyList()
    }

    private fun JsonElement.jsonArrayOrEmpty(): List<JsonElement> = (this as? JsonArray) ?: emptyList()

    private fun JsonObject.string(key: String): String? =
        (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull

    private fun clean(raw: String): String = raw
        .replace(Regex("<[^>]+>"), "")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&nbsp;", " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    companion object {
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}

object WebSearchTools {
    fun registry(configProvider: () -> SearchConfig = { SearchConfig() }): ToolRegistry =
        ToolRegistry(listOf(WebSearchTool(configProvider)))
}
