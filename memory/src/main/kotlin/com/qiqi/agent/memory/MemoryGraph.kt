package com.qiqi.agent.memory

import kotlin.math.cos
import kotlin.math.sin

/** 图谱上的一个点：位置已归一化到 0..1，画布只负责放大。 */
data class GraphNode(
    val id: String,
    val scopeKey: String,
    val text: String,
    val x: Float,
    val y: Float,
    /** 归一化半径 0..1，界面乘画布尺寸。 */
    val size: Float,
    val retention: Double,
    val heat: Int,
    val kind: String,
)

/** 两点之间的关联，权重是共享二元组的个数。 */
data class GraphLink(val from: String, val to: String, val weight: Int)

data class MemoryGraphData(
    val nodes: List<GraphNode>,
    val links: List<GraphLink>,
)

/**
 * 记忆图谱的布局。
 *
 * 同心圆而不是力导向：力导向每次跑出来位置都不一样，用户第二天再看会认不出自己那条记忆。
 * 圆环按层分：当前对话在最内圈，Bot/群在中圈，全局在最外圈——「越靠里越贴身」这件事
 * 直接由图上的位置表达出来，不需要图例。
 */
object MemoryGraphLayout {

    /** 每个作用域落在哪个环上。 */
    private fun ringOf(scopeKey: String): Float = when {
        scopeKey.startsWith("conv:") -> 0.30f
        scopeKey.startsWith("bot:") || scopeKey.startsWith("group:") -> 0.62f
        else -> 0.90f
    }

    /**
     * @param maxLinks 关联线上限；全连会变成一团毛线，没有阅读价值。
     * @param minShared 少于这么多个共享二元组就不连线。
     */
    fun build(
        items: List<Pair<MemoryScope, MemoryItem>>,
        maxLinks: Int = 60,
        minShared: Int = 2,
        retention: (MemoryItem) -> Double = { 1.0 },
    ): MemoryGraphData {
        if (items.isEmpty()) return MemoryGraphData(emptyList(), emptyList())

        // 同层内均匀铺在环上；层与层之间错开起始角，避免三层连成一条直线
        val byRing = items.groupBy { ringOf(it.first.key) }.toSortedMap()
        val nodes = mutableListOf<GraphNode>()
        byRing.forEach { (ring, group) ->
            val offset = if (group.first().first.key == "global") 0.9f else 0.35f
            group.forEachIndexed { index, pair ->
                val (scope, item) = pair
                val angle = offset + (index.toFloat() / group.size) * (2 * Math.PI).toFloat()
                val score = retention(item)
                nodes += GraphNode(
                    id = "${scope.key}/${item.id}",
                    scopeKey = scope.key,
                    text = item.text,
                    x = 0.5f + ring * 0.46f * cos(angle),
                    y = 0.5f + ring * 0.46f * sin(angle),
                    size = 0.012f + item.heat * 0.004f + (score * 0.01).toFloat(),
                    retention = score,
                    heat = item.heat,
                    kind = item.kind,
                )
            }
        }

        // 只连同层：跨层连线会让人以为「对话里的这条属于全局」
        val links = mutableListOf<GraphLink>()
        items.groupBy { it.first.key }.forEach { (_, group) ->
            val grams = group.map { MemoryEngine.bigrams(it.second.text) }
            for (i in group.indices) {
                for (j in i + 1 until group.size) {
                    val shared = grams[i].count { it in grams[j] }
                    if (shared < minShared) continue
                    links += GraphLink(
                        from = "${group[i].first.key}/${group[i].second.id}",
                        to = "${group[j].first.key}/${group[j].second.id}",
                        weight = shared,
                    )
                }
            }
        }
        return MemoryGraphData(
            nodes = nodes,
            links = links.sortedByDescending { it.weight }.take(maxLinks),
        )
    }

    /** 点选命中测试：屏幕坐标转归一化后找最近的点。 */
    fun pick(data: MemoryGraphData, x: Float, y: Float, tolerance: Float = 0.04f): GraphNode? =
        data.nodes.minByOrNull { node ->
            val dx = node.x - x
            val dy = node.y - y
            dx * dx + dy * dy
        }?.takeIf { node ->
            val dx = node.x - x
            val dy = node.y - y
            dx * dx + dy * dy <= tolerance * tolerance
        }
}
