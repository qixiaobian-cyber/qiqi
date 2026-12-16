package com.qiqi.agent.sandbox

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * 沙箱安装器。
 *
 * proot 随 APK 打包，无需下载；这里只负责下载并解压 Alpine rootfs。
 *
 * 注意：proot 依赖 ptrace。Android 上多数机型允许，但部分厂商 ROM
 * 会限制 ptrace，装完后需要实际跑一次才能确认可用。
 */
class SandboxInstaller(private val layout: SandboxLayout) {

    /** 下载进度回调，供界面显示。 */
    fun interface Progress {
        fun onProgress(stage: String, fraction: Float)
    }

    data class InstallResult(val ok: Boolean, val message: String)

    suspend fun install(progress: Progress = Progress { _, _ -> }): InstallResult =
        withContext(Dispatchers.IO) {
            layout.ensureDirs()

            // 2. rootfs 从网络下载
            progress.onProgress("下载 Alpine", 0.10f)
            val archive = File(layout.base, "rootfs.tar.gz")
            var lastError: Throwable? = null
            var downloaded = false
            for (url in ROOTFS_URLS) {
                val host = url.substringAfter("//").substringBefore("/")
                val result = runCatching {
                    download(url, archive) { fraction ->
                        progress.onProgress("下载 Alpine（$host）", 0.10f + fraction * 0.70f)
                    }
                }
                if (result.isSuccess) {
                    downloaded = true
                    break
                }
                lastError = result.exceptionOrNull()
                archive.delete()
            }
            if (!downloaded) {
                return@withContext InstallResult(
                    false,
                    "下载失败：${lastError?.message}",
                )
            }

            progress.onProgress("解压", 0.85f)
            val extracted = runCatching {
                extract(archive, layout.rootfs) { fraction ->
                    progress.onProgress("解压", 0.85f + fraction * 0.10f)
                }
            }
            archive.delete()
            if (extracted.isFailure) {
                return@withContext InstallResult(false, "解压失败：${extracted.exceptionOrNull()?.message}")
            }

            progress.onProgress("校验", 0.95f)
            val state = layout.state()
            if (!state.ready) {
                return@withContext InstallResult(false, "安装后校验失败：${state.describe()}")
            }

            // 符号链接必须真的建出来了，否则 proot 起不了 shell。
            // 注意不能用 exists()：它会跟随链接，而 /bin/sh 指向绝对路径
            // /bin/busybox，在宿主上并不存在。
            val shell = File(layout.rootfs, "bin/sh")
            if (!java.nio.file.Files.isSymbolicLink(shell.toPath()) && !shell.exists()) {
                return@withContext InstallResult(false, "解压后 /bin/sh 不存在，rootfs 不完整")
            }

            progress.onProgress("完成", 1f)
            InstallResult(true, "Alpine ${state.rootfsVersion} 已就绪")
        }

    /** 下载到文件，带进度。 */
    private fun download(url: String, target: File, onProgress: (Float) -> Unit) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            // 单次读超时。卡住不动超过 15 秒就换下一个源，
            // 而不是一直等到天荒地老。
            readTimeout = 15_000
            instanceFollowRedirects = true
        }
        try {
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("HTTP ${connection.responseCode}")
            }
            val total = connection.contentLengthLong
            connection.inputStream.use { input ->
                target.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var written = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        written += read
                        if (total > 0) onProgress((written.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    /**
     * 解压 tar.gz。
     *
     * 不用系统 tar：Android 的 toybox tar 在应用沙箱里创建符号链接会失败，
     * 而 Alpine 的 /bin/sh 等大量文件都是指向 busybox 的符号链接。
     * 解压后 shell 起不来，表现就是 proot 退出码 255、无任何输出。
     */
    private fun extract(archive: File, target: File, onProgress: (Float) -> Unit = {}) {
        target.mkdirs()
        val root = target.canonicalFile
        var count = 0
        GzipCompressorInputStream(archive.inputStream().buffered()).use { gzip ->
            TarArchiveInputStream(gzip).use { tar ->
                while (true) {
                    val entry = tar.nextEntry as? TarArchiveEntry ?: break
                    // 按条目数估算进度：Alpine minirootfs 约 550 项
                    if (++count % 20 == 0) onProgress((count / 550f).coerceIn(0f, 0.99f))
                    val out = File(root, entry.name).canonicalFile
                    // 防越界：压缩包不能写到 rootfs 之外
                    if (!out.path.startsWith(root.path)) {
                        throw SecurityException("压缩包包含越界路径：${entry.name}")
                    }
                    when {
                        entry.isDirectory -> out.mkdirs()

                        entry.isSymbolicLink -> {
                            out.parentFile?.mkdirs()
                            // 先删掉可能存在的旧文件，否则创建符号链接会失败
                            out.delete()
                            java.nio.file.Files.createSymbolicLink(
                                out.toPath(),
                                java.nio.file.Paths.get(entry.linkName),
                            )
                        }

                        entry.isLink -> {
                            out.parentFile?.mkdirs()
                            val source = File(root, entry.linkName)
                            out.delete()
                            java.nio.file.Files.createLink(out.toPath(), source.toPath())
                        }

                        else -> {
                            out.parentFile?.mkdirs()
                            out.outputStream().buffered().use { tar.copyTo(it) }
                            applyMode(out, entry.mode)
                        }
                    }
                }
            }
        }
    }

    /** 保留可执行位，否则 rootfs 里的程序都跑不起来。 */
    private fun applyMode(file: File, mode: Int) {
        file.setReadable(true, false)
        file.setWritable(mode and 0b010_000_000 != 0, true)
        file.setExecutable(mode and 0b001_000_000 != 0, false)
    }

    companion object {
        /** Alpine minirootfs 文件名。 */
        const val ROOTFS_FILE = "alpine-minirootfs-3.20.3-aarch64.tar.gz"

        /**
         * 下载源，按顺序尝试。
         *
         * 官方 CDN 在国内很慢（3.8 MB 可能要几分钟），优先走国内镜像。
         */
        val ROOTFS_URLS = listOf(
            "https://mirrors.ustc.edu.cn/alpine/v3.20/releases/aarch64/$ROOTFS_FILE",
            "https://mirrors.tuna.tsinghua.edu.cn/alpine/v3.20/releases/aarch64/$ROOTFS_FILE",
            "https://dl-cdn.alpinelinux.org/alpine/v3.20/releases/aarch64/$ROOTFS_FILE",
        )
    }
}
