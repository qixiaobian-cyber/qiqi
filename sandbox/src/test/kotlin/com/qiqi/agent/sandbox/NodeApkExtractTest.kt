package com.qiqi.agent.sandbox

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class NodeApkExtractTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `npm apk 解压出 npm-cli js`() {
        val apk = File("/tmp/apkv/apks/npm-10.9.1-r0.apk")
        if (!apk.isFile) return
        val layout = SandboxLayout(File(temp.root, "sandbox"))
        layout.ensureDirs()
        SandboxInstaller(layout).extractApk(apk, layout.rootfs)
        assertTrue(File(layout.rootfs, "usr/lib/node_modules/npm/bin/npm-cli.js").isFile)
    }

    @Test
    fun `npm apk 重复解压仍然正常`() {
        val apk = File("/tmp/apkv/apks/npm-10.9.1-r0.apk")
        if (!apk.isFile) return
        val layout = SandboxLayout(File(temp.root, "sandbox"))
        layout.ensureDirs()
        val installer = SandboxInstaller(layout)
        installer.extractApk(apk, layout.rootfs)
        installer.extractApk(apk, layout.rootfs)
        val cli = File(layout.rootfs, "usr/lib/node_modules/npm/bin/npm-cli.js")
        println("cli exists=${cli.exists()} isSymlink=${Files.isSymbolicLink(cli.toPath())}")
        assertTrue(cli.isFile)
        assertFalse(Files.isSymbolicLink(cli.toPath()))
        val link = File(layout.rootfs, "usr/bin/npm")
        println("bin/npm isSymlink=${Files.isSymbolicLink(link.toPath())} target=${Files.readSymbolicLink(link.toPath())}")
        assertTrue(Files.isSymbolicLink(link.toPath()))
    }
}
