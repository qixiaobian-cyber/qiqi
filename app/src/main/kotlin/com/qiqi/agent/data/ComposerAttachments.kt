package com.qiqi.agent.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/**
 * 待发送附件。文件已经复制进工作区的 attachments 目录：
 * 图片会再转成 data URL 当视觉输入，其他文件靠这个路径让模型自己 read_file。
 */
data class PendingAttachment(
    val id: String,
    val name: String,
    val path: String,
    val isImage: Boolean,
    val size: Long,
    /** 图片的 data URL；非图片或解码失败时为空。 */
    val dataUrl: String? = null,
) {
    val sizeLabel: String
        get() = when {
            size >= 1024 * 1024 -> String.format("%.1f MB", size / 1024f / 1024f)
            size >= 1024 -> "${size / 1024} KB"
            else -> "$size B"
        }

    /** 非图片附件在输入栏用扩展名当图标。 */
    val extensionLabel: String
        get() = name.substringAfterLast('.', "").uppercase().take(4).ifEmpty { "FILE" }
}

object ComposerAttachments {

    /** 多数模型的分辨率上限在 1568 附近，原图 base64 只会白烧 token。 */
    private const val MAX_EDGE = 1568
    private const val JPEG_QUALITY = 85

    private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")

    fun dir(context: Context): File =
        File(File(context.filesDir, "workspace"), "attachments").apply { mkdirs() }

    /** 从 SAF Uri 导入。文件名取自 ContentResolver，拿不到时退回 Uri 末段。 */
    fun import(context: Context, uri: Uri): PendingAttachment? = runCatching {
        val name = displayName(context, uri) ?: "附件"
        val target = uniqueFile(context, name)
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: return null
        build(target, name)
    }.getOrNull()

    /** 摄像头把照片写在缓存目录，这里搬进工作区并清掉临时文件。 */
    fun importFile(context: Context, source: File, name: String): PendingAttachment? = runCatching {
        val target = uniqueFile(context, name)
        source.copyTo(target, overwrite = true)
        build(target, name)
    }.getOrNull()

    fun build(file: File, name: String = file.name): PendingAttachment {
        val isImage = file.extension.lowercase() in IMAGE_EXT
        return PendingAttachment(
            id = UUID.randomUUID().toString(),
            name = name,
            path = file.absolutePath,
            isImage = isImage,
            size = file.length(),
            dataUrl = if (isImage) imageDataUrl(file) else null,
        )
    }

    private fun imageDataUrl(file: File): String? {
        val bytes = shrink(file) ?: return null
        return "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun shrink(file: File): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        // 解不出尺寸（例如 heic 在当前解码器上不支持）就原样发，别把图片丢掉
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return runCatching { file.readBytes() }.getOrNull()
        }
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        val options = BitmapFactory.Options().apply { inSampleSize = if (longest > MAX_EDGE * 2) 2 else 1 }
        val bitmap = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null
        val scaled = if (maxOf(bitmap.width, bitmap.height) > MAX_EDGE) {
            val ratio = MAX_EDGE.toFloat() / maxOf(bitmap.width, bitmap.height)
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(1),
                (bitmap.height * ratio).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            bitmap
        }
        return ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            out.toByteArray()
        }
    }

    /** 同名文件不覆盖：加序号，避免后传的顶掉先传的。 */
    private fun uniqueFile(context: Context, name: String): File {
        val safe = name.replace(Regex("[/\\\\]"), "_").ifBlank { "附件" }
        var file = File(dir(context), safe)
        var index = 1
        while (file.exists()) {
            file = File(dir(context), "${index}_$safe")
            index++
        }
        return file
    }

    private fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
}
