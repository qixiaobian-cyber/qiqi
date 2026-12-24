package com.qiqi.agent.data

import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile

/** 只读浏览 ZIP：列出条目，按单个条目安全解出预览文件。 */
object ZipPreview {

    const val MAX_ENTRIES = 2000
    const val MAX_ENTRY_BYTES = 16L * 1024 * 1024

    data class Entry(
        val name: String,
        val size: Long,
    )

    /** 拒绝绝对路径、空字节和任何 `..` 段；返回用 `/` 分隔的安全相对路径。 */
    fun safeEntryName(raw: String): String? {
        val normalized = raw.replace('\\', '/')
        if (normalized.startsWith("/") || normalized.contains('\u0000')) return null
        val parts = normalized.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty() || parts.any { it == ".." }) return null
        return parts.joinToString("/")
    }

    fun list(file: File): Result<List<Entry>> = runCatching {
        ZipFile(file).use { zip ->
            val entries = mutableListOf<Entry>()
            val iterator = zip.entries()
            while (iterator.hasMoreElements() && entries.size < MAX_ENTRIES) {
                val entry = iterator.nextElement()
                if (entry.isDirectory) continue
                val safe = safeEntryName(entry.name) ?: continue
                entries += Entry(name = entry.name, size = entry.size.coerceAtLeast(0))
            }
            entries
        }
    }

    /**
     * 把 [entryName] 解到 [outDir] 内，最多写入 [MAX_ENTRY_BYTES]。
     * 不依赖条目头声明的原始大小，边读边计数，压缩炸弹也会在超限时中止。
     */
    fun extractPreview(zipFile: File, entryName: String, outDir: File): Result<File> = runCatching {
        ZipFile(zipFile).use { zip ->
            val entry = zip.getEntry(entryName) ?: error("压缩包里没有这个文件")
            if (entry.isDirectory) error("这是目录，不能预览")
            val safe = safeEntryName(entry.name) ?: error("压缩包条目路径不安全")
            val root = outDir.canonicalFile
            val target = File(root, safe).canonicalFile
            if (!target.path.startsWith(root.path + File.separator)) {
                error("压缩包条目路径越界")
            }
            target.parentFile?.mkdirs()
            target.delete()
            try {
                zip.getInputStream(entry).use { input ->
                    FileOutputStream(target).use { output ->
                        val buffer = ByteArray(8192)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_ENTRY_BYTES) {
                                error("单个文件超过 ${MAX_ENTRY_BYTES / 1024 / 1024}MB，暂不内置预览")
                            }
                            output.write(buffer, 0, read)
                        }
                    }
                }
            } catch (error: Throwable) {
                target.delete()
                throw error
            }
            target
        }
    }
}
