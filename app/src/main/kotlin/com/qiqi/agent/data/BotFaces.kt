package com.qiqi.agent.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.io.FileOutputStream

/**
 * Bot 形象的落盘。
 *
 * 一个 Bot 一个 `bots/<id>/face/` 目录：五种状态各一张 PNG（最长边 512，
 * 够 96dp 的头像清晰，也不占地方），有视频时同名放一份 mp4。
 * 没画过形象时整个目录不存在，界面自动退回 emoji。
 */
object BotFaces {

    const val MAX_CLIP_SECONDS = 15
    const val MAX_CLIP_BYTES = 30L * 1024 * 1024
    private const val H264 = "video/avc"

    enum class ClipError { FORMAT, TOO_LONG, TOO_LARGE }

    data class ClipStage(
        val file: File,
        val poster: Bitmap?,
        val durationMs: Long,
        val bytes: Long,
        val mood: BotMood?,
    )

    sealed interface ClipResult {
        data class Ready(val stage: ClipStage) : ClipResult
        data class Rejected(val reason: ClipError) : ClipResult
    }

    /** 1024px 源图可供候选图全屏放大查看，并保持形象页大图清晰。 */
    const val STORED_PX = 1024

    private fun faceDir(context: Context, botId: String): File =
        File(BotFiles.dir(context, botId), "face").apply { mkdirs() }

    /** 从 SAF URI 读取、验证并复制到私有临时文件，等待用户预览确认。 */
    fun stageClip(context: Context, botId: String, mood: BotMood?, uri: Uri): ClipResult {
        val resolver = context.contentResolver
        val mime = runCatching { resolver.getType(uri) }.getOrNull()?.lowercase()
        if (mime != null && mime !in setOf("video/mp4", "video/quicktime")) {
            return ClipResult.Rejected(ClipError.FORMAT)
        }
        val knownSize = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else null
            }
        }.getOrNull()
        if (knownSize != null && knownSize > MAX_CLIP_BYTES) {
            return ClipResult.Rejected(ClipError.TOO_LARGE)
        }

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?: return ClipResult.Rejected(ClipError.FORMAT)
            val extractor = MediaExtractor()
            val codec = try {
                extractor.setDataSource(context, uri, null)
                (0 until extractor.trackCount).firstNotNullOfOrNull { index ->
                    extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)
                        ?.takeIf { it.startsWith("video/") }
                }
            } finally {
                extractor.release()
            }
            if (codec != H264) return ClipResult.Rejected(ClipError.FORMAT)
            if (duration >= (MAX_CLIP_SECONDS + 1) * 1000L) {
                return ClipResult.Rejected(ClipError.TOO_LONG)
            }

            val file = File(faceDir(context, botId), "clip.pending.mp4")
            file.delete()
            var copied = 0L
            val ok = resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(file).use { output ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        copied += count
                        if (copied > MAX_CLIP_BYTES) return@use false
                        output.write(buffer, 0, count)
                    }
                    true
                }
            } ?: false
            if (!ok) {
                file.delete()
                return ClipResult.Rejected(ClipError.TOO_LARGE)
            }
            val poster = runCatching {
                retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }.getOrNull()
            return ClipResult.Ready(ClipStage(file, poster, duration, copied, mood))
        } catch (_: Exception) {
            return ClipResult.Rejected(ClipError.FORMAT)
        } finally {
            retriever.release()
        }
    }

    /** 预览确认后替换共享视频或某个动作状态的视频。 */
    fun adoptClip(context: Context, botId: String, stage: ClipStage) {
        val target = stage.mood?.let { BotFiles.moodClip(context, botId, it) }
            ?: BotFiles.ownClip(context, botId)
        target.parentFile?.mkdirs()
        if (!stage.file.renameTo(target)) {
            target.delete()
            stage.file.copyTo(target, overwrite = true)
            stage.file.delete()
        }
        val poster = stage.mood?.let { BotFiles.moodPoster(context, botId, it) }
            ?: BotFiles.ownClipPoster(context, botId)
        if (stage.poster == null) poster.delete() else write(poster, stage.poster)
    }

    fun discardClip(stage: ClipStage) {
        stage.file.delete()
        stage.poster?.recycle()
    }

    fun clearClip(context: Context, botId: String, mood: BotMood? = null) {
        if (mood == null) {
            BotFiles.ownClip(context, botId).delete()
            BotFiles.ownClipPoster(context, botId).delete()
        } else {
            BotFiles.moodClip(context, botId, mood).delete()
            BotFiles.moodPoster(context, botId, mood).delete()
        }
    }

    fun saveMotionClip(context: Context, botId: String, mood: BotMood, bytes: ByteArray) {
        val target = BotFiles.moodClip(context, botId, mood)
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "${target.name}.tmp")
        temp.writeBytes(bytes)
        if (!temp.renameTo(target)) {
            target.delete()
            temp.renameTo(target)
        }
    }

    /** 四张候选图；没选之前它们只是临时文件。 */
    private fun candidatesDir(context: Context, botId: String): File =
        File(faceDir(context, botId), "candidates").apply { mkdirs() }

    fun candidateFile(context: Context, botId: String, index: Int): File =
        File(candidatesDir(context, botId), "$index.png")

    fun saveCandidate(context: Context, botId: String, index: Int, bitmap: Bitmap) {
        val target = candidateFile(context, botId, index)
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, target.name + ".tmp")
        FileOutputStream(temp).use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        }
        if (!temp.renameTo(target)) {
            target.delete()
            temp.renameTo(target)
        }
    }

    fun loadCandidate(context: Context, botId: String, index: Int): ImageBitmap? =
        decode(candidateFile(context, botId, index))?.asImageBitmap()

    /** 选定第 [index] 张：存成待命图，并清掉上一个形象的各状态。 */
    fun adoptCandidate(context: Context, botId: String, index: Int): Boolean {
        val picked = decode(candidateFile(context, botId, index)) ?: return false
        clear(context, botId)
        write(BotFiles.moodImage(context, botId, BotMood.IDLE), picked)
        return true
    }

    fun saveMood(context: Context, botId: String, mood: BotMood, bitmap: Bitmap) {
        write(BotFiles.moodImage(context, botId, mood), bitmap)
    }

    fun loadMood(context: Context, botId: String, mood: BotMood): Bitmap? =
        decode(BotFiles.moodImage(context, botId, mood))

    /** 选定那张的位图，画各状态时当参考图用。 */
    fun loadIdle(context: Context, botId: String): Bitmap? =
        decode(BotFiles.moodImage(context, botId, BotMood.IDLE))

    /** 换形象：清掉旧的状态图与视频，但保留候选图，省得再画一遍。 */
    fun clear(context: Context, botId: String) {
        BotMood.entries.forEach { mood ->
            BotFiles.moodImage(context, botId, mood).delete()
            BotFiles.moodClip(context, botId, mood).delete()
            BotFiles.moodPoster(context, botId, mood).delete()
        }
    }

    /** 回到 emoji：连候选图一起清掉。 */
    fun reset(context: Context, botId: String) {
        clear(context, botId)
        BotFiles.ownClip(context, botId).delete()
        BotFiles.ownClipPoster(context, botId).delete()
        File(faceDir(context, botId), "clip.pending.mp4").delete()
        candidatesDir(context, botId).deleteRecursively()
    }

    data class ExportResult(val pictures: Int, val videos: Int)

    suspend fun exportToGallery(context: Context, botId: String, displayName: String): ExportResult =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext ExportResult(0, 0)
            val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US)
                .format(java.util.Date())
            val prefix = displayName.replace(Regex("[^\\p{L}\\p{N}_-]"), "_").take(32).ifBlank { "bot" }
            val items = mutableListOf<Pair<File, Boolean>>()
            BotMood.entries.forEach { mood ->
                BotFiles.moodImage(context, botId, mood).takeIf { it.isFile && it.length() > 0 }
                    ?.let { items += it to false }
            }
            (0..3).forEach { index ->
                candidateFile(context, botId, index).takeIf { it.isFile && it.length() > 0 }
                    ?.let { items += it to false }
            }
            BotMood.entries.forEach { mood ->
                BotFiles.moodClip(context, botId, mood).takeIf { it.isFile && it.length() > 0 }
                    ?.let { items += it to true }
            }
            BotFiles.ownClip(context, botId).takeIf { it.isFile && it.length() > 0 }
                ?.let { items += it to true }
            var pictures = 0
            var videos = 0
            items.forEachIndexed { index, (source, video) ->
                val name = "$prefix-$stamp-${index + 1}.${if (video) "mp4" else "png"}"
                val collection = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                val folder = (if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/七七/形象"
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, if (video) "video/mp4" else "image/png")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(collection, values) ?: return@forEachIndexed
                try {
                    resolver.openOutputStream(uri)?.use { output -> source.inputStream().use { it.copyTo(output) } }
                        ?: throw IllegalStateException("无法写入相册")
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    if (video) videos++ else pictures++
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw e
                }
            }
            ExportResult(pictures, videos)
        }

    /** 四张候选图；没选之前它们只是临时文件。 */

    fun hasFace(context: Context, botId: String): Boolean =
        BotMood.entries.any { BotFiles.moodImage(context, botId, it).exists() }

    /** 最长边超过 [STORED_PX] 就先缩，再写盘。 */
    fun write(file: File, bitmap: Bitmap) {
        val maxEdge = maxOf(bitmap.width, bitmap.height)
        val scaled = if (maxEdge > STORED_PX) {
            val s = STORED_PX.toFloat() / maxEdge
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * s).toInt().coerceAtLeast(1),
                (bitmap.height * s).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            bitmap
        }
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        FileOutputStream(tmp).use { out ->
            scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
        if (scaled !== bitmap) scaled.recycle()
    }

    private fun decode(file: File): Bitmap? =
        runCatching { file.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) } }
            .getOrNull()
}
