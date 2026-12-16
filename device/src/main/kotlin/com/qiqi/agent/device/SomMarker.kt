package com.qiqi.agent.device

/** 屏幕上可交互元素的抽象，与 Android 类型解耦，便于单元测试。 */
data class UiNode(
    /** 元素在屏幕上的矩形，坐标为像素。 */
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    /** 用于展示的文本：contentDescription 优先，其次 text。 */
    val label: String = "",
    val className: String = "",
    val clickable: Boolean = false,
    val editable: Boolean = false,
    val scrollable: Boolean = false,
    val enabled: Boolean = true,
    val visible: Boolean = true,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val area: Int get() = width * height
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2

    /** 是否值得标注给模型：可交互、有面积、在屏幕内。 */
    fun isMarkable(): Boolean {
        if (!visible || !enabled) return false
        if (area <= 0) return false
        if (!clickable && !editable && !scrollable) return false
        // 过滤掉过小的元素：多半是装饰或误命中，标注后反而干扰模型
        if (width < MIN_SIZE && height < MIN_SIZE) return false
        return true
    }

    private companion object {
        const val MIN_SIZE = 8
    }
}

/** 一个被标注的元素：编号 + 原始节点。 */
data class Mark(
    val index: Int,
    val node: UiNode,
)

/**
 * 把屏幕元素整理成带编号的标注列表。
 *
 * 为什么需要这个：纯无障碍树对 Flutter / Compose / Canvas 界面信息不足，
 * 纯截图又无法精确点击。在截图上给元素画编号，模型只需回答编号，就能同时
 * 拿到视觉上下文和精确坐标。
 *
 * 去重策略：无障碍树里父子节点常有完全相同的矩形（容器 + 子控件），
 * 保留最内层（面积最小）的那个，否则同一个位置会标出两个编号。
 */
object SomMarker {

    /** 单屏最多标注多少个元素。太多会让模型难以选择，也拖慢推理。 */
    const val MAX_MARKS = 60

    fun buildMarks(nodes: List<UiNode>, screenWidth: Int, screenHeight: Int): List<Mark> {
        val candidates = nodes.asSequence()
            .filter { it.isMarkable() }
            .filter { it.right > 0 && it.bottom > 0 }
            .filter { it.left < screenWidth && it.top < screenHeight }
            .toList()

        val deduped = dedupeByGeometry(candidates)
            .sortedWith(compareBy({ it.top }, { it.left }))
            .take(MAX_MARKS)

        return deduped.mapIndexed { index, node -> Mark(index + 1, node) }
    }

    /**
     * 矩形完全相同的节点只留一个：优先可编辑，其次可点击，最后面积最小。
     * 面积最小的通常是最内层真实控件。
     */
    private fun dedupeByGeometry(nodes: List<UiNode>): List<UiNode> {
        val grouped = nodes.groupBy { listOf(it.left, it.top, it.right, it.bottom) }
        return grouped.values.map { same ->
            same.sortedWith(
                compareByDescending<UiNode> { it.editable }
                    .thenByDescending { it.clickable }
                    .thenBy { it.area }
            ).first()
        }
    }

    /** 生成给模型看的元素清单文本。 */
    fun describe(marks: List<Mark>): String {
        if (marks.isEmpty()) return "当前界面没有找到可交互元素。"
        return marks.joinToString("\n") { mark ->
            val node = mark.node
            val kind = when {
                node.editable -> "输入框"
                node.scrollable -> "可滚动区域"
                node.clickable -> "可点击"
                else -> "元素"
            }
            val label = node.label.trim().take(40).ifBlank { node.className.substringAfterLast('.').ifBlank { kind } }
            "#${mark.index} $kind「$label」(${node.centerX},${node.centerY})"
        }
    }
}
