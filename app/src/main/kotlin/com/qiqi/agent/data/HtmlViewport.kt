package com.qiqi.agent.data

/**
 * 给 HTML 补 viewport 声明。
 *
 * WebView 与 Chrome 的差别很大程度上来自这行：页面没写 viewport 时，WebView 会按
 * 「桌面宽度 + 字体放大」去排，于是字变大、右边被裁掉——看起来就是「排版不对」。
 * 补一条 `width=device-width, initial-scale=1` 之后两边才一致。
 */
object HtmlViewport {

    private const val VIEWPORT = """<meta name="viewport" content="width=device-width, initial-scale=1">"""

    /** 页面上已经有 viewport 就原样返回，绝不覆盖作者写的东西。 */
    fun ensureViewport(html: String): String {
        val lower = html.lowercase()
        if (Regex("""<meta[^>]+name\s*=\s*["']?viewport""").containsMatchIn(lower)) return html

        val headIndex = lower.indexOf("<head")
        if (headIndex >= 0) {
            val headClose = html.indexOf('>', headIndex)
            if (headClose > 0) {
                return html.substring(0, headClose + 1) + VIEWPORT + html.substring(headClose + 1)
            }
        }
        // 没有 head（甚至是片段）：直接把 viewport 放最前面，浏览器都会认
        return VIEWPORT + html
    }
}
