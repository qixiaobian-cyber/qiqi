package com.qiqi.agent.sandbox

import java.io.File

/**
 * Linux 沙箱的安装状态。
 *
 * 沙箱由三部分组成：proot 可执行文件、proot loader、Alpine rootfs。
 * 三者缺一不可，所以状态要能区分「没装」「装了一半」「可用」。
 */
data class SandboxState(
    val hasProot: Boolean = false,
    val hasLoader: Boolean = false,
    val hasRootfs: Boolean = false,
    val rootfsVersion: String = "",
    val installedAt: Long = 0,
    /** 沙箱里是否已有 node / npm / npx。看 rootfs 里的文件，重开设置页仍然显示已安装。 */
    val hasNode: Boolean = false,
    val nodeVersion: String = "",
) {
    val ready: Boolean get() = hasProot && hasLoader && hasRootfs

    /** Node 装好了才显示版本；没装时给一句说明。 */
    val nodeDescription: String get() = if (hasNode) "Node $nodeVersion 已装好" else ""

    /** 给界面看的说明。 */
    fun describe(): String = when {
        ready -> "Alpine $rootfsVersion 已就绪"
        !hasProot && !hasLoader && !hasRootfs -> "尚未安装"
        !hasProot -> "缺少 proot 可执行文件"
        !hasLoader -> "缺少 proot loader"
        else -> "缺少 Alpine 根文件系统"
    }
}

/**
 * proot 运行所需的文件布局。
 *
 * ```
 * <base>/rootfs/          Alpine 根文件系统
 * <base>/home/            用户工作目录（bind 进沙箱的 /root）
 * <base>/tmp/             proot 的临时目录
 * ```
 *
 * proot 与它的 loader 不在这里：两者都用 Android NDK 以 bionic 编译，
 * 随 APK 打进 jniLibs，安装后位于 nativeLibraryDir。
 * Android 10 起只有那个目录允许 execve。
 *
 * proot 取自 termux/proot（上游 proot-me 在 Android 上会段错误，
 * 缺 f2fs-bug、pipe_shadow、statx、ptrace/user 这些针对 Android 的补丁）。
 */
class SandboxLayout(
    val base: File,
    /**
     * proot 可执行文件的位置。
     *
     * Android 10 起，应用私有数据目录禁止 execve（SELinux 限制，与文件权限无关）。
     * 唯一允许执行的目录是 nativeLibraryDir，所以 proot 以 lib*.so 的名字随 APK 打包，
     * 运行时从那里取。默认值只是为了让单元测试能构造对象。
     */
    private val prootPath: File? = null,
    /**
     * proot loader 的位置。
     *
     * proot 不会让内核直接执行 guest 程序，而是执行 loader，由 loader 自己
     * mmap 目标 ELF 再跳转（src/execve/enter.c: "Execute the loader instead
     * of the program"）。所以整个沙箱里唯一需要 execve 权限的就是 loader。
     *
     * 不指定 PROOT_LOADER 时 proot 会把内置 loader 写到 PROOT_TMP_DIR 再执行，
     * 那个目录在应用私有数据下，必然被拒——这正是沙箱起不来的根因。
     */
    private val loaderPath: File? = null,
) {
    val proot: File get() = prootPath ?: File(base, "proot")
    val loader: File get() = loaderPath ?: File(base, "proot-loader")
    val libDir: File get() = File(base, "lib")
    val rootfs: File get() = File(base, "rootfs")
    val home: File get() = File(base, "home")
    val tmp: File get() = File(base, "tmp")

    fun ensureDirs() {
        base.mkdirs()
        libDir.mkdirs()
        rootfs.mkdirs()
        home.mkdirs()
        tmp.mkdirs()
    }

    /** 读取 rootfs 里的 Alpine 版本。 */
    fun rootfsVersion(): String {
        val release = File(rootfs, "etc/alpine-release")
        if (!release.exists()) return ""
        return runCatching { release.readText().trim() }.getOrElse { "" }
    }

    fun state(): SandboxState {
        val node = File(rootfs, "usr/bin/node")
        val npm = File(rootfs, "usr/bin/npm")
        val npx = File(rootfs, "usr/bin/npx")
        val nodeReady = node.isFile && npm.exists() && npx.exists()
        return SandboxState(
            hasProot = proot.exists(),
            hasLoader = loader.exists(),
            hasRootfs = File(rootfs, "bin/busybox").exists(),
            rootfsVersion = rootfsVersion(),
            installedAt = if (base.exists()) base.lastModified() else 0,
            hasNode = nodeReady,
            nodeVersion = if (nodeReady) nodeVersion() else "",
        )
    }

    /** 安装时把 `node -v` 的输出记下来，重开设置页直接显示，不用每次读 40 MB 的二进制。 */
    fun writeNodeVersion(version: String) {
        runCatching { File(base, "node-version").writeText(version.trim()) }
    }

    /** 读安装时记下的 Node 版本；读不到时返回空串。 */
    private fun nodeVersion(): String {
        val file = File(base, "node-version")
        if (!file.isFile) return ""
        return runCatching { file.readText().trim() }.getOrElse { "" }
    }
}

/**
 * 把用户命令包装成 proot 的启动参数。
 *
 * 单独抽出来是为了可测：命令拼接错了在真机上很难看出原因，
 * 在这里用单元测试锁住参数顺序。
 */
object ProotCommand {

    /**
     * @param layout 沙箱文件布局
     * @param command 要在沙箱里执行的命令
     * @param workdir 沙箱内的工作目录
     * @param verbose proot 自身的日志级别（0 关闭）。排障时用 3，
     *        它会把 execve 翻译、loader 路径、绑定表全打到 stderr。
     */
    fun build(
        layout: SandboxLayout,
        command: String,
        workdir: String = "/root",
        verbose: Int = 0,
        extraOptions: List<String> = emptyList(),
        program: String = "/bin/sh",
        binds: List<String>? = DEFAULT_BINDS,
    ): List<String> {
        val args = mutableListOf(layout.proot.absolutePath)
        args += extraOptions
        if (verbose > 0) {
            args += "-v"
            args += verbose.toString()
        }
        args += listOf("-r", layout.rootfs.absolutePath, "-w", workdir)
        binds?.forEach {
            // 设备节点可能被 SELinux 挡住（can't sanitize binding
            // "/dev/full": Permission denied）。绑不进去就跳过，
            // 否则 proot 会为每个失败项打一条警告。
            val host = it.substringBefore(':')
            if (host.startsWith("/") && !java.io.File(host).canRead()) return@forEach
            args += "-b"
            args += it
        }
        // 把宿主的工作目录挂进沙箱，用户文件才能在两边看到
        args += listOf("-b", "${layout.home.absolutePath}:/root")
        // 应用工作区挂到 /workspace：沙箱脚本可直接产出到 /workspace/attachments
        val workspace = File(layout.base.parentFile, "workspace")
        if (workspace.isDirectory) {
            args += listOf("-b", "${workspace.absolutePath}:/workspace")
        }
        args += listOf(program, "-c", command)
        return args
    }

    /**
     * 正式运行时的扩展选项。
     *
     * 不用 --root-id（等同 -0）：它会启用 fake_id0 扩展，hook 掉
     * chmod/chown/open/stat/exec/link 一大批系统调用。沙箱内文件
     * 本就属于应用自己，不需要伪装 root。
     */
    val DEFAULT_OPTIONS = listOf("--link2symlink", "--kill-on-exit")

    /**
     * 默认绑定表。
     *
     * 绑单个设备节点而不是整个 /dev：Android 的 /dev 里有大量当前应用
     * 无权访问的节点，整目录 bind 时 proot 要为每个失败项打警告。
     * 不可读的节点在 build() 里会被跳过。
     */
    val DEFAULT_BINDS = listOf(
        "/dev/null", "/dev/zero", "/dev/full", "/dev/random", "/dev/urandom",
        "/dev/tty", "/dev/ptmx", "/dev/pts",
        "/proc/self/fd:/dev/fd",
        "/proc/self/fd/0:/dev/stdin",
        "/proc/self/fd/1:/dev/stdout",
        "/proc/self/fd/2:/dev/stderr",
        "/proc:/proc",
        "/sys/devices/system/cpu:/sys/devices/system/cpu",
    )

    /** proot 运行所需的环境变量。 */
    fun environment(layout: SandboxLayout, extra: Map<String, String> = emptyMap()): Map<String, String> =
        buildMap {
            // loader 必须在 nativeLibraryDir 里，否则 execve 会被 SELinux 拒绝
            put("PROOT_LOADER", layout.loader.absolutePath)
            // 给 proot 一个可写目录放临时文件，不能是只读的 nativeLibraryDir
            put("PROOT_TMP_DIR", layout.tmp.absolutePath)
            // proot 自身依赖 libtalloc.so，它就在同一个目录里。
            // 应用启动子进程时 Android 不会自动把 nativeLibraryDir 加进
            // LD_LIBRARY_PATH（那是 System.loadLibrary 才做的事）。
            put("LD_LIBRARY_PATH", layout.loader.parentFile?.absolutePath ?: "")
            put("HOME", "/root")
            put("PATH", "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin")
            putAll(extra)
        }
}
