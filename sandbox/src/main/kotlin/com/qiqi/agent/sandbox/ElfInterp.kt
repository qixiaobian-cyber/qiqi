package com.qiqi.agent.sandbox

import java.io.File

/**
 * 读取 ELF 文件的 PT_INTERP，也就是动态链接器的路径。
 *
 * 沙箱起不来时，proot 只会给出一个 EFAULT/ENOENT，看不出是 rootfs 缺了
 * 解释器还是别的。Alpine 的 busybox 是动态链接的，解释器是
 * /lib/ld-musl-aarch64.so.1，这个文件在解压时如果符号链接没建出来就会缺，
 * 于是 execve 失败。把解释器路径读出来，才能验证它确实存在于 rootfs 里。
 *
 * 只处理 ELF64 小端（Android arm64 只有这一种）。
 */
object ElfInterp {

    private const val PT_INTERP = 3

    /** 返回解释器路径（如 /lib/ld-musl-aarch64.so.1）。静态链接或读取失败时返回 null。 */
    fun read(file: File): String? = runCatching {
        if (!file.isFile) return@runCatching null
        val bytes = file.readBytes()
        if (bytes.size < 64) return@runCatching null

        // 0x7F 'E' 'L' 'F'
        if (bytes[0] != 0x7F.toByte() ||
            bytes[1] != 'E'.code.toByte() ||
            bytes[2] != 'L'.code.toByte() ||
            bytes[3] != 'F'.code.toByte()
        ) return@runCatching null

        val is64 = bytes[4].toInt() == 2
        val littleEndian = bytes[5].toInt() == 1
        if (!is64 || !littleEndian) return@runCatching null

        val phoff = readLong(bytes, 0x20)
        val phentsize = readShort(bytes, 0x36)
        val phnum = readShort(bytes, 0x38)
        if (phoff <= 0 || phentsize < 56 || phnum <= 0) return@runCatching null

        for (i in 0 until phnum) {
            val base = (phoff + i.toLong() * phentsize).toInt()
            if (base < 0 || base + 56 > bytes.size) break
            if (readInt(bytes, base) != PT_INTERP) continue

            val offset = readLong(bytes, base + 8).toInt()
            val size = readLong(bytes, base + 32).toInt()
            if (offset <= 0 || size <= 0 || offset + size > bytes.size) return@runCatching null

            return@runCatching String(bytes, offset, size - 1, Charsets.UTF_8)
        }
        null
    }.getOrNull()

    private fun readShort(bytes: ByteArray, at: Int): Int =
        (bytes[at].toInt() and 0xFF) or ((bytes[at + 1].toInt() and 0xFF) shl 8)

    private fun readInt(bytes: ByteArray, at: Int): Int =
        readShort(bytes, at) or (readShort(bytes, at + 2) shl 16)

    private fun readLong(bytes: ByteArray, at: Int): Long =
        (readInt(bytes, at).toLong() and 0xFFFFFFFFL) or
            (readInt(bytes, at + 4).toLong() shl 32)
}
