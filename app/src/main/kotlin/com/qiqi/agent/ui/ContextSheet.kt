package com.qiqi.agent.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin
import com.qiqi.agent.ui.theme.AppElevation
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.ScrimNone

/**
 * 顶栏的上下文圆环。
 *
 * 占比很小时弧短得看不出来，所以在弧的末端补一个点标位置——
 * 一圈轨道加一个点，用户扫一眼就知道用了多少。
 */
@Composable
internal fun ContextRing(ratio: Float) {
    val track = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    val ink = MaterialTheme.colorScheme.onSurface
    Canvas(modifier = Modifier.size(18.dp)) {
        val stroke = 1.6.dp.toPx()
        val radius = size.minDimension / 2 - stroke / 2
        drawCircle(color = track, radius = radius, style = Stroke(stroke))

        val sweep = 360f * ratio.coerceIn(0f, 1f)
        if (sweep > 1f) {
            drawArc(
                color = ink,
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(stroke / 2, stroke / 2),
                size = Size(size.width - stroke, size.height - stroke),
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        val angle = Math.toRadians((-90f + sweep).toDouble())
        drawCircle(
            color = ink,
            radius = 2.2.dp.toPx(),
            center = Offset(
                center.x + (radius * cos(angle)).toFloat(),
                center.y + (radius * sin(angle)).toFloat(),
            ),
        )
    }
}

/** 新会话的图标：虚线圆。临时对话开着时圆里补一个勾。 */
@Composable
internal fun TempChatRing(active: Boolean) {
    val ink = MaterialTheme.colorScheme.onSurface
    Canvas(modifier = Modifier.size(18.dp)) {
        val stroke = 1.5.dp.toPx()
        drawCircle(
            color = ink,
            radius = size.minDimension / 2 - stroke / 2,
            style = Stroke(
                width = stroke,
                pathEffect = PathEffect.dashPathEffect(
                    floatArrayOf(3.dp.toPx(), 2.5.dp.toPx()),
                ),
            ),
        )
        if (!active) return@Canvas
        val check = Path().apply {
            moveTo(size.width * 0.30f, size.height * 0.52f)
            lineTo(size.width * 0.44f, size.height * 0.66f)
            lineTo(size.width * 0.70f, size.height * 0.36f)
        }
        drawPath(check, color = ink, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** 上下文窗口面板。右上角弹出，宽度接近满屏。 */
@Composable
internal fun ContextSheet(
    usage: ContextUsage,
    compressing: Boolean,
    summaryUpTo: Int,
    onCompress: () -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimNone)
            .clickable(onClick = onDismiss),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 64.dp, end = 16.dp)
                .fillMaxWidth(0.93f)
                .shadow(18.dp, RoundedCornerShape(AppRadius.XLarge), clip = false)
                .clip(RoundedCornerShape(AppRadius.XLarge))
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Text(
                text = "上下文窗口",
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${formatPercent(usage.percent)} 已用",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${formatTokenCount(usage.used)} / ${formatTokenCount(usage.window)}",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(10.dp))

            UsageBar(usage)

            Spacer(Modifier.height(16.dp))

            usage.segments.forEach { segment ->
                UsageRow(
                    color = Color(segment.kind.color),
                    label = segment.kind.label,
                    tokens = segment.tokens,
                    percent = usage.percentOf(segment.tokens),
                )
            }
            UsageRow(
                color = Color(ContextUsage.RESERVE_COLOR),
                label = "自动压缩预留",
                tokens = usage.reserve,
                percent = usage.percentOf(usage.reserve),
            )
            UsageRow(
                color = Color(ContextUsage.REMAINING_COLOR),
                label = "剩余空间",
                tokens = usage.remaining,
                percent = usage.percentOf(usage.remaining),
            )

            if (summaryUpTo > 0) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "早前 $summaryUpTo 条消息已压成摘要，原文仍保留在会话里",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(
                        text = "关闭",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onCompress, enabled = !compressing) {
                    Text(
                        text = if (compressing) "压缩中…" else "压缩上下文",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (compressing) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                }
            }
        }
    }
}

/** 多色分段进度条。每段按 token 数分配宽度，总长恒为窗口大小。 */
@Composable
private fun UsageBar(usage: ContextUsage) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color(ContextUsage.REMAINING_COLOR)),
    ) {
        usage.bars().filter { it.weight > 0 }.forEach { bar ->
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .weight(bar.weight.toFloat())
                    .background(Color(bar.color)),
            )
        }
    }
}

@Composable
private fun UsageRow(color: Color, label: String, tokens: Int, percent: Float) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(color),
        )
        Spacer(Modifier.width(9.dp))
        Text(
            text = label,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = formatTokenCount(tokens),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.width(64.dp),
        )
        Text(
            text = formatPercent(percent),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.width(52.dp),
        )
    }
}
