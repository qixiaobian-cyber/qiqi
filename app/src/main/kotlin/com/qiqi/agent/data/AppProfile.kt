package com.qiqi.agent.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 应用自身的身份：设置页顶部那张卡片。
 *
 * 名字、头像和签名都由用户自己填，与 Bot 无关——Bot 是可选人格，
 * 这里是「这个 App 叫什么、长什么样」。
 */
@Serializable
data class AppProfile(
    val name: String = DEFAULT_NAME,
    /** 自选头像图片的绝对路径；为空时用名字首字兜底。 */
    val avatarImage: String? = null,
    /** 一句话签名，显示在名字下面。 */
    val signature: String = "",
) {
    val displayName: String get() = name.ifBlank { DEFAULT_NAME }

    /** 没设签名时的占位，提示这里可以点。 */
    val displaySignature: String get() = signature.ifBlank { "点这里写一句签名" }

    companion object {
        const val DEFAULT_NAME = "七七"
    }
}

class AppProfileStore(private val file: File) {

    constructor(context: Context) : this(File(context.filesDir, "profile.json"))

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(): AppProfile {
        if (!file.exists()) return AppProfile()
        return runCatching {
            json.decodeFromString(AppProfile.serializer(), file.readText())
        }.getOrElse { AppProfile() }
    }

    fun save(profile: AppProfile) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(AppProfile.serializer(), profile))
        }
    }
}

/** 应用头像图：与 Bot 头像分开存，删掉某个 Bot 不会连累它。 */
object ProfileAvatars {

    fun dir(context: Context): File = File(context.filesDir, "profile").apply { mkdirs() }

    fun file(context: Context): File = File(dir(context), "avatar.jpg")

    /** 缩到 [BotAvatars.MAX_EDGE] 以内再存 JPEG；读不出来时返回 null。 */
    fun save(context: Context, uri: android.net.Uri): String? = runCatching {
        val resolver = context.contentResolver
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // 只读尺寸时 decodeStream 本来就返回 null，不能拿返回值判成败
        resolver.openInputStream(uri)?.use { stream ->
            android.graphics.BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

        val options = android.graphics.BitmapFactory.Options().apply {
            inSampleSize = BotAvatars.sampleSize(
                bounds.outWidth,
                bounds.outHeight,
                BotAvatars.MAX_EDGE,
            )
        }
        val bitmap = resolver.openInputStream(uri)?.use { stream ->
            android.graphics.BitmapFactory.decodeStream(stream, null, options)
        } ?: return@runCatching null

        val target = file(context)
        target.outputStream().use { out ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out)
        }
        bitmap.recycle()
        target.absolutePath
    }.getOrNull()

    fun delete(context: Context) {
        file(context).delete()
    }
}
