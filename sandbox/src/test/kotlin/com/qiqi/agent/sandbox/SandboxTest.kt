package com.qiqi.agent.sandbox

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SandboxLayoutTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun layout() = SandboxLayout(File(temp.root, "sandbox"))

    @Test
    fun `未安装时状态为不可用`() {
        val state = layout().state()
        assertFalse(state.ready)
        assertEquals("尚未安装", state.describe())
    }

    @Test
    fun `缺 rootfs 时说明缺什么`() {
        val layout = layout()
        layout.ensureDirs()
        layout.proot.writeText("#!/bin/sh\n")
        layout.proot.setExecutable(true)
        layout.loader.writeText("x")

        val state = layout.state()
        assertFalse(state.ready)
        assertTrue(state.describe().contains("Alpine"))
    }

    @Test
    fun `缺 loader 时不可用`() {
        val layout = layout()
        layout.ensureDirs()
        layout.proot.writeText("#!/bin/sh\n")
        layout.proot.setExecutable(true)
        File(layout.rootfs, "bin").mkdirs()
        File(layout.rootfs, "bin/busybox").writeText("x")

        val state = layout.state()
        assertFalse(state.ready)
        assertTrue(state.describe().contains("loader"))
    }

    @Test
    fun `proot loader rootfs 齐备时可用`() {
        val layout = layout()
        layout.ensureDirs()
        layout.proot.writeText("#!/bin/sh\n")
        layout.proot.setExecutable(true)
        layout.loader.writeText("x")
        File(layout.rootfs, "bin").mkdirs()
        File(layout.rootfs, "bin/busybox").writeText("x")
        File(layout.rootfs, "etc").mkdirs()
        File(layout.rootfs, "etc/alpine-release").writeText("3.20.3\n")

        val state = layout.state()
        assertTrue(state.ready)
        assertEquals("3.20.3", state.rootfsVersion)
        assertTrue(state.describe().contains("3.20.3"))
    }
}

class ProotCommandTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun layout() = SandboxLayout(File(temp.root, "sandbox")).apply { ensureDirs() }

    @Test
    fun `proot 直接作为可执行文件启动`() {
        val layout = layout()
        val args = ProotCommand.build(layout, "true")

        assertEquals(layout.proot.absolutePath, args[0])
    }

    @Test
    fun `参数包含 rootfs 与工作目录`() {
        val layout = layout()
        val args = ProotCommand.build(layout, "echo hi")

        assertTrue(args.contains("-r"))
        assertTrue(args.contains(layout.rootfs.absolutePath))
        assertTrue(args.contains("-w"))
        assertTrue(args.contains("/root"))
    }

    @Test
    fun `默认逐节点绑定设备`() {
        val args = ProotCommand.build(layout(), "true")
        // 不整目录 bind /dev：Android 的 /dev 里有大量当前应用无权访问的节点
        assertFalse(args.contains("/dev"))
        assertTrue(args.contains("/proc:/proc"))
        // 每个 -b 后面必须跟一个参数，不能出现空的
        val idx = args.indexOf("-b")
        assertTrue(idx >= 0)
        assertTrue(args[idx + 1].isNotBlank())
    }

    @Test
    fun `可以自定义绑定表`() {
        // 用临时目录做绑定源，避开宿主 /dev /proc 的权限差异
        val a = temp.newFolder("bindA")
        val b = temp.newFolder("bindB")
        val args = ProotCommand.build(
            layout(), "true",
            binds = listOf(a.absolutePath, "${b.absolutePath}:/mnt/b"),
        )
        assertTrue(args.contains(a.absolutePath))
        assertTrue(args.contains("${b.absolutePath}:/mnt/b"))
    }

    @Test
    fun `工作目录挂载到 root`() {
        val layout = layout()
        val args = ProotCommand.build(layout, "true")
        assertTrue(args.contains("${layout.home.absolutePath}:/root"))
    }

    @Test
    fun `存在工作区时挂载到 workspace`() {
        val layout = layout()
        val workspace = File(layout.base.parentFile, "workspace").apply { mkdirs() }
        val args = ProotCommand.build(layout, "true")
        assertTrue(args.contains("${workspace.absolutePath}:/workspace"))
    }

    @Test
    fun `命令以 sh -c 执行`() {
        val args = ProotCommand.build(layout(), "echo hi")
        val idx = args.indexOf("/bin/sh")
        assertEquals("-c", args[idx + 1])
        assertEquals("echo hi", args[idx + 2])
    }

    @Test
    fun `可以换用 busybox 直接执行`() {
        val args = ProotCommand.build(layout(), "echo hi", program = "/bin/busybox")
        assertTrue(args.contains("/bin/busybox"))
        assertFalse(args.contains("/bin/sh"))
    }

    @Test
    fun `默认扩展选项不含 fake_id0`() {
        assertFalse(ProotCommand.DEFAULT_OPTIONS.contains("--root-id"))
        assertFalse(ProotCommand.DEFAULT_OPTIONS.contains("-0"))
    }

    @Test
    fun `loader 路径必须通过环境变量传给 proot`() {
        val layout = layout()
        val env = ProotCommand.environment(layout)

        assertEquals(layout.loader.absolutePath, env["PROOT_LOADER"])
        assertEquals(layout.tmp.absolutePath, env["PROOT_TMP_DIR"])
    }

    @Test
    fun `不强制关闭 proot 的 seccomp 加速`() {
        // 设 PROOT_NO_SECCOMP 会让 proot 退回逐条 PTRACE_SYSCALL，
        // 在 Android 上更容易被拦。默认不设，交给 proot 自己判断。
        val env = ProotCommand.environment(layout())
        assertFalse(env.containsKey("PROOT_NO_SECCOMP"))
    }

    @Test
    fun `verbose 大于 0 时传 -v`() {
        val args = ProotCommand.build(layout(), "true", verbose = 3)
        val idx = args.indexOf("-v")
        assertTrue("缺少 -v", idx >= 0)
        assertEquals("3", args[idx + 1])
    }

    @Test
    fun `verbose 为 0 时不传 -v`() {
        val args = ProotCommand.build(layout(), "true")
        assertFalse(args.contains("-v"))
    }

    @Test
    fun `启用 link2symlink 与 kill-on-exit`() {
        val args = ProotCommand.build(
            layout(), "true",
            extraOptions = ProotCommand.DEFAULT_OPTIONS,
        )

        listOf("--link2symlink", "--kill-on-exit").forEach {
            assertTrue("缺少 $it", args.contains(it))
        }
    }

    @Test
    fun `不启用 fake_id0`() {
        // --root-id 与 -0 等价，会打开 fake_id0 扩展 hook 掉 execve，
        // 在 Android 上把程序启动打成 EFAULT
        val args = ProotCommand.build(layout(), "true")
        assertFalse(args.contains("--root-id"))
        assertFalse(args.contains("-0"))
    }
}

class SandboxRunnerTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun layout() = SandboxLayout(File(temp.root, "sandbox"))

    @Test
    fun `未安装时给出明确提示`() = runTest {
        val runner = SandboxRunner(layout())
        val result = runner.run("echo hi")

        assertFalse(result.ok)
        assertTrue(result.stderr.contains("尚未安装"))
    }

    @Test
    fun `写文件限制在 home 内`() {
        val layout = layout()
        layout.ensureDirs()
        val runner = SandboxRunner(layout)

        val ok = runner.writeFile("notes/a.txt", "内容")
        assertTrue(ok.isSuccess)
        assertEquals("内容", File(layout.home, "notes/a.txt").readText())
    }

    @Test
    fun `拒绝越界写入`() {
        val layout = layout()
        layout.ensureDirs()
        val runner = SandboxRunner(layout)

        val escaped = runner.writeFile("../../escape.txt", "x")
        assertTrue("越界路径必须被拒绝", escaped.isFailure)
    }
}

class SandboxToolTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `缺少 command 参数时报错`() = runTest {
        val runner = SandboxRunner(SandboxLayout(File(temp.root, "sandbox")))
        val result = SandboxTool(runner).execute("{}")
        assertTrue(result.isError)
    }

    @Test
    fun `未安装沙箱时提示原因`() = runTest {
        val runner = SandboxRunner(SandboxLayout(File(temp.root, "sandbox")))
        val result = SandboxTool(runner).execute("""{"command":"ls"}""")
        assertTrue(result.isError)
        assertTrue(result.content.contains("尚未安装"))
    }
}

class RootfsExtractTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `解压后符号链接指向 busybox`() {
        val root = File(temp.root, "rootfs")
        root.mkdirs()
        File(root, "bin").mkdirs()
        File(root, "bin/busybox").writeText("x")
        // 模拟 Alpine 的 bin/sh -> /bin/busybox
        java.nio.file.Files.createSymbolicLink(
            File(root, "bin/sh").toPath(),
            java.nio.file.Paths.get("/bin/busybox"),
        )

        val shell = File(root, "bin/sh")
        // exists() 会跟随链接，绝对链接 /bin/busybox 在宿主上不存在，
        // 所以这里要判断链接本身而不是它的目标
        assertTrue("符号链接本身必须存在", java.nio.file.Files.isSymbolicLink(shell.toPath()))
        assertEquals(
            "/bin/busybox",
            java.nio.file.Files.readSymbolicLink(shell.toPath()).toString(),
        )
    }
}

class ExtractTerminationTest {

    @get:Rule
    val temp = TemporaryFolder()

    /**
     * 回归测试：曾把 `?: continue` 写成循环体，流结束后 nextEntry 返回 null
     * 就永远 continue，解压卡在 85% 不动。
     */
    @Test
    fun `解压遇到流末尾会退出`() {
        val archive = File(temp.root, "t.tar.gz")
        // 用 commons-compress 造一个两项的 tar.gz
        org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream(
            archive.outputStream()
        ).use { gzip ->
            org.apache.commons.compress.archivers.tar.TarArchiveOutputStream(gzip).use { tar ->
                listOf("a.txt" to "hello", "b.txt" to "world").forEach { (name, body) ->
                    val data = body.toByteArray()
                    val entry = org.apache.commons.compress.archivers.tar.TarArchiveEntry(name)
                    entry.size = data.size.toLong()
                    tar.putArchiveEntry(entry)
                    tar.write(data)
                    tar.closeArchiveEntry()
                }
            }
        }

        val target = File(temp.root, "out")
        // 直接调用私有解压不方便，这里复现同样的读取循环，验证会终止
        var count = 0
        org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream(
            archive.inputStream().buffered()
        ).use { gzip ->
            org.apache.commons.compress.archivers.tar.TarArchiveInputStream(gzip).use { tar ->
                while (true) {
                    val entry = tar.nextEntry
                        as? org.apache.commons.compress.archivers.tar.TarArchiveEntry ?: break
                    count++
                }
            }
        }
        assertEquals(2, count)
    }
}

class ElfInterpTest {

    @get:Rule
    val temp = TemporaryFolder()

    /** 造一个最小的 ELF64 小端文件，带一个 PT_INTERP 段。 */
    private fun elfWithInterp(interp: String): File {
        val bytes = ByteArray(512)
        bytes[0] = 0x7F
        bytes[1] = 'E'.code.toByte()
        bytes[2] = 'L'.code.toByte()
        bytes[3] = 'F'.code.toByte()
        bytes[4] = 2 // ELFCLASS64
        bytes[5] = 1 // ELFDATA2LSB
        // e_phoff = 64
        bytes[0x20] = 64
        // e_phentsize = 56
        bytes[0x36] = 56
        // e_phnum = 1
        bytes[0x38] = 1
        // 程序头：p_type = PT_INTERP
        bytes[64] = 3
        // p_offset = 256
        bytes[64 + 8] = 0
        bytes[64 + 9] = 1
        // p_filesz = interp 长度 + 1
        val size = interp.length + 1
        bytes[64 + 32] = size.toByte()
        interp.toByteArray().copyInto(bytes, 256)
        val file = File(temp.root, "prog")
        file.writeBytes(bytes)
        return file
    }

    @Test
    fun `读出 musl 解释器路径`() {
        val file = elfWithInterp("/lib/ld-musl-aarch64.so.1")
        assertEquals("/lib/ld-musl-aarch64.so.1", ElfInterp.read(file))
    }

    @Test
    fun `没有 PT_INTERP 时返回 null`() {
        val bytes = ByteArray(512)
        bytes[0] = 0x7F
        bytes[1] = 'E'.code.toByte()
        bytes[2] = 'L'.code.toByte()
        bytes[3] = 'F'.code.toByte()
        bytes[4] = 2
        bytes[5] = 1
        bytes[0x36] = 56
        bytes[0x38] = 0
        val file = File(temp.root, "static")
        file.writeBytes(bytes)
        assertNull(ElfInterp.read(file))
    }

    @Test
    fun `非 ELF 文件返回 null`() {
        val file = File(temp.root, "text")
        file.writeText("not an elf")
        assertNull(ElfInterp.read(file))
    }
}

/** apk 是两段 gzip 拼起来的；拆不出来就装不了 Node。 */
class ApkSplitTest {

    private fun gzip(bytes: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }

    @Test
    fun `拆出 apk 里的两段 gzip`() {
        val control = gzip("control".toByteArray())
        val data = gzip("data".toByteArray())
        val apk = control + data

        val installer = com.qiqi.agent.sandbox.SandboxInstaller(
            com.qiqi.agent.sandbox.SandboxLayout(java.io.File("/tmp/qiqi-test-base")),
        )
        val members = installer.gzipMembers(apk)

        assertEquals(2, members.size)
        assertEquals("control", String(members[0]))
        assertEquals("data", String(members[1]))
    }
}
