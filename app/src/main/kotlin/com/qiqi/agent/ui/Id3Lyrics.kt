package com.qiqi.agent.ui

import java.io.File
import java.io.RandomAccessFile

/** 一行歌词。 */
data class LyricLine(
    /** 时间戳（毫秒）。0 表示没有时间轴，只能整段显示。 */
    val timeMs: Long,
    val text: String,
)

/**
 * 从 MP3 的 ID3v2 标签里读歌词。
 *
 * 网易云、QQ 音乐这类播放器都是这么做的：模型把歌词写进 USLT（纯文本）与
 * SYLT（带时间轴），播放器读标签显示。自己解析而不是加第三方库，
 * 是因为只需要读两个帧，而依赖会引入整包体积。
 *
 * 支持 ID3v2.3 / v2.4 的非压缩帧。加密与压缩帧直接跳过——
 * 那种情况极少见，且解压要额外实现。
 */
object Id3Lyrics {

    /** 解析结果：优先带时间轴的，其次纯文本。 */
    data class Result(
        val synced: List<LyricLine> = emptyList(),
        val plain: String = "",
        /** APIC 封面图的原始字节，没有则为空。 */
        val cover: ByteArray = ByteArray(0),
    ) {
        val hasAny: Boolean get() = synced.isNotEmpty() || plain.isNotBlank()

        // data class 带 ByteArray 要手写 equals/hashCode，否则比较的是引用
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Result) return false
            return synced == other.synced &&
                plain == other.plain &&
                cover.contentEquals(other.cover)
        }

        override fun hashCode(): Int {
            var result = synced.hashCode()
            result = 31 * result + plain.hashCode()
            result = 31 * result + cover.contentHashCode()
            return result
        }
    }

    fun read(file: File): Result {
        if (!file.isFile || file.length() < 10) return Result()
        return runCatching { readTag(file) }.getOrElse { Result() }
    }

    private fun readTag(file: File): Result {
        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(10)
            raf.readFully(header)
            if (header[0] != 'I'.code.toByte() ||
                header[1] != 'D'.code.toByte() ||
                header[2] != '3'.code.toByte()
            ) {
                return Result()
            }
            val major = header[3].toInt() and 0xFF
            if (major !in 3..4) return Result()

            val tagSize = syncSafe(header, 6)
            val body = ByteArray(tagSize)
            val read = raf.read(body)
            if (read <= 0) return Result()

            var offset = 0
            var plain = ""
            var synced = emptyList<LyricLine>()
            var cover = ByteArray(0)

            // 跳过扩展头
            if (header[5].toInt() and 0x40 != 0 && body.size >= 4) {
                offset = 4 + ((body[0].toInt() and 0xFF) shl 24 or
                    ((body[1].toInt() and 0xFF) shl 16) or
                    ((body[2].toInt() and 0xFF) shl 8) or
                    (body[3].toInt() and 0xFF))
            }

            while (offset + 10 <= body.size) {
                val id = String(body, offset, 4, Charsets.ISO_8859_1)
                if (!id.all { it.isLetterOrDigit() }) break
                val frameSize = if (major == 4) {
                    syncSafe(body, offset + 4)
                } else {
                    readInt(body, offset + 4)
                }
                val flags = body[offset + 8].toInt() and 0xFF
                val dataStart = offset + 10
                val dataEnd = dataStart + frameSize
                if (frameSize <= 0 || dataEnd > body.size) break

                // 压缩(0x80) 或 加密(0x40)：跳过，不尝试解
                val compressed = flags and 0x08 != 0
                val encrypted = flags and 0x04 != 0
                if (!compressed && !encrypted) {
                    val frame = body.copyOfRange(dataStart, dataEnd)
                    when (id) {
                        "USLT" -> if (plain.isBlank()) plain = parseUslt(frame)
                        "SYLT" -> if (synced.isEmpty()) synced = parseSylt(frame)
                        "APIC" -> if (cover.isEmpty()) cover = parseApic(frame)
                    }
                }
                offset = dataEnd
            }

            // SYLT 没有时，尝试把 USLT 里的 [mm:ss] 时间轴也解析出来
            if (synced.isEmpty() && plain.isNotBlank()) {
                synced = parseLrc(plain)
            }
            return Result(synced = synced, plain = plain, cover = cover)
        }
    }

    /** USLT：编码 + 语言(3) + 描述(NUL 结尾) + 正文。 */
    private fun parseUslt(frame: ByteArray): String {
        if (frame.size < 5) return ""
        val encoding = frame[0].toInt()
        var index = 4 // 编码 1 + 语言 3
        // 跳过描述
        index = when (encoding) {
            1, 2 -> {
                while (index + 1 < frame.size && !(frame[index] == 0.toByte() && frame[index + 1] == 0.toByte())) index += 2
                index + 2
            }
            else -> {
                while (index < frame.size && frame[index] != 0.toByte()) index++
                index + 1
            }
        }
        if (index >= frame.size) return ""
        return decodeText(frame, index, encoding).trim()
    }

    /**
     * SYLT：编码 + 语言(3) + 时间格式 + 内容类型 + 描述(NUL) + 若干
     * (文本 + NUL + 时间戳 4 字节大端)。
     */
    private fun parseSylt(frame: ByteArray): List<LyricLine> {
        if (frame.size < 7) return emptyList()
        val encoding = frame[0].toInt()
        var index = 6 // 编码1 + 语言3 + 时间格式1 + 内容类型1
        index = when (encoding) {
            1, 2 -> {
                while (index + 1 < frame.size && !(frame[index] == 0.toByte() && frame[index + 1] == 0.toByte())) index += 2
                index + 2
            }
            else -> {
                while (index < frame.size && frame[index] != 0.toByte()) index++
                index + 1
            }
        }

        val lines = mutableListOf<LyricLine>()
        while (index < frame.size) {
            val textStart = index
            val terminator = when (encoding) {
                1, 2 -> {
                    var i = index
                    while (i + 1 < frame.size && !(frame[i] == 0.toByte() && frame[i + 1] == 0.toByte())) i += 2
                    i
                }
                else -> {
                    var i = index
                    while (i < frame.size && frame[i] != 0.toByte()) i++
                    i
                }
            }
            if (terminator + 2 >= frame.size) break
            val text = decodeText(frame, textStart, encoding, terminator - textStart)
            index = terminator + (if (encoding == 1 || encoding == 2) 2 else 1)
            if (index + 4 > frame.size) break
            val time = readInt(frame, index).toLong()
            index += 4
            if (text.isNotBlank()) lines += LyricLine(timeMs = time, text = text.trim())
        }
        return lines
    }

    /**
     * APIC：编码 + MIME(NUL) + 图片类型(1) + 描述(NUL) + 图片数据。
     *
     * 只取第一张，且限制大小——封面通常几百 KB，超过 4MB 的按异常处理，
     * 不为了显示一张封面把内存吃满。
     */
    private fun parseApic(frame: ByteArray): ByteArray {
        if (frame.size < 4) return ByteArray(0)
        val encoding = frame[0].toInt()
        var index = 1

        // MIME 是 ISO-8859-1，恒以单字节 0 结尾
        while (index < frame.size && frame[index] != 0.toByte()) index++
        index++
        index++ // 跳过图片类型 1 字节
        if (index >= frame.size) return ByteArray(0)

        // 描述按编码字段决定结尾形式
        index = when (encoding) {
            1, 2 -> {
                while (index + 1 < frame.size && !(frame[index] == 0.toByte() && frame[index + 1] == 0.toByte())) index += 2
                index + 2
            }
            else -> {
                while (index < frame.size && frame[index] != 0.toByte()) index++
                index + 1
            }
        }
        if (index >= frame.size) return ByteArray(0)

        val data = frame.copyOfRange(index, frame.size)
        return if (data.size > MAX_COVER_BYTES) ByteArray(0) else data
    }

    private const val MAX_COVER_BYTES = 4 * 1024 * 1024

    /** 解析 `[mm:ss.xx]歌词` 形式的 LRC。 */
    fun parseLrc(text: String): List<LyricLine> {
        val timeTag = Regex("""\[(\d{1,2}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
        val lines = mutableListOf<LyricLine>()
        text.lines().forEach { raw ->
            val tags = timeTag.findAll(raw).toList()
            if (tags.isEmpty()) return@forEach
            val content = raw.substring(tags.last().range.last + 1).trim()
            if (content.isBlank()) return@forEach
            tags.forEach { tag ->
                val minutes = tag.groupValues[1].toLongOrNull() ?: 0
                val seconds = tag.groupValues[2].toLongOrNull() ?: 0
                val fractionRaw = tag.groupValues[3]
                val millis = when (fractionRaw.length) {
                    0 -> 0L
                    1 -> fractionRaw.toLong() * 100
                    2 -> fractionRaw.toLong() * 10
                    else -> fractionRaw.take(3).toLong()
                }
                lines += LyricLine(timeMs = minutes * 60_000 + seconds * 1_000 + millis, text = content)
            }
        }
        return lines.sortedBy { it.timeMs }
    }

    /** 按 BOM / 编码标记解码。ID3 的编码字段：0=ISO-8859-1, 1=UTF-16+BOM, 2=UTF-16BE, 3=UTF-8。 */
    private fun decodeText(
        data: ByteArray,
        start: Int,
        encoding: Int,
        length: Int = data.size - start,
    ): String {
        if (start >= data.size) return ""
        val end = (start + length).coerceAtMost(data.size)
        val bytes = data.copyOfRange(start, end)
        return when (encoding) {
            0 -> String(bytes, Charsets.ISO_8859_1)
            1 -> decodeUtf16WithBom(bytes)
            2 -> String(bytes, Charsets.UTF_16BE)
            else -> String(bytes, Charsets.UTF_8)
        }
    }

    private fun decodeUtf16WithBom(bytes: ByteArray): String {
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            }
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
        }
        return String(bytes, Charsets.UTF_16LE)
    }

    /** ID3v2.4 的长度是 syncsafe（每字节最高位不用）。 */
    private fun syncSafe(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0x7F) shl 21) or
            ((data[offset + 1].toInt() and 0x7F) shl 14) or
            ((data[offset + 2].toInt() and 0x7F) shl 7) or
            (data[offset + 3].toInt() and 0x7F)

    private fun readInt(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 24) or
            ((data[offset + 1].toInt() and 0xFF) shl 16) or
            ((data[offset + 2].toInt() and 0xFF) shl 8) or
            (data[offset + 3].toInt() and 0xFF)
}
