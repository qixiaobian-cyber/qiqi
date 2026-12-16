package com.qiqi.agent.memory

/**
 * 把记忆图谱导出成单文件 HTML。
 *
 * 为什么是静态 SVG 而不是 Canvas + JS：导出的东西要能双击打开、能存十年、能在任何
 * 浏览器里看。JS 一旦被禁或跑挂就是一张白纸，而 SVG 里每个点都是真实节点，
 * 鼠标悬停就能看到原文。
 */
object MemoryMapExport {

    private fun esc(text: String): String = buildString {
        text.forEach { ch ->
            when (ch) {
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '&' -> append("&amp;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }

    /** 视图坐标：归一化 0..1 乘以 1000，SVG 自己缩放。 */
    private const val SIZE = 1000f

    fun html(graph: MemoryGraphData, title: String, generatedAt: Long): String {
        val nodes = graph.nodes.associateBy { it.id }
        val builders = StringBuilder()
        graph.links.forEach { link ->
            val from = nodes[link.from] ?: return@forEach
            val to = nodes[link.to] ?: return@forEach
            val alpha = (0.10f + link.weight * 0.03f).coerceAtMost(0.5f)
            builders.append(
                "<line x1=\"${from.x * SIZE}\" y1=\"${from.y * SIZE}\" " +
                    "x2=\"${to.x * SIZE}\" y2=\"${to.y * SIZE}\" " +
                    "stroke=\"#44563A\" stroke-opacity=\"$alpha\" " +
                    "stroke-width=\"${1 + link.weight * 0.4}\" />\n",
            )
        }

        val dots = StringBuilder()
        graph.nodes.forEach { node ->
            val fill = when {
                node.scopeKey.startsWith("conv:") -> "#44563A"
                node.scopeKey.startsWith("bot:") || node.scopeKey.startsWith("group:") -> "#8A9A6B"
                else -> "#C9BFA2"
            }
            val radius = node.size * SIZE * 1.6f
            dots.append(
                "<circle cx=\"${node.x * SIZE}\" cy=\"${node.y * SIZE}\" r=\"$radius\" " +
                    "fill=\"$fill\" fill-opacity=\"${0.35f + (node.retention * 0.6f).toFloat()}\" " +
                    "stroke=\"#FFFDF7\" stroke-width=\"2\">" +
                    "<title>[${esc(scopeLabel(node.scopeKey))}] ${esc(node.text)}" +
                    "（留存 ${(node.retention * 100).toInt()}%）</title></circle>\n",
            )
        }

        val rows = graph.nodes.joinToString("\n") { node ->
            "<tr><td>${esc(scopeLabel(node.scopeKey))}</td><td>${esc(node.kind)}</td>" +
                "<td>${(node.retention * 100).toInt()}%</td><td>${esc(node.text)}</td></tr>"
        }

        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
            .format(java.util.Date(generatedAt))

        return """
<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${esc(title)}</title>
<style>
  :root { color-scheme: light; }
  body { margin: 0; padding: 24px; background: #F6F1E4; color: #2E2A22;
         font-family: -apple-system, "PingFang SC", "Microsoft YaHei", sans-serif; }
  h1 { font-size: 22px; margin: 0 0 6px; }
  .meta { font-size: 13px; color: #6B6455; margin-bottom: 18px; }
  .legend { font-size: 13px; color: #6B6455; margin-bottom: 10px; }
  .legend i { display: inline-block; width: 10px; height: 10px; border-radius: 50%; margin-right: 6px; }
  .canvas { background: #FFFDF7; border: 1px solid #E3DCC9; border-radius: 16px; padding: 8px; }
  table { width: 100%; border-collapse: collapse; margin-top: 18px; font-size: 13px; }
  th, td { text-align: left; padding: 8px 10px; border-bottom: 1px solid #E3DCC9; vertical-align: top; }
  th { color: #6B6455; font-weight: 600; }
  circle:hover { stroke: #44563A; stroke-width: 3; }
</style>
</head>
<body>
<h1>${esc(title)}</h1>
<div class="meta">共 ${graph.nodes.size} 条记忆 · ${graph.links.size} 条关联 · 导出于 $stamp</div>
<div class="legend">
  <i style="background:#44563A"></i>本对话
  <i style="background:#8A9A6B;margin-left:12px"></i>Bot / 群
  <i style="background:#C9BFA2;margin-left:12px"></i>全局
  · 圈越大越重要，颜色越实记得越牢；鼠标悬停看原文
</div>
<div class="canvas">
<svg viewBox="0 0 $SIZE $SIZE" width="100%" height="auto" role="img" aria-label="记忆图谱">
  <circle cx="500" cy="500" r="138" fill="none" stroke="#2E2A22" stroke-opacity="0.06" />
  <circle cx="500" cy="500" r="285" fill="none" stroke="#2E2A22" stroke-opacity="0.06" />
  <circle cx="500" cy="500" r="414" fill="none" stroke="#2E2A22" stroke-opacity="0.06" />
$builders$dots</svg>
</div>
<table>
<thead><tr><th>层</th><th>类型</th><th>留存</th><th>内容</th></tr></thead>
<tbody>
$rows
</tbody>
</table>
</body>
</html>
""".trimIndent()
    }

    private fun scopeLabel(scopeKey: String): String = when {
        scopeKey.startsWith("conv:") -> "本对话"
        scopeKey.startsWith("group:") -> "群聊"
        scopeKey.startsWith("bot:") -> "Bot"
        else -> "全局"
    }
}
