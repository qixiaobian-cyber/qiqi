package com.qiqi.agent.tools.web

import com.qiqi.agent.core.tool.Tool
import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.tools.fs.parseArgs
import com.qiqi.agent.tools.fs.stringArg
import com.qiqi.agent.tools.fs.truncate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** 抓取网页正文。只做 HTTP GET + HTML 转文本，不执行 JS——动态页面交给浏览器工具。 */
class WebFetchTool(
    private val client: OkHttpClient = defaultClient(),
) : Tool {
    override val spec = ToolSpec(
        name = "web_fetch",
        description = "抓取一个网页的正文并转为纯文本。只处理静态 HTML，不执行 JavaScript。" +
            "需要登录或依赖脚本渲染的页面请改用浏览器工具。",
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("url") {
                    put("type", "string")
                    put("description", "完整 URL，需以 http:// 或 https:// 开头")
                }
            }
            put("required", buildJsonArray { add(JsonPrimitive("url")) })
            put("additionalProperties", false)
        },
        risk = ToolRisk.READ_ONLY,
    )

    override suspend fun execute(arguments: String): ToolResult = withContext(Dispatchers.IO) {
        val url = parseArgs(arguments).stringArg("url")
            ?: return@withContext ToolResult("", "缺少参数 url", isError = true)
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return@withContext ToolResult("", "URL 必须以 http:// 或 https:// 开头", isError = true)
        }

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,text/plain")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext ToolResult("", "HTTP ${response.code}", isError = true)
                }
                val contentType = response.header("Content-Type").orEmpty()
                val body = response.body?.string().orEmpty()
                val text = if (contentType.contains("html", ignoreCase = true)) {
                    Html.toText(body)
                } else {
                    body
                }
                ToolResult("", truncate(text.ifBlank { "（页面无正文）" }))
            }
        } catch (e: Exception) {
            ToolResult("", "抓取失败：${e.message}", isError = true)
        }
    }

    companion object {
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
}

/** 极简 HTML 转文本：去掉 script/style，保留段落结构。 */
internal object Html {

    fun toText(html: String): String {
        var text = html
        text = text.replace(Regex("(?is)<(script|style|noscript|svg)[^>]*>.*?</\\1>"), " ")
        text = text.replace(Regex("(?i)<br\\s*/?>"), "\n")
        text = text.replace(Regex("(?i)</(p|div|li|tr|h[1-6])>"), "\n")
        text = text.replace(Regex("(?i)<li[^>]*>"), "- ")
        text = text.replace(Regex("(?s)<[^>]+>"), " ")
        text = text.replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
        text = text.replace(Regex("[ \\t\\x0B\\f\\r]+"), " ")
        text = text.replace(Regex("\\n{3,}"), "\n\n")
        return text.lines().joinToString("\n") { it.trim() }.trim()
    }
}
