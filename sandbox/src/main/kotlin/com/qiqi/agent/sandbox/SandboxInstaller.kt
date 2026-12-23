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

    /**
     * 给沙箱装 Node（node / npm / npx）。
     *
     * 不走 apk：proot 下没有 fake root，`apk add` 会 Permission denied，
     * 所以直接把 Alpine 的 apk 解出来——apk 内部就是「控制段 + 数据段」两段 gzip。
     *
     * 版本组合在 arm64 上实测可用：node 20.15.1 / npm 10.9.1。
     * 只装 rootfs 里没有的依赖，已有的 musl / libcrypto3 / zlib 不动。
     */
    suspend fun installNode(progress: Progress = Progress { _, _ -> }): InstallResult =
        withContext(Dispatchers.IO) {
            layout.ensureDirs()
            if (!layout.state().ready) {
                return@withContext InstallResult(false, "先装 Alpine 沙箱，再装 Node")
            }
            val cache = File(layout.base, "apk").apply { mkdirs() }
            NODE_PACKAGES.forEachIndexed { index, (file, urls) ->
                progress.onProgress("下载 Node 组件", 0.02f + index.toFloat() / NODE_PACKAGES.size * 0.92f)
                val apk = File(cache, file)
                if (!apk.isFile || apk.length() == 0L) {
                    var ok = false
                    var last: Throwable? = null
                    for (url in urls) {
                        val result = runCatching { download(url, apk) {} }
                        if (result.isSuccess && apk.length() > 0) {
                            ok = true
                            break
                        }
                        last = result.exceptionOrNull()
                        apk.delete()
                    }
                    if (!ok) return@withContext InstallResult(false, "下载 $file 失败：${last?.message}")
                }
                val extracted = runCatching { extractApk(apk, layout.rootfs) }
                if (extracted.isFailure) {
                    return@withContext InstallResult(false, "解压 $file 失败：${extracted.exceptionOrNull()?.message}")
                }
            }
            val node = File(layout.rootfs, "usr/bin/node")
            if (!node.isFile) return@withContext InstallResult(false, "装完后没找到 /usr/bin/node")
            progress.onProgress("完成", 1f)
            InstallResult(true, "Node 已装好，沙箱终端里可直接用 node / npm / npx")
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
        GzipCompressorInputStream(archive.inputStream().buffered()).use { gzip ->
            TarArchiveInputStream(gzip).use { tar ->
                extractTarStream(tar, target) { count ->
                    // 按条目数估算进度：Alpine minirootfs 约 550 项
                    if (count % 20 == 0) onProgress((count / 550f).coerceIn(0f, 0.99f))
                }
            }
        }
    }

    /** 把一个 apk（两段 gzip）里的数据段解到 target。 */
    internal fun extractApk(apk: File, target: File) {
        target.mkdirs()
        gzipMembers(apk.readBytes()).forEach { member ->
            // 数据段才是 tar：tar 头里偏移 257 处是 "ustar"
            if (member.size <= 512 || String(member, 257, 5, Charsets.US_ASCII) != "ustar") return@forEach
            TarArchiveInputStream(java.io.ByteArrayInputStream(member)).use { tar ->
                extractTarStream(tar, target) {}
            }
        }
    }

    private fun extractTarStream(tar: TarArchiveInputStream, target: File, onEntry: (Int) -> Unit) {
        val root = target.absoluteFile.toPath().normalize()
        var count = 0
        while (true) {
            val entry = tar.nextEntry as? TarArchiveEntry ?: break
            onEntry(++count)
            // 只做词法归一化，不解析符号链接：rootfs 里满是 usr/bin/xxx -> busybox 这类链接，
            // canonicalFile 会把已存在的链接解析成目标路径（重装 / 重试时就会删掉目标文件、
            // 把文件写到别处，报出「npm-cli.js: open failed: ENOENT」这种错）。
            val outPath = root.resolve(entry.name).normalize()
            // 防越界：压缩包不能写到 rootfs 之外
            if (!outPath.startsWith(root)) {
                throw SecurityException("压缩包包含越界路径：${entry.name}")
            }
            val out = outPath.toFile()
            when {
                entry.isDirectory -> {
                    if (isLink(out) || (out.exists() && !out.isDirectory)) out.delete()
                    out.mkdirs()
                }

                entry.isSymbolicLink -> {
                    out.parentFile?.mkdirs()
                    // 先删掉可能存在的旧文件（含同名软链接），否则创建符号链接会失败
                    if (out.exists() || isLink(out)) out.delete()
                    runCatching {
                        java.nio.file.Files.createSymbolicLink(
                            out.toPath(),
                            java.nio.file.Paths.get(entry.linkName),
                        )
                    }
                }

                entry.isLink -> {
                    out.parentFile?.mkdirs()
                    val source = root.resolve(entry.linkName).normalize().toFile()
                    if (out.exists() || isLink(out)) out.delete()
                    runCatching { java.nio.file.Files.createLink(out.toPath(), source.toPath()) }
                }

                else -> {
                    out.parentFile?.mkdirs()
                    // 同名处若是软链接，outputStream 会顺着链接写到别处：先删掉链接本身
                    if (isLink(out) || out.isDirectory) out.delete()
                    out.outputStream().buffered().use { tar.copyTo(it) }
                    applyMode(out, entry.mode)
                }
            }
        }
    }

    /** 判断文件本身是不是符号链接（不跟随链接）。 */
    private fun isLink(file: File): Boolean =
        runCatching { java.nio.file.Files.isSymbolicLink(file.toPath()) }.getOrDefault(false)

    /**
     * 拆出 gzip 的每一段。
     *
     * apk 是「gzip(控制段) + gzip(数据段)」拼起来的，Java 的 GZIPInputStream 会把
     * 多段当成一个流读掉，所以这里自己解析 gzip 头，按段 inflate。
     */
    internal fun gzipMembers(data: ByteArray): List<ByteArray> {
        val members = mutableListOf<ByteArray>()
        var offset = 0
        while (offset + 18 <= data.size &&
            data[offset] == 0x1f.toByte() && data[offset + 1] == 0x8b.toByte()
        ) {
            var cursor = offset + 10
            val flags = data[offset + 3].toInt() and 0xff
            if (flags and 0x04 != 0) {
                val xlen = (data[cursor].toInt() and 0xff) or ((data[cursor + 1].toInt() and 0xff) shl 8)
                cursor += 2 + xlen
            }
            if (flags and 0x08 != 0) {
                while (cursor < data.size && data[cursor] != 0.toByte()) cursor++
                cursor++
            }
            if (flags and 0x10 != 0) {
                while (cursor < data.size && data[cursor] != 0.toByte()) cursor++
                cursor++
            }
            if (flags and 0x02 != 0) cursor += 2
            if (cursor >= data.size) break

            val inflater = java.util.zip.Inflater(true)
            inflater.setInput(data, cursor, data.size - cursor)
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (!inflater.finished()) {
                val read = runCatching { inflater.inflate(buffer) }.getOrElse { -1 }
                if (read <= 0) break
                out.write(buffer, 0, read)
            }
            val remaining = inflater.remaining
            inflater.end()
            val member = out.toByteArray()
            if (member.isEmpty()) break
            members += member
            // 段尾 8 字节是 CRC32 + ISIZE
            offset = data.size - remaining + 8
        }
        return members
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
        /** 国内镜像优先，官方 CDN 兜底。 */
        private val ALPINE_MIRRORS = listOf(
            "https://mirrors.ustc.edu.cn/alpine/v3.20",
            "https://mirrors.tuna.tsinghua.edu.cn/alpine/v3.20",
            "https://dl-cdn.alpinelinux.org/alpine/v3.20",
        )

        /**
         * Node 需要的 apk。
         *
         * rootfs 里已有的 musl / libcrypto3 / libssl3 / zlib / ca-certificates-bundle
         * 不重复下发，避免覆盖系统库。
         */
        private val NODE_APKS = listOf(
            "main" to "nodejs-20.15.1-r0.apk",
            "community" to "npm-10.9.1-r0.apk",
            "main" to "ada-libs-2.7.8-r0.apk",
            "main" to "libbase64-0.5.2-r0.apk",
            "main" to "brotli-libs-1.1.0-r2.apk",
            "main" to "c-ares-1.33.1-r0.apk",
            "main" to "nghttp2-libs-1.62.1-r0.apk",
            "main" to "libstdc++-13.2.1_git20240309-r1.apk",
            "main" to "libgcc-13.2.1_git20240309-r1.apk",
            "main" to "icu-libs-74.2-r1.apk",
            "main" to "icu-data-en-74.2-r1.apk",
        )

        /** 文件名 → 各镜像的下载地址。 */
        internal val NODE_PACKAGES: List<Pair<String, List<String>>> = NODE_APKS.map { (repo, file) ->
            file to ALPINE_MIRRORS.map { "$it/$repo/aarch64/$file" }
        }

        val ROOTFS_URLS = listOf(
            "https://mirrors.ustc.edu.cn/alpine/v3.20/releases/aarch64/$ROOTFS_FILE",
            "https://mirrors.tuna.tsinghua.edu.cn/alpine/v3.20/releases/aarch64/$ROOTFS_FILE",
            "https://dl-cdn.alpinelinux.org/alpine/v3.20/releases/aarch64/$ROOTFS_FILE",
        )
    }
}
