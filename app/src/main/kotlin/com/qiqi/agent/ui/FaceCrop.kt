package com.qiqi.agent.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 形象图在小尺寸头像里的显示处理。
 *
 * 画出来的图多半带一圈空白（角色只占中间 60%），直接缩到 48dp 圆圈里
 * 人就看不清了。这里把四周的空白和透明边裁掉，只留角色本身，
 * 再按需要做一次缩放——小头像里的角色就能撑满圆圈。
 */
internal object FaceCrop {

    private data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width: Int get() = right - left
        val height: Int get() = bottom - top
    }

    /**
     * 只裁真正透明的边。
     *
     * 不按「和背景色差多少」判断前景：浅色衣服、白纸底的角色会被误判成背景，
     * 裁出来的框正好切在人物身上（只剩半边脸）。只有四角全透明时才裁。
     */
    private fun bounds(bitmap: Bitmap): Box? {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 4 || h < 4) return null
        val corners = listOf(
            bitmap.getPixel(0, 0), bitmap.getPixel(w - 1, 0),
            bitmap.getPixel(0, h - 1), bitmap.getPixel(w - 1, h - 1),
        )
        if (!corners.all { (it ushr 24) < 40 }) return null

        var left = w
        var top = h
        var right = -1
        var bottom = -1
        val step = (minOf(w, h) / 96).coerceAtLeast(1)
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                if ((bitmap.getPixel(x, y) ushr 24) >= 40) {
                    if (x < left) left = x
                    if (x > right) right = x
                    if (y < top) top = y
                    if (y > bottom) bottom = y
                }
                x += step
            }
            y += step
        }
        if (right < 0) return null
        right = (right + 1).coerceAtMost(w)
        bottom = (bottom + 1).coerceAtMost(h)
        if (right - left < 8 || bottom - top < 8) return null
        return Box(left, top, right, bottom)
    }

    /**
     * 裁掉四周空白，返回只含角色的方图；识别不出前景时原样返回。
     *
     * 裁出来的框往往不是正方形（竖图角色又高又窄），必须居中并铺满整个方图，
     * 否则方图一侧会留下透明条，圆形头像一裁就只剩半边人。
     */
    fun trim(bitmap: Bitmap): Bitmap {
        val box = bounds(bitmap) ?: return bitmap
        val w = box.width
        val h = box.height
        val side = maxOf(w, h)
        val square = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(square)
        val src = android.graphics.Rect(box.left, box.top, box.right, box.bottom)
        val left = (side - w) / 2
        val top = (side - h) / 2
        val dst = android.graphics.Rect(left, top, left + w, top + h)
        canvas.drawBitmap(bitmap, src, dst, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        return square
    }

    /** 按最长边缩放，避免大图进内存。 */
    fun scaled(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val edge = maxOf(bitmap.width, bitmap.height)
        if (edge <= maxEdge) return bitmap
        val s = maxEdge.toFloat() / edge
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * s).toInt().coerceAtLeast(1),
            (bitmap.height * s).toInt().coerceAtLeast(1),
            true,
        )
    }
}

/** 把磁盘上的一张形象图读成「裁过空白」的位图。 */
internal fun loadTrimmedFace(path: String): ImageBitmap? =
    runCatching {
        val raw = android.graphics.BitmapFactory.decodeFile(path) ?: return null
        FaceCrop.trim(raw).asImageBitmap()
    }.getOrNull()

private data class AvatarBitmapKey(val path: String, val stamp: Long, val pixels: Int, val trim: Boolean)

private val avatarBitmaps by lazy {
    object : LruCache<AvatarBitmapKey, ImageBitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: AvatarBitmapKey, value: ImageBitmap): Int = value.width * value.height * 4
    }
}

@Composable
internal fun rememberAvatarBitmap(path: String?, size: Dp): ImageBitmap? {
    if (path == null) return null
    val pixels = with(LocalDensity.current) { size.roundToPx() }.coerceAtLeast(1)
    val stamp = File(path).lastModified()
    return key(path, stamp, pixels) {
        produceState<ImageBitmap?>(null) {
            value = withContext(Dispatchers.IO) { loadAvatarBitmap(path, pixels, stamp = stamp) }
        }.value
    }
}

internal fun loadAvatarBitmap(
    path: String,
    pixels: Int,
    trim: Boolean = false,
    stamp: Long = File(path).lastModified(),
): ImageBitmap? {
    if (stamp == 0L && !File(path).isFile) return null
    val key = AvatarBitmapKey(path, stamp, pixels, trim)
    avatarBitmaps[key]?.let { return it }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val edge = maxOf(minOf(bounds.outWidth, bounds.outHeight), maxOf(bounds.outWidth, bounds.outHeight) / 4)
    var sample = 1
    while (edge / sample / 2 >= pixels) sample *= 2
    val raw = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    val bitmap = if (trim) FaceCrop.trim(raw) else raw
    return bitmap.asImageBitmap().also { avatarBitmaps.put(key, it) }
}
