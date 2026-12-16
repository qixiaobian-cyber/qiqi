package com.qiqi.agent.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Id3LyricsTest {

    /** 拼一个最小的 ID3v2.3 标签，只放指定帧。 */
    private fun buildTag(vararg frames: Pair<String, ByteArray>): ByteArray {
        val body = frames.flatMap { (id, data) ->
            val header = ByteArray(10)
            id.forEachIndexed { i, c -> header[i] = c.code.toByte() }
            val size = data.size
            header[4] = (size shr 24).toByte()
            header[5] = (size shr 16).toByte()
            header[6] = (size shr 8).toByte()
            header[7] = size.toByte()
            header.toList() + data.toList()
        }.toByteArray()

        val header = ByteArray(10)
        header[0] = 'I'.code.toByte()
        header[1] = 'D'.code.toByte()
        header[2] = '3'.code.toByte()
        header[3] = 3
        header[4] = 0
        header[5] = 0
        header[6] = ((body.size shr 21) and 0x7F).toByte()
        header[7] = ((body.size shr 14) and 0x7F).toByte()
        header[8] = ((body.size shr 7) and 0x7F).toByte()
        header[9] = (body.size and 0x7F).toByte()
        return header + body
    }

    /** USLT 帧体：编码 + 语言 + 空描述 + 正文。 */
    private fun uslt(text: String, encoding: Int = 0): ByteArray {
        val content = when (encoding) {
            0 -> text.toByteArray(Charsets.ISO_8859_1)
            3 -> text.toByteArray(Charsets.UTF_8)
            else -> byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)
        }
        return byteArrayOf(encoding.toByte()) + "chi".toByteArray() + byteArrayOf(0) + content
    }

    /** SYLT 帧体：编码 + 语言 + 时间格式(2=ms) + 内容类型 + 空描述 + 若干条目。 */
    private fun sylt(entries: List<Pair<Long, String>>, encoding: Int = 3): ByteArray {
        val out = mutableListOf<Byte>()
        out += encoding.toByte()
        out += "chi".toByteArray().toList()
        out += 2.toByte()
        out += 1.toByte()
        out += 0.toByte()
        entries.forEach { (time, text) ->
            out += text.toByteArray(Charsets.UTF_8).toList()
            out += 0.toByte()
            out += ((time shr 24) and 0xFF).toByte()
            out += ((time shr 16) and 0xFF).toByte()
            out += ((time shr 8) and 0xFF).toByte()
            out += (time and 0xFF).toByte()
        }
        return out.toByteArray()
    }

    /** APIC 帧体：编码 + MIME(NUL) + 类型(1) + 描述(NUL) + 图片数据。 */
    private fun apic(image: ByteArray, mime: String = "image/jpeg", encoding: Int = 0): ByteArray =
        byteArrayOf(encoding.toByte()) +
            mime.toByteArray() +
            byteArrayOf(0, 3) +
            byteArrayOf(0) +
            image

    private fun file(bytes: ByteArray): File {
        val f = File.createTempFile("id3", ".mp3")
        f.writeBytes(bytes)
        f.deleteOnExit()
        return f
    }

    @Test
    fun `读取 USLT 纯文本歌词`() {
        // 编码 0 是 ISO-8859-1，存不了中文；中文歌词要用 UTF-8（编码 3）
        val f = file(buildTag("USLT" to uslt("第一行\n第二行", encoding = 3)))
        val result = Id3Lyrics.read(f)
        assertEquals("第一行\n第二行", result.plain)
        assertTrue(result.hasAny)
    }

    @Test
    fun `读取 SYLT 带时间轴歌词`() {
        val f = file(
            buildTag(
                "SYLT" to sylt(listOf(0L to "开始", 5_000L to "五秒后", 12_300L to "十二秒")),
            ),
        )
        val result = Id3Lyrics.read(f)
        assertEquals(3, result.synced.size)
        assertEquals("开始", result.synced[0].text)
        assertEquals(5_000L, result.synced[1].timeMs)
        assertEquals(12_300L, result.synced[2].timeMs)
    }

    @Test
    fun `USLT 里的 LRC 时间轴会被解析`() {
        val lrc = "[00:00.00]第一句\n[00:12.50]第二句\n[01:05.00]第三句"
        val f = file(buildTag("USLT" to uslt(lrc, encoding = 3)))
        val result = Id3Lyrics.read(f)
        assertEquals(3, result.synced.size)
        assertEquals(0L, result.synced[0].timeMs)
        assertEquals(12_500L, result.synced[1].timeMs)
        assertEquals(65_000L, result.synced[2].timeMs)
        assertEquals("第二句", result.synced[1].text)
    }

    @Test
    fun `读取 APIC 封面`() {
        val image = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 4)
        val f = file(buildTag("APIC" to apic(image)))
        val cover = Id3Lyrics.read(f).cover
        assertTrue(image.contentEquals(cover))
    }

    @Test
    fun `没有封面时返回空数组`() {
        val f = file(buildTag("USLT" to uslt("词", encoding = 3)))
        assertEquals(0, Id3Lyrics.read(f).cover.size)
    }

    @Test
    fun `封面与歌词可以共存`() {
        val image = byteArrayOf(1, 2, 3)
        val f = file(
            buildTag(
                "APIC" to apic(image),
                "USLT" to uslt("[00:01.00]一句", encoding = 3),
            ),
        )
        val result = Id3Lyrics.read(f)
        assertTrue(image.contentEquals(result.cover))
        assertEquals(1, result.synced.size)
    }

    @Test
    fun `没有 ID3 标签时返回空`() {
        val f = file(byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x10, 0x00))
        val result = Id3Lyrics.read(f)
        assertTrue(!result.hasAny)
    }

    @Test
    fun `ISO-8859-1 编码的歌词也能读`() {
        val f = file(buildTag("USLT" to uslt("plain ascii lyric")))
        assertEquals("plain ascii lyric", Id3Lyrics.read(f).plain)
    }

    @Test
    fun `文件不存在时返回空而不是崩溃`() {
        val result = Id3Lyrics.read(File("/nonexistent/x.mp3"))
        assertTrue(!result.hasAny)
    }

    @Test
    fun `LRC 支持多时间标签同一行`() {
        val lines = Id3Lyrics.parseLrc("[00:10.00][00:40.00]重复的一句")
        assertEquals(2, lines.size)
        assertEquals(10_000L, lines[0].timeMs)
        assertEquals(40_000L, lines[1].timeMs)
        assertEquals("重复的一句", lines[0].text)
    }

    @Test
    fun `LRC 忽略元信息行`() {
        val lines = Id3Lyrics.parseLrc("[ar:歌手]\n[ti:标题]\n[00:01.00]正文")
        assertEquals(1, lines.size)
        assertEquals("正文", lines[0].text)
    }

    @Test
    fun `LRC 结果按时间排序`() {
        val lines = Id3Lyrics.parseLrc("[00:20.00]后\n[00:05.00]前")
        assertEquals("前", lines[0].text)
        assertEquals("后", lines[1].text)
    }

    @Test
    fun `当前歌词索引随播放位置推进`() {
        val lyrics = listOf(
            LyricLine(0, "a"),
            LyricLine(5_000, "b"),
            LyricLine(10_000, "c"),
        )
        fun indexAt(pos: Int) = AudioPlaybackState(
            lyrics = lyrics,
            positionMs = pos,
            durationMs = 20_000,
        ).currentLyricIndex

        assertEquals(0, indexAt(0))
        assertEquals(0, indexAt(4_999))
        assertEquals(1, indexAt(5_000))
        assertEquals(2, indexAt(15_000))
    }

    @Test
    fun `没有时间轴时索引为负`() {
        val state = AudioPlaybackState(plainLyrics = "只有文本", positionMs = 3_000)
        assertEquals(-1, state.currentLyricIndex)
        assertTrue(state.hasLyrics)
    }
}
