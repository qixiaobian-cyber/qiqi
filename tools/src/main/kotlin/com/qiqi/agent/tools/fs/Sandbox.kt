package com.qiqi.agent.tools.fs

import java.io.File
import java.io.IOException
import java.nio.file.Path
/**
 * 工作区路径约束。
 *
 * 模型给出的路径可能包含 `..`、绝对路径或指向外部的软链。所有文件工具都必须
 * 经过 [resolve] 归一化后再使用，否则一次 `read_file("/data/data/...")` 就能
 * 读到应用私有数据。
 */
class Sandbox(private val root: File) {

    init {
        require(root.exists() || root.mkdirs()) { "无法创建工作区目录：${root.absolutePath}" }
    }

    val rootPath: Path = root.canonicalFile.toPath()

    /**
     * 把用户/模型给出的路径解析为工作区内的真实路径。
     *
     * 先对路径做真实化（解析软链与 `..`）再比对，不能只依赖 [File.getCanonicalFile]：
     * 当链尾不存在时，canonical 会保留未解析的软链片段，从而放过一次越界访问。
     *
     * @throws SecurityException 路径越界
     */
    fun resolve(raw: String): File {
        if (raw.isBlank()) throw SecurityException("路径不能为空")
        val candidate = File(raw).let { if (it.isAbsolute) it else File(root, raw) }
        val canonicalRoot = root.canonicalFile
        val real = candidate.toPath().toRealPathOrNearest()

        if (real != canonicalRoot.toPath() && !real.startsWith(canonicalRoot.toPath())) {
            throw SecurityException("路径越界，只能访问工作区内的文件：$raw")
        }
        return real.toFile()
    }

    /**
     * 解析真实路径：链尾存在则直接 realpath；不存在则逐级向上找到存在的祖先，
     * 真实化后再拼回剩余部分，这样写新文件时也能做越界检查。
     */
    private fun Path.toRealPathOrNearest(): Path {
        var current: Path? = this
        val tail = ArrayDeque<String>()
        while (current != null) {
            try {
                val real = current.toRealPath()
                return tail.fold(real) { acc, name -> acc.resolve(name) }
            } catch (e: IOException) {
                val name = current.fileName?.toString() ?: break
                tail.addFirst(name)
                current = current.parent
            }
        }
        throw SecurityException("无法解析路径")
    }

    /** 解析并确保父目录存在，用于写入。 */
    fun resolveForWrite(raw: String): File {
        val file = resolve(raw)
        val parent = file.parentFile
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw IOException("无法创建目录：${parent.absolutePath}")
        }
        return file
    }

    /** 相对于工作区的展示路径，用于回给模型，避免暴露绝对路径。 */
    fun relative(file: File): String {
        val root = root.canonicalFile
        val rel = file.canonicalFile.toRelativeString(root)
        return if (rel.isEmpty()) "." else rel
    }
}
