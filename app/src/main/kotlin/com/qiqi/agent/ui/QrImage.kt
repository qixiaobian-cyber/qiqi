package com.qiqi.agent.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

/**
 * 把扫码内容渲染成二维码位图。
 *
 * 微信下发的是可扫描的字符串（通常是一个 weixin.qq.com 链接），不是图片，
 * 所以要在本地编码；内容为空或编码失败返回 null，页面自己显示占位。
 */
fun qrBitmap(content: String, sizePx: Int = 720): ImageBitmap? {
    if (content.isBlank()) return null
    val matrix = runCatching {
        @Suppress("UNCHECKED_CAST")
        val hints = mapOf<EncodeHintType, Any>(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    }.getOrNull() ?: return null

    val width = matrix.width
    val height = matrix.height
    val pixels = IntArray(width * height)
    for (y in 0 until height) {
        for (x in 0 until width) {
            pixels[y * width + x] = if (matrix.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
    }
    return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        .apply { setPixels(pixels, 0, width, 0, 0, width, height) }
        .asImageBitmap()
}
