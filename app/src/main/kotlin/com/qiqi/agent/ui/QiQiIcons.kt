package com.qiqi.agent.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * 手绘线条图标。
 *
 * 全部在 24 格网格上用 Canvas 画，不引图标库也不放位图：包体不涨，
 * 深浅色自动跟随内容色，粗细随字号统一。
 */
enum class QiIcon {
    Menu, Close, Check, ChevronDown, ChevronRight, ChevronLeft, Back,
    Plus, ArrowUp, Play, Pause, Stop,
    Pencil, Search, Browser, Terminal, List, Trash,
    Speaker, Bell, Battery, Bolt, Gear, Clock,
    Sparkle, Robot, Mask, Cloud, Grid, Folder, Document, Upload, Keyboard, Music,
    Refresh, Flag, Copy, Share, More, Target, Shield, Mic, Image, Camera,
    Circle, CircleHalf, Info, Eye, Layers, Heart, Chart, Chat, Palette, Branch,
    MoreVertical, Reply,
}

@Composable
fun QiIcon(
    icon: QiIcon,
    size: Dp = 20.dp,
    color: Color = LocalContentColor.current,
    stroke: Dp = 1.7.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val u = this.size.minDimension / 24f
        val w = stroke.toPx()
        val c = color
        fun p(x: Float, y: Float) = Offset(x * u, y * u)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(c, p(x1, y1), p(x2, y2), w, StrokeCap.Round)

        fun poly(vararg xy: Float) {
            val path = Path().apply {
                moveTo(xy[0] * u, xy[1] * u)
                var i = 2
                while (i < xy.size) {
                    lineTo(xy[i] * u, xy[i + 1] * u)
                    i += 2
                }
            }
            drawPath(path, c, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        fun round(x: Float, y: Float, wd: Float, h: Float, r: Float = 2f, filled: Boolean = false) {
            drawRoundRect(
                color = c,
                topLeft = p(x, y),
                size = Size(wd * u, h * u),
                cornerRadius = CornerRadius(r * u),
                style = if (filled) androidx.compose.ui.graphics.drawscope.Fill
                else Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        fun ring(cx: Float, cy: Float, r: Float, filled: Boolean = false) = drawCircle(
            color = c,
            radius = r * u,
            center = p(cx, cy),
            style = if (filled) androidx.compose.ui.graphics.drawscope.Fill else Stroke(w),
        )

        fun arc(cx: Float, cy: Float, r: Float, start: Float, sweep: Float) = drawArc(
            color = c,
            startAngle = start,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = p(cx - r, cy - r),
            size = Size(2 * r * u, 2 * r * u),
            style = Stroke(w, cap = StrokeCap.Round),
        )

        when (icon) {
            QiIcon.Menu -> {
                line(4f, 7f, 20f, 7f); line(4f, 12f, 20f, 12f); line(4f, 17f, 14f, 17f)
            }
            QiIcon.Close -> {
                line(6.5f, 6.5f, 17.5f, 17.5f); line(17.5f, 6.5f, 6.5f, 17.5f)
            }
            QiIcon.Check -> poly(5f, 13f, 10f, 18f, 19f, 6.5f)
            QiIcon.ChevronDown -> poly(6f, 9.5f, 12f, 15.5f, 18f, 9.5f)
            QiIcon.ChevronRight -> poly(9.5f, 6f, 15.5f, 12f, 9.5f, 18f)
            QiIcon.ChevronLeft -> poly(14.5f, 6f, 8.5f, 12f, 14.5f, 18f)
            QiIcon.Back -> {
                line(19f, 12f, 5.5f, 12f); poly(11f, 5.5f, 4.5f, 12f, 11f, 18.5f)
            }
            QiIcon.Plus -> {
                line(12f, 5.5f, 12f, 18.5f); line(5.5f, 12f, 18.5f, 12f)
            }
            QiIcon.ArrowUp -> {
                line(12f, 19f, 12f, 5.5f); poly(6f, 11.5f, 12f, 5.5f, 18f, 11.5f)
            }
            QiIcon.Play -> {
                val path = Path().apply {
                    moveTo(8.5f * u, 5.5f * u); lineTo(18.5f * u, 12f * u)
                    lineTo(8.5f * u, 18.5f * u); close()
                }
                drawPath(path, c)
            }
            QiIcon.Pause -> {
                drawLine(c, p(9f, 6f), p(9f, 18f), w * 1.6f, StrokeCap.Round)
                drawLine(c, p(15f, 6f), p(15f, 18f), w * 1.6f, StrokeCap.Round)
            }
            QiIcon.Stop -> round(7.5f, 7.5f, 9f, 9f, 2f, filled = true)
            QiIcon.Pencil -> {
                poly(4.5f, 19.5f, 4.5f, 15.5f, 15.5f, 4.5f, 19.5f, 8.5f, 8.5f, 19.5f)
                line(13.5f, 6.5f, 17.5f, 10.5f)
            }
            QiIcon.Search -> {
                ring(11f, 11f, 6f); line(15.4f, 15.4f, 20f, 20f)
            }
            QiIcon.Browser -> {
                round(3.5f, 4.5f, 17f, 15f, 3f); line(3.5f, 9f, 20.5f, 9f)
                drawCircle(c, radius = 1.1f * u, center = p(6.6f, 6.8f))
                drawCircle(c, radius = 1.1f * u, center = p(9.6f, 6.8f))
            }
            QiIcon.Terminal -> {
                round(3.5f, 4.5f, 17f, 15f, 3f)
                poly(7.5f, 10f, 10.5f, 12.5f, 7.5f, 15f); line(12.5f, 15f, 16.5f, 15f)
            }
            QiIcon.List -> {
                listOf(7f, 12f, 17f).forEach { y ->
                    drawCircle(c, radius = 1.2f * u, center = p(5f, y))
                    line(9.5f, y, 19f, y)
                }
            }
            QiIcon.Trash -> {
                line(4.5f, 7f, 19.5f, 7f)
                poly(9f, 7f, 9f, 4.5f, 15f, 4.5f, 15f, 7f)
                poly(6.5f, 7f, 7.8f, 20f, 16.2f, 20f, 17.5f, 7f)
                line(10.2f, 10.5f, 10.6f, 16.5f); line(13.8f, 10.5f, 13.4f, 16.5f)
            }
            QiIcon.Speaker -> {
                poly(3.5f, 9.5f, 7.5f, 9.5f, 12.5f, 5f, 12.5f, 19f, 7.5f, 14.5f, 3.5f, 14.5f)
                arc(12.5f, 12f, 5.5f, -50f, 100f)
            }
            QiIcon.Bell -> {
                poly(6f, 17f, 6f, 10.5f, 12f, 4.5f, 18f, 10.5f, 18f, 17f)
                line(4.5f, 17f, 19.5f, 17f); line(10f, 20f, 14f, 20f)
            }
            QiIcon.Battery -> {
                round(3f, 8f, 15f, 8f, 2.5f)
                poly(18f, 10.5f, 20.5f, 10.5f, 20.5f, 13.5f, 18f, 13.5f)
                drawLine(c, p(5.5f, 10.5f), p(11f, 10.5f), w * 1.6f, StrokeCap.Round)
            }
            QiIcon.Bolt -> poly(13.5f, 3f, 7f, 13.5f, 12f, 13.5f, 10.5f, 21f, 17f, 10.5f, 12f, 10.5f, 13.5f, 3f)
            QiIcon.Gear -> {
                ring(12f, 12f, 3.4f)
                ring(12f, 12f, 8f)
                listOf(0f, 45f, 90f, 135f, 180f, 225f, 270f, 315f).forEach { deg ->
                    val r = Math.toRadians(deg.toDouble())
                    line(
                        (12 + 6.4 * cos(r)).toFloat(), (12 + 6.4 * sin(r)).toFloat(),
                        (12 + 9.6 * cos(r)).toFloat(), (12 + 9.6 * sin(r)).toFloat(),
                    )
                }
            }
            QiIcon.Clock -> {
                ring(12f, 12f, 8f); line(12f, 7f, 12f, 12.3f); line(12f, 12.3f, 15.8f, 14.2f)
            }
            QiIcon.Sparkle -> {
                poly(12f, 3.5f, 13.9f, 10.1f, 20.5f, 12f, 13.9f, 13.9f, 12f, 20.5f, 10.1f, 13.9f, 3.5f, 12f, 10.1f, 10.1f)
            }
            QiIcon.Robot -> {
                round(4f, 7.5f, 16f, 12f, 4f)
                drawCircle(c, radius = 1.4f * u, center = p(9f, 13f))
                drawCircle(c, radius = 1.4f * u, center = p(15f, 13f))
                line(12f, 7.5f, 12f, 4f); drawCircle(c, radius = 1.1f * u, center = p(12f, 3.2f))
            }
            QiIcon.Mask -> {
                round(3f, 6f, 18f, 12f, 6f)
                drawCircle(c, radius = 1.5f * u, center = p(8.5f, 12f))
                drawCircle(c, radius = 1.5f * u, center = p(15.5f, 12f))
            }
            QiIcon.Cloud -> {
                arc(9f, 11f, 4.2f, 160f, 220f)
                arc(15.5f, 11.5f, 3.6f, 250f, 200f)
                line(8.5f, 15f, 16f, 15f)
            }
            QiIcon.Grid -> {
                round(3.5f, 3.5f, 7.5f, 7.5f, 2f); round(13f, 3.5f, 7.5f, 7.5f, 2f)
                round(3.5f, 13f, 7.5f, 7.5f, 2f); round(13f, 13f, 7.5f, 7.5f, 2f)
            }
            QiIcon.Folder -> {
                poly(3.5f, 18.5f, 3.5f, 5.5f, 9.5f, 5.5f, 11.5f, 8f, 20.5f, 8f, 20.5f, 18.5f, 3.5f, 18.5f)
            }
            QiIcon.Document -> {
                poly(5.5f, 3.5f, 14f, 3.5f, 18.5f, 8f, 18.5f, 20.5f, 5.5f, 20.5f, 5.5f, 3.5f)
                poly(14f, 3.5f, 14f, 8f, 18.5f, 8f)
            }
            QiIcon.Upload -> {
                line(12f, 16f, 12f, 5f); poly(7f, 10f, 12f, 5f, 17f, 10f)
                poly(4.5f, 15.5f, 4.5f, 20f, 19.5f, 20f, 19.5f, 15.5f)
            }
            QiIcon.Keyboard -> {
                round(2.5f, 6.5f, 19f, 11f, 2.5f); line(6.5f, 14.5f, 17.5f, 14.5f)
                drawCircle(c, radius = 1f * u, center = p(7f, 10f))
                drawCircle(c, radius = 1f * u, center = p(12f, 10f))
                drawCircle(c, radius = 1f * u, center = p(17f, 10f))
            }
            QiIcon.Music -> {
                drawCircle(c, radius = 2.2f * u, center = p(7.5f, 17f))
                drawCircle(c, radius = 2.2f * u, center = p(16.5f, 15f))
                line(9.7f, 17f, 9.7f, 6.5f); line(18.7f, 15f, 18.7f, 4.5f)
                line(9.7f, 6.5f, 18.7f, 4.5f)
            }
            QiIcon.Refresh -> {
                arc(12f, 12f, 7.5f, 40f, 290f)
                poly(16f, 3.5f, 17.5f, 8f, 13f, 8.5f)
            }
            QiIcon.Flag -> {
                line(6f, 20.5f, 6f, 3.5f)
                poly(6f, 4.5f, 18.5f, 7.5f, 6f, 12.5f)
            }
            QiIcon.Copy -> {
                round(8.5f, 8.5f, 11.5f, 11.5f, 3f)
                poly(15.5f, 4.5f, 4.5f, 4.5f, 4.5f, 15.5f)
            }
            QiIcon.Share -> {
                drawCircle(c, radius = 2.2f * u, center = p(18f, 5.5f))
                drawCircle(c, radius = 2.2f * u, center = p(6f, 12f))
                drawCircle(c, radius = 2.2f * u, center = p(18f, 18.5f))
                line(8f, 10.9f, 16f, 6.6f); line(8f, 13.1f, 16f, 17.4f)
            }
            QiIcon.More -> {
                listOf(6f, 12f, 18f).forEach { x ->
                    drawCircle(c, radius = 1.5f * u, center = p(x, 12f))
                }
            }
            QiIcon.MoreVertical -> {
                listOf(6f, 12f, 18f).forEach { y ->
                    drawCircle(c, radius = 1.5f * u, center = p(12f, y))
                }
            }
            QiIcon.Target -> {
                ring(12f, 12f, 8f); ring(12f, 12f, 4f); ring(12f, 12f, 1.2f, filled = true)
            }
            QiIcon.Shield -> {
                poly(12f, 3.5f, 19.5f, 6.5f, 19.5f, 12f, 12f, 20.5f, 4.5f, 12f, 4.5f, 6.5f, 12f, 3.5f)
                poly(9f, 12f, 11.3f, 14.3f, 15.3f, 10f)
            }
            QiIcon.Mic -> {
                round(9f, 3f, 6f, 11f, 3f); arc(12f, 10.5f, 6.5f, 0f, 180f)
                line(12f, 17f, 12f, 20.5f); line(9f, 20.5f, 15f, 20.5f)
            }
            QiIcon.Image -> {
                round(3f, 4.5f, 18f, 15f, 3f)
                drawCircle(c, radius = 1.6f * u, center = p(8.5f, 9.5f))
                poly(4f, 17f, 9.5f, 12f, 14f, 16f, 17f, 13.5f, 20.5f, 17f)
            }
            QiIcon.Camera -> {
                poly(3f, 8.5f, 8f, 8.5f, 9.5f, 5.5f, 14.5f, 5.5f, 16f, 8.5f, 21f, 8.5f, 21f, 19.5f, 3f, 19.5f, 3f, 8.5f)
                ring(12f, 14f, 3.6f)
            }
            QiIcon.Circle -> ring(12f, 12f, 8f)
            QiIcon.Eye -> {
                val eye = Path().apply {
                    moveTo(2.5f * u, 12f * u)
                    cubicTo(5.1f * u, 7.8f * u, 8.2f * u, 5.7f * u, 12f * u, 5.7f * u)
                    cubicTo(15.8f * u, 5.7f * u, 18.9f * u, 7.8f * u, 21.5f * u, 12f * u)
                    cubicTo(18.9f * u, 16.2f * u, 15.8f * u, 18.3f * u, 12f * u, 18.3f * u)
                    cubicTo(8.2f * u, 18.3f * u, 5.1f * u, 16.2f * u, 2.5f * u, 12f * u)
                }
                drawPath(eye, c, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
                ring(12f, 12f, 3.1f)
            }
            QiIcon.Info -> {
                ring(12f, 12f, 8.5f)
                line(12f, 11f, 12f, 16.5f)
                ring(12f, 8f, 1.1f, filled = true)
            }
            QiIcon.CircleHalf -> {
                ring(12f, 12f, 8f)
                drawArc(
                    color = c, startAngle = 90f, sweepAngle = 180f, useCenter = true,
                    topLeft = p(4f, 4f), size = Size(16 * u, 16 * u),
                )
            }
            QiIcon.Layers -> {
                poly(12f, 3.5f, 20f, 8f, 12f, 12.5f, 4f, 8f, 12f, 3.5f)
                poly(4f, 12.5f, 12f, 17f, 20f, 12.5f)
                poly(4f, 16.5f, 12f, 21f, 20f, 16.5f)
            }
            QiIcon.Heart -> {
                val path = Path().apply {
                    moveTo(12f * u, 20f * u)
                    cubicTo(4f * u, 14.5f * u, 2.5f * u, 10f * u, 5f * u, 7f * u)
                    cubicTo(7.5f * u, 4f * u, 11f * u, 5.5f * u, 12f * u, 8f * u)
                    cubicTo(13f * u, 5.5f * u, 16.5f * u, 4f * u, 19f * u, 7f * u)
                    cubicTo(21.5f * u, 10f * u, 20f * u, 14.5f * u, 12f * u, 20f * u)
                    close()
                }
                drawPath(path, c, style = Stroke(w, join = StrokeJoin.Round))
            }
            QiIcon.Chart -> {
                line(4f, 20f, 20f, 20f)
                drawLine(c, p(7f, 20f), p(7f, 12f), w * 1.6f, StrokeCap.Round)
                drawLine(c, p(12f, 20f), p(12f, 6f), w * 1.6f, StrokeCap.Round)
                drawLine(c, p(17f, 20f), p(17f, 10f), w * 1.6f, StrokeCap.Round)
            }
            QiIcon.Chat -> {
                poly(4f, 18.5f, 4f, 6.5f, 20f, 6.5f, 20f, 16f, 9f, 16f, 4f, 18.5f)
                drawCircle(c, radius = 1.1f * u, center = p(8.5f, 11.5f))
                drawCircle(c, radius = 1.1f * u, center = p(12f, 11.5f))
                drawCircle(c, radius = 1.1f * u, center = p(15.5f, 11.5f))
            }
            // 引用回复：左向箭头 + 弯回来的尾巴
            QiIcon.Reply -> {
                poly(9f, 4.5f, 4.5f, 9.5f, 9f, 14.5f)
                line(5f, 9.5f, 13.5f, 9.5f)
                arc(13.5f, 14f, 4.5f, -90f, 180f)
            }
            QiIcon.Palette -> {
                ring(12f, 12f, 8f)
                drawCircle(c, radius = 1.4f * u, center = p(9f, 9f))
                drawCircle(c, radius = 1.4f * u, center = p(15f, 9f))
                drawCircle(c, radius = 1.4f * u, center = p(9.5f, 15f))
            }
            // 分支：主干从顶部分出一条弧线岔到右侧
            QiIcon.Branch -> {
                line(12f, 4f, 12f, 13f)
                line(7f, 20f, 7f, 16f)
                line(17f, 20f, 17f, 16f)
                drawArc(
                    color = c,
                    startAngle = 180f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = p(7f, 10f),
                    size = Size(10f * u, 6f * u),
                    style = Stroke(w, cap = StrokeCap.Round),
                )
                ring(12f, 3.5f, 1.5f)
                ring(7f, 20.5f, 1.5f)
                ring(17f, 20.5f, 1.5f)
            }
        }
    }
}
