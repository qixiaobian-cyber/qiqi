package com.qiqi.agent.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.memory.GraphNode
import com.qiqi.agent.memory.MemoryGraphData
import com.qiqi.agent.memory.MemoryGraphLayout
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/**
 * 记忆图谱。
 *
 * 同心圆：内圈是当前对话，中圈是 Bot / 群，外圈是全局。点一个点看它是什么，
 * 再点空白取消。没有力导向动画——位置稳定比好看重要，用户要能记住「我那条在哪」。
 */
@Composable
fun MemoryGraphScreen(
    graph: MemoryGraphData?,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    onExport: () -> Unit,
    onBack: () -> Unit,
) {
    val data = graph ?: MemoryGraphData(emptyList(), emptyList())
    val selected = data.nodes.firstOrNull { it.id == selectedId }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = CircleShape,
                modifier = Modifier.size(38.dp).clickable(onClick = onBack),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    QiIcon(QiIcon.Back, size = 17.dp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            Text(
                "记忆图谱",
                fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.Center),
            )
            TextButton(
                onClick = onExport,
                modifier = Modifier.align(Alignment.CenterEnd),
                enabled = !data.nodes.isEmpty(),
            ) { Text("导出 HTML", fontSize = 13.sp) }
        }

        if (data.nodes.isEmpty()) {
            Text(
                "还没有记忆可以画。",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            return@Column
        }

        val accent = MaterialTheme.colorScheme.primary
        val soft = MaterialTheme.colorScheme.secondaryContainer
        val ink = MaterialTheme.colorScheme.onSurfaceVariant

        var canvasSize = 1f
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 12.dp)
                .pointerInput(data) {
                    detectTapGestures { offset ->
                        val width = size.width.toFloat()
                        val height = size.height.toFloat()
                        val scale = minOf(width, height)
                        val nx = (offset.x - (width - scale) / 2f) / scale
                        val ny = (offset.y - (height - scale) / 2f) / scale
                        onSelect(MemoryGraphLayout.pick(data, nx, ny)?.id)
                    }
                },
        ) {
            canvasSize = minOf(size.width, size.height)
            val left = (size.width - canvasSize) / 2f
            val top = (size.height - canvasSize) / 2f
            fun point(x: Float, y: Float) = Offset(left + x * canvasSize, top + y * canvasSize)

            // 三个环，提示分层；最外的环贴着「全局」
            listOf(0.30f, 0.62f, 0.90f).forEach { ring ->
                drawCircle(
                    color = ink.copy(alpha = 0.08f),
                    radius = ring * 0.46f * canvasSize,
                    center = point(0.5f, 0.5f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f),
                )
            }

            val byId = data.nodes.associateBy { it.id }
            data.links.forEach { link ->
                val from = byId[link.from] ?: return@forEach
                val to = byId[link.to] ?: return@forEach
                drawLine(
                    color = accent.copy(alpha = (0.10f + link.weight * 0.03f).coerceAtMost(0.45f)),
                    start = point(from.x, from.y),
                    end = point(to.x, to.y),
                    strokeWidth = 1f + link.weight * 0.3f,
                )
            }

            data.nodes.forEach { node ->
                val nodeColor = colorOf(node, accent, soft)
                val radius = node.size * canvasSize
                val isSelected = node.id == selectedId
                drawCircle(
                    color = if (isSelected) accent else nodeColor,
                    radius = radius,
                    center = point(node.x, node.y),
                )
                if (isSelected) {
                    drawCircle(
                        color = accent.copy(alpha = 0.35f),
                        radius = radius * 1.9f,
                        center = point(node.x, node.y),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f),
                    )
                }
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(AppRadius.Medium),
            border = cardBorderStroke(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                if (selected == null) {
                    Text(
                        "点一个点看它记的是什么。内圈是本对话，中圈是 Bot / 群，外圈是全局。",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = ink,
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            when {
                                selected.scopeKey.startsWith("conv:") -> "本对话"
                                selected.scopeKey.startsWith("group:") -> "这个群"
                                selected.scopeKey.startsWith("bot:") -> "这个 Bot"
                                else -> "全局"
                            },
                            fontSize = 12.sp,
                            color = accent,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${selected.kind} · ${(selected.retention * 100).toInt()}%",
                            fontSize = 12.sp,
                            color = ink,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        selected.text,
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** 颜色编码分层：对话最「新」（强调色），全局最淡。 */
private fun colorOf(node: GraphNode, accent: Color, soft: Color): Color = when {
    node.scopeKey.startsWith("conv:") -> accent.copy(alpha = 0.55f + (node.retention * 0.35f).toFloat())
    node.scopeKey.startsWith("bot:") || node.scopeKey.startsWith("group:") ->
        soft.copy(alpha = 0.75f)

    else -> accent.copy(alpha = 0.28f)
}
