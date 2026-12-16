package com.qiqi.agent.sandbox

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** 一次沙箱执行的结果。 */
data class SandboxResult(
    val stdout: String,
    val stderr: String,
    val exitCode: Int,
    val timedOut: Boolean = false,
) {
    val ok: Boolean get() = exitCode == 0 && !timedOut
}

/**
 * 在 proot + Alpine 里执行命令。
 *
 * 沙箱的主要价值是给模型一个能装包、能跑脚本的 Linux 环境，
 * 而不污染手机本身。
 */
class SandboxRunner(
    private val layout: SandboxLayout,
    /** 用户配置的环境变量，随 proot 进程注入。 */
    private val userEnv: () -> Map<String, String> = { emptyMap() },
) {

    /** 输出上限，避免一个死循环命令把内存吃光。 */
    private val outputLimit = 32 * 1024

    suspend fun run(
        command: String,
        timeoutSeconds: Long = 60,
        workdir: String = "/root",
        verbose: Int = 0,
        extraOptions: List<String> = ProotCommand.DEFAULT_OPTIONS,
        program: String = "/bin/sh",
        binds: List<String>? = ProotCommand.DEFAULT_BINDS,
    ): SandboxResult = withContext(Dispatchers.IO) {
        val state = layout.state()
        if (!state.ready) {
            return@withContext SandboxResult(
                "",
                "沙箱尚未安装：${state.describe()}",
                exitCode = -1,
            )
        }

        val args = ProotCommand.build(
            layout, command, workdir, verbose, extraOptions, program, binds,
        )
        val process = try {
            ProcessBuilder(args)
                .directory(layout.base)
                .apply {
                    environment().clear()
                    environment().putAll(ProotCommand.environment(layout, userEnv()))
                }
                .redirectErrorStream(false)
                .start()
        } catch (e: Exception) {
            return@withContext SandboxResult(
                "",
                buildString {
                    appendLine("启动沙箱失败：${e.message}")
                    appendLine()
                    appendLine("命令：")
                    append(args.joinToString(" "))
                },
                exitCode = -1,
            )
        }

        // 必须先并发读走管道。proot 的 -v 日志量很大，写满 64KB 管道缓冲区后
        // 子进程会阻塞在 write 上，waitFor() 就永远等不到。
        val outBuf = StringBuilder()
        val errBuf = StringBuilder()
        val outJob = thread(name = "sandbox-stdout") {
            synchronized(outBuf) { outBuf.append(process.inputStream.bufferedReader().readLimited()) }
        }
        val errJob = thread(name = "sandbox-stderr") {
            synchronized(errBuf) { errBuf.append(process.errorStream.bufferedReader().readLimited()) }
        }

        val finished = withTimeoutOrNull(timeoutSeconds * 1000) {
            process.waitFor()
        }

        if (finished == null) {
            process.destroyForcibly()
            outJob.join(1000)
            errJob.join(1000)
            return@withContext SandboxResult(
                synchronized(outBuf) { outBuf.toString() },
                synchronized(errBuf) { errBuf.toString() },
                exitCode = -1,
                timedOut = true,
            )
        }

        val exit = process.exitValue()
        outJob.join(2000)
        errJob.join(2000)
        val out = synchronized(outBuf) { outBuf.toString() }
        val err = synchronized(errBuf) { errBuf.toString() }

        // 128+n 表示被信号 n 终止。SIGSYS(31) 说明系统调用被 seccomp 拦截，
        // 这是 Android 上跑非 bionic 二进制最常见的失败原因，单独说明。
        val signalHint = when (exit) {
            128 + 31 -> "被 seccomp 拦截（SIGSYS）：proot 发起了 Android 不允许的系统调用"
            128 + 9 -> "被强制终止（SIGKILL）"
            128 + 11 -> "段错误（SIGSEGV）"
            128 + 6 -> "异常终止（SIGABRT）"
            else -> null
        }

        SandboxResult(
            stdout = out,
            stderr = if (signalHint != null && err.isBlank()) signalHint else err,
            exitCode = exit,
        )
    }

    private fun java.io.Reader.readLimited(): String {
        val buffer = CharArray(8192)
        val out = StringBuilder()
        try {
            while (out.length < outputLimit) {
                val read = read(buffer)
                if (read <= 0) break
                out.append(buffer, 0, read)
            }
        } catch (_: Exception) {
            // 进程被强杀时读取会抛，已有内容照常返回
        }
        return if (out.length >= outputLimit) {
            out.toString() + "\n…（输出过长已截断）"
        } else {
            out.toString()
        }
    }

    /**
     * 分步自检：逐层验证沙箱各环节能否工作。
     *
     * Android 上 proot 失败时，退出码本身说明不了问题在哪一层
     * （loader 起不来、proot 被 seccomp 拦、rootfs 缺文件，表现都是空输出）。
     * 这个方法把链路拆开，每一层单独报告。
     */
    suspend fun diagnose(): List<String> {
        val report = mutableListOf<String>()
        val state = layout.state()
        report += "proot: ${layout.proot.absolutePath} (存在=${layout.proot.exists()})"
        report += "loader: ${layout.loader.absolutePath} " +
            "(存在=${layout.loader.exists()} 可执行=${layout.loader.canExecute()})"
        report += "rootfs: ${layout.rootfs.absolutePath} (存在=${File(layout.rootfs, "bin/busybox").exists()})"
        val shell = File(layout.rootfs, "bin/sh")
        val shellIsLink = java.nio.file.Files.isSymbolicLink(shell.toPath())
        val shellTarget = if (shellIsLink) {
            runCatching { java.nio.file.Files.readSymbolicLink(shell.toPath()).toString() }.getOrNull()
        } else null
        report += "shell: /bin/sh 是链接=$shellIsLink 目标=$shellTarget"

        // guest 程序是动态链接的，proot 交给内核前必须能读到它的解释器。
        // 解释器不在 rootfs 里时 execve 返回 EFAULT，proot 只报 Bad address。
        val busybox = File(layout.rootfs, "bin/busybox")
        if (busybox.isFile) {
            val interp = ElfInterp.read(busybox)
            if (interp == null) {
                report += "busybox 解释器: (静态链接或无 PT_INTERP)"
            } else {
                val interpFile = File(layout.rootfs, interp.removePrefix("/"))
                val isLink = java.nio.file.Files.isSymbolicLink(interpFile.toPath())
                val resolved = runCatching { interpFile.canonicalPath }.getOrNull()
                report += "busybox 解释器: $interp (存在=${interpFile.exists()} 链接=$isLink)"
                if (!interpFile.exists()) {
                    report += "  -> rootfs 里没有这个文件，execve 会返回 Bad address"
                } else if (isLink) {
                    report += "  -> 指向 $resolved"
                }
            }
        }
        report += "状态: ${state.describe()}"

        if (!state.hasProot) {
            report += "结论: proot 缺失，无法启动"
            return report
        }
        if (!state.hasLoader) {
            report += "结论: loader 缺失，proot 会尝试把内置 loader 写到私有目录再执行，" +
                "Android 10 起该目录禁止 execve"
            return report
        }

        // 第 1 层：proot 能否启动（不进入 rootfs）
        val prootTest = runRaw(listOf(layout.proot.absolutePath, "--version"), timeoutSeconds = 10)
        report += "proot --version: exit=${prootTest.exitCode} " +
            prootTest.stdout.trim().take(60) + prootTest.stderr.take(100)

        // 第 2 层：完整启动 rootfs。用 verbose=3 让 proot 把失败原因写到 stderr，
        // 否则它只返回一个 -1，看不出断在哪一步。
        if (state.ready) {
            // 跑几条能反映真实能力的命令，而不是只 echo 一下。
            val checks = listOf(
                "echo" to "echo SANDBOX_OK",
                "uname" to "uname -m",
                "release" to "cat /etc/alpine-release",
                "busybox" to "busybox | head -1",
            )
            for ((label, cmd) in checks) {
                val r = run(cmd, timeoutSeconds = 20)
                report += "[$label] exit=${r.exitCode} out=${r.stdout.trim().take(60)}"
            }

            val full = run("echo SANDBOX_OK", timeoutSeconds = 20, verbose = 3)
            report += "sandbox echo: exit=${full.exitCode} out=${full.stdout.trim().take(80)}"
            val err = full.stderr.trim()
            if (err.isEmpty()) {
                report += "proot 日志: (空)"
            } else {
                // proot 日志很长，只保留能定位问题的行：错误、警告、
                // execve 相关。整段截前 25 行会把真正的报错排掉。
                val lines = err.lineSequence().toList()
                val important = lines.filter {
                    it.contains("error", true) ||
                        it.contains("warning", true) ||
                        it.contains("Bad address", true) ||
                        it.contains("possible causes", true) ||
                        it.contains("execve", true) ||
                        it.contains("loader", true) ||
                        it.contains("POKEDATA", true) ||
                        it.startsWith(" * ")
                }
                report += "proot 日志（关键行）:"
                (if (important.isEmpty()) lines.takeLast(15) else important.take(25))
                    .forEach { report += "  $it" }

                // 日志末尾通常是真正的失败点，固定保留
                report += "proot 日志（末尾）:"
                lines.takeLast(12).forEach { report += "  $it" }
            }
        }

        return report
    }

    /** 直接执行，不走 proot。用于逐层排查。 */
    private suspend fun runRaw(args: List<String>, timeoutSeconds: Long): SandboxResult =
        withContext(Dispatchers.IO) {
            runCatching {
                val process = ProcessBuilder(args)
                    .apply {
                        environment().clear()
                        environment().putAll(ProotCommand.environment(layout, userEnv()))
                    }
                    .start()
                val finished = withTimeoutOrNull(timeoutSeconds * 1000) { process.waitFor() }
                if (finished == null) {
                    process.destroyForcibly()
                    return@runCatching SandboxResult("", "超时", -1, timedOut = true)
                }
                SandboxResult(
                    process.inputStream.bufferedReader().readLimited(),
                    process.errorStream.bufferedReader().readLimited(),
                    process.exitValue(),
                )
            }.getOrElse { SandboxResult("", "启动失败: ${it.message}", -1) }
        }

    /** 往沙箱里放文件。路径相对于 /root。 */
    fun writeFile(relativePath: String, content: String): Result<File> = runCatching {
        val target = File(layout.home, relativePath)
        // 防越界：相对路径不能逃出 home
        if (!target.canonicalPath.startsWith(layout.home.canonicalPath)) {
            throw SecurityException("路径越界：$relativePath")
        }
        target.parentFile?.mkdirs()
        target.writeText(content)
        target
    }
}
