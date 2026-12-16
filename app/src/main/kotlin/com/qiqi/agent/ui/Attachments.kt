package com.qiqi.agent.ui

import android.content.Context
import android.content.Intent
import java.io.File
import java.util.Locale

/** 回复里指向本地文件的一个附件。 */
data class ChatAttachment(
    val name: String,
    val path: String,
) {
    val file: File get() = File(path)

    /** 按真实文件名的扩展名判断：Markdown 里的标签常常没有扩展名。 */
    val extension: String
        get() = path.substringAfterLast('.', "").lowercase(Locale.US)

    val isImage: Boolean
        get() = IMAGE_EXT.contains(extension)

    val sizeLabel: String
        get() {
            val bytes = file.length()
            return when {
                bytes >= 1 shl 20 -> String.format(Locale.US, "%.1f MB", bytes / 1048576f)
                bytes >= 1 shl 10 -> "${bytes / 1024} KB"
                bytes > 0 -> "$bytes B"
                else -> ""
            }
        }

    private companion object {
        val IMAGE_EXT = listOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
    }
}

/**
 * 从回复里找出 `minis://attachments/xxx` 这类附件引用。
 *
 * 模型把文件交给用户的办法是贴一条链接，原来这条链接只会原样显示成一行字，
 * 用户点不动也看不到图。这里把链接挑出来，聊天页再渲染成图片或文件卡片。
 *
 * 路径解析交给调用方（需要 Context），所以扫描本身仍是纯函数，便于单测。
 */
object AttachmentDetector {

    private const val PREFIX = "minis://attachments/"

    /** Markdown 图片/链接语法：`![label](url)` 或 `[label](url)`。 */
    private val MD_LINK = Regex("""!?\[([^\]]*)]\(([^)\s]+)\)""")

    /** 行内代码包起来的链接。 */
    private val CODE = Regex("""`(minis://attachments/[^`\s]+)`""")

    /** 裸链接。 */
    private val BARE = Regex("""(minis://attachments/[^\s)\]}]+)""")

    data class Scan(val text: String, val items: List<ChatAttachment>)

    fun scan(raw: String, resolve: (String) -> String?): Scan {
        if (raw.isBlank()) return Scan(raw, emptyList())

        val found = LinkedHashMap<String, ChatAttachment>()
        var text = raw

        fun add(label: String, target: String, markup: String) {
            val path = resolve(target) ?: return
            val name = label.ifBlank { target.substringAfterLast('/') }
            found.putIfAbsent(path, ChatAttachment(name = name, path = path))
            text = text.replace(markup, "")
        }

        MD_LINK.findAll(raw).forEach { match ->
            val target = match.groupValues[2]
            if (target.startsWith(PREFIX)) add(match.groupValues[1], target, match.value)
        }

        CODE.findAll(raw).forEach { match ->
            add("", match.groupValues[1], match.value)
        }

        BARE.findAll(raw).forEach { match ->
            add("", match.groupValues[1], match.value)
        }

        return Scan(text.trim(), found.values.toList())
    }

    /**
     * 把 `minis://attachments/x` 落到真实文件。
     *
     * 查找顺序和播放器一致：附件目录、工作区的 attachments、工作区根目录，
     * 因为模型有时直接写 `attachments/a.pdf`，有时写成工作区里的相对路径。
     */
    fun resolve(context: Context, source: String): String? {
        val cleaned = source.trim()
        if (cleaned.startsWith("/")) {
            val direct = File(cleaned)
            if (direct.isFile) return direct.absolutePath
        }

        val relative = cleaned
            .removePrefix("minis://")
            .removePrefix("attachments/")
            .trimStart('/')

        val filesDir = context.applicationContext.filesDir
        val candidates = listOf(
            File(File(filesDir, "attachments"), relative),
            File(File(File(filesDir, "workspace"), "attachments"), relative),
            File(File(filesDir, "workspace"), relative),
            File(File(filesDir, "voice"), relative),
        )
        return candidates.firstOrNull { it.isFile }?.absolutePath
    }
}

/** 用系统应用打开附件。找不到能打开的应用时什么都不做，不弹崩溃。 */
internal fun openAttachment(context: Context, file: File) {
    val uri = runCatching {
        androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
    }.getOrNull() ?: return

    val mime = context.contentResolver.getType(uri)
        ?: runCatching { java.net.URLConnection.guessContentTypeFromName(file.name) }.getOrNull()
        ?: "*/*"

    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mime)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

/** 文件卡片左侧那枚小标签，例如 PDF、TXT。传文件路径。 */
internal fun extensionLabel(path: String): String {
    val ext = path.substringAfterLast('.', "").uppercase(Locale.US)
    return if (ext.isEmpty() || ext.length > 4) "FILE" else ext
}
