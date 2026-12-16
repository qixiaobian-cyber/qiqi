package com.qiqi.agent.device

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.util.Base64
import java.io.ByteArrayOutputStream

/**
 * 在截图上给每个可交互元素画编号，生成 Set-of-Mark 图。
 *
 * 标注风格刻意做重：半透明色块 + 描边 + 实心编号圆点。模型看的是缩略图，
 * 太细的线条在缩放后会消失，导致它答不上编号。
 */
object SomRenderer {

    /** 送模型的图片最大边长。太大浪费 token，太小字看不清。 */
    private const val MAX_EDGE = 1080

    fun render(
        screenshot: Bitmap,
        marks: List<Mark>,
        quality: Int = 80,
    ): String {
        val scaled = scaleToLimit(screenshot)
        val mutable = scaled.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(mutable)

        val scaleX = mutable.width.toFloat() / screenshot.width
        val scaleY = mutable.height.toFloat() / screenshot.height

        val fillPaint = Paint().apply {
            color = Color.argb(48, 30, 110, 230)
            style = Paint.Style.FILL
        }
        val strokePaint = Paint().apply {
            color = Color.argb(180, 30, 110, 230)
            style = Paint.Style.STROKE
            strokeWidth = 2f
            isAntiAlias = true
        }
        val badgePaint = Paint().apply {
            color = Color.rgb(30, 110, 230)
            style = Paint.Style.FILL
            isAntiAlias = true
        }
        val textPaint = Paint().apply {
            color = Color.WHITE
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
        }

        val badgeRadius = 16f
        val rect = RectF()
        val badgeRect = RectF()

        marks.forEach { mark ->
            val node = mark.node
            rect.set(
                node.left * scaleX,
                node.top * scaleY,
                node.right * scaleX,
                node.bottom * scaleY,
            )
            canvas.drawRect(rect, fillPaint)
            canvas.drawRect(rect, strokePaint)

            // 编号圆点放在元素左上角外侧，避免盖住元素本身的文字
            val cx = (rect.left + badgeRadius).coerceAtMost(mutable.width - badgeRadius)
            val cy = (rect.top - badgeRadius).coerceAtLeast(badgeRadius)
            canvas.drawCircle(cx, cy, badgeRadius, badgePaint)
            badgeRect.set(cx - badgeRadius, cy - badgeRadius, cx + badgeRadius, cy + badgeRadius)
            val textY = cy - (textPaint.descent() + textPaint.ascent()) / 2
            canvas.drawText(mark.index.toString(), cx, textY, textPaint)
        }

        val bytes = ByteArrayOutputStream()
        mutable.compress(Bitmap.CompressFormat.JPEG, quality, bytes)
        if (scaled !== screenshot) scaled.recycle()
        mutable.recycle()
        return "data:image/jpeg;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
    }

    private fun scaleToLimit(bitmap: Bitmap): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= MAX_EDGE) return bitmap
        val ratio = MAX_EDGE.toFloat() / longest
        val w = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val h = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }

    /** 按编号在图上点一个高亮，用于让用户看到「模型刚点了哪里」。 */
    fun highlightTap(source: Bitmap, x: Int, y: Int, radius: Int = 48): Bitmap {
        val mutable = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(mutable)
        val paint = Paint().apply {
            color = Color.argb(150, 230, 60, 60)
            style = Paint.Style.STROKE
            strokeWidth = 6f
            isAntiAlias = true
        }
        canvas.drawCircle(x.toFloat(), y.toFloat(), radius.toFloat(), paint)
        return mutable
    }
}
