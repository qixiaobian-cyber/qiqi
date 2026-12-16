package com.qiqi.agent.data

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 把工作区相关目录打成一个 zip。
 *
 * 只收文本与技能目录：沙箱 rootfs 动辄上百兆，塞进去会让导出变成几分钟的事，
 * 而它随时可以重新下载。
 */
object WorkspaceExport {

    /** 一个导出来源：目录按子树展开，文件直接写入。 */
    data class Source(val entry: String, val file: File)

    /**
     * 写入 zip，返回实际写入的条目数。
     *
     * 不存在的来源直接跳过——用户可能从没写过记忆，不该因此失败。
     */
    fun zip(sources: List<Source>, outFile: File): Int {
        var count = 0
        outFile.parentFile?.mkdirs()
        ZipOutputStream(outFile.outputStream().buffered()).use { zip ->
            sources.forEach { source ->
                val file = source.file
                when {
                    file.isDirectory -> {
                        val base = file.toPath()
                        file.walkTopDown().filter { it.isFile }.forEach { child ->
                            val relative = base.relativize(child.toPath())
                                .toString()
                                .replace(File.separatorChar, '/')
                            zip.putNextEntry(ZipEntry("${source.entry}/$relative"))
                            child.inputStream().buffered().use { it.copyTo(zip) }
                            zip.closeEntry()
                            count++
                        }
                    }

                    file.isFile -> {
                        zip.putNextEntry(ZipEntry(source.entry))
                        file.inputStream().buffered().use { it.copyTo(zip) }
                        zip.closeEntry()
                        count++
                    }
                }
            }
        }
        return count
    }
}
