package com.qiqi.agent.browser

import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.core.tool.Tool
import com.qiqi.agent.core.tool.ToolRegistry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

private fun parseArgs(raw: String) =
    runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrElse { buildJsonObject { } }

private fun schema(build: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) =
    buildJsonObject {
        put("type", "object")
        putJsonObject("properties") { build() }
        put("additionalProperties", false)
    }

private fun param(b: kotlinx.serialization.json.JsonObjectBuilder, n: String, t: String, d: String) {
    b.putJsonObject(n) {
        put("type", t)
        put("description", d)
    }
}

/** 打开网页并提取正文。 */
class BrowserOpenTool(private val engine: BrowserEngine) : Tool {
    override val spec = ToolSpec(
        name = "browser_open",
        description = "打开一个网页并返回标题与正文。会执行 JavaScript，能处理动态渲染的页面。" +
            "需要登录或交互的页面，打开后用 browser_elements 查看可点击元素。" +
            "也可以直接传搜索词，会用当前配置的搜索引擎搜索。",
        parameters = schema {
            param(this, "url", "string", "完整 URL，或要搜索的关键词")
        },
        risk = ToolRisk.READ_ONLY,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val input = parseArgs(arguments)["url"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: return ToolResult("", "缺少参数 url", isError = true)
        if (input.isEmpty()) return ToolResult("", "缺少参数 url", isError = true)

        // 不是 URL 就当搜索词，省掉模型自己拼各站点搜索地址的功夫
        val url = if (input.startsWith("http://") || input.startsWith("https://")) {
            input
        } else {
            engine.searchUrl(input)
        }

        val opened = engine.open(url)
        if (opened.isFailure) {
            return ToolResult("", "打开失败：${opened.exceptionOrNull()?.message}", isError = true)
        }

        val title = engine.title().getOrDefault("")
        val text = engine.extractText().getOrDefault("")
        val body = buildString {
            if (title.isNotBlank()) appendLine("标题：$title")
            appendLine("地址：${opened.getOrNull() ?: url}")
            appendLine()
            appendLine(text.take(6000).ifBlank { "（页面没有可见文本）" })
            if (text.length > 6000) append("\n…（正文已截断，共 ${text.length} 字符）")
        }
        return ToolResult("", body)
    }
}

/** 列出页面上的可交互元素。 */
class BrowserElementsTool(private val engine: BrowserEngine) : Tool {
    override val spec = ToolSpec(
        name = "browser_elements",
        description = "列出当前网页上可点击或可输入的元素，带编号。用 browser_click / browser_fill 按编号操作。",
        parameters = schema { },
        risk = ToolRisk.READ_ONLY,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val result = engine.listInteractive()
        if (result.isFailure) {
            return ToolResult("", "读取失败：${result.exceptionOrNull()?.message}", isError = true)
        }
        val elements = result.getOrThrow()
        if (elements.isEmpty()) {
            return ToolResult("", "当前页面没有找到可交互元素。")
        }
        val text = buildString {
            appendLine("共 ${elements.size} 个可交互元素：")
            elements.forEach { el ->
                val kind = when {
                    el.tag == "input" || el.tag == "textarea" -> "输入框"
                    el.tag == "a" -> "链接"
                    el.tag == "button" -> "按钮"
                    else -> el.tag
                }
                val label = el.label.ifBlank { "（无文字）" }
                appendLine("#${el.index} $kind「$label」")
            }
        }
        return ToolResult("", text)
    }
}

/** 点击页面元素。 */
class BrowserClickTool(private val engine: BrowserEngine) : Tool {
    override val spec = ToolSpec(
        name = "browser_click",
        description = "点击网页上指定编号的元素。编号来自 browser_elements。",
        parameters = schema {
            param(this, "index", "integer", "元素编号")
        },
        risk = ToolRisk.SENSITIVE_WRITE,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val index = parseArgs(arguments)["index"]?.jsonPrimitive?.intOrNull
            ?: return ToolResult("", "缺少参数 index", isError = true)
        val result = engine.clickElement(index)
        return result.fold(
            onSuccess = { ToolResult("", "$it。可再次调用 browser_open 或 browser_elements 查看结果。") },
            onFailure = { ToolResult("", it.message ?: "点击失败", isError = true) },
        )
    }
}

/** 向输入框填值。 */
class BrowserFillTool(private val engine: BrowserEngine) : Tool {
    override val spec = ToolSpec(
        name = "browser_fill",
        description = "向网页上指定编号的输入框填入文字。编号来自 browser_elements。",
        parameters = schema {
            param(this, "index", "integer", "输入框编号")
            param(this, "text", "string", "要填入的文字")
        },
        risk = ToolRisk.SENSITIVE_WRITE,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val args = parseArgs(arguments)
        val index = args["index"]?.jsonPrimitive?.intOrNull
            ?: return ToolResult("", "缺少参数 index", isError = true)
        val text = args["text"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult("", "缺少参数 text", isError = true)

        val result = engine.fillElement(index, text)
        return result.fold(
            onSuccess = { ToolResult("", it) },
            onFailure = { ToolResult("", it.message ?: "填入失败", isError = true) },
        )
    }
}

/** 执行自定义 JS，用于处理前三者覆盖不到的场景。 */
class BrowserEvalTool(private val engine: BrowserEngine) : Tool {
    override val spec = ToolSpec(
        name = "browser_eval",
        description = "在当前页面执行一段 JavaScript 并返回结果。仅在 browser_open/elements/click/fill 无法完成任务时使用。",
        parameters = schema {
            param(this, "script", "string", "要执行的 JS 表达式")
        },
        risk = ToolRisk.SENSITIVE_WRITE,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val script = parseArgs(arguments)["script"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult("", "缺少参数 script", isError = true)
        val result = engine.evaluate(script)
        return result.fold(
            onSuccess = { ToolResult("", it.ifBlank { "（无返回值）" }) },
            onFailure = { ToolResult("", it.message ?: "执行失败", isError = true) },
        )
    }
}

object BrowserTools {
    fun registry(engine: BrowserEngine): ToolRegistry = ToolRegistry(
        listOf(
            BrowserOpenTool(engine),
            BrowserElementsTool(engine),
            BrowserClickTool(engine),
            BrowserFillTool(engine),
            BrowserEvalTool(engine),
        )
    )
}
