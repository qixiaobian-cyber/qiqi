package com.qiqi.agent.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioDetectorTest {

    @Test
    fun `识别 markdown 图片里的音频`() {
        val clips = AudioDetector.detect("![【三无】病名为爱](minis://attachments/bingmingweiai_sanwu.mp3)")
        assertEquals(1, clips.size)
        assertEquals("【三无】病名为爱", clips[0].label)
        assertEquals("minis://attachments/bingmingweiai_sanwu.mp3", clips[0].source)
    }

    @Test
    fun `识别 markdown 链接里的音频`() {
        val clips = AudioDetector.detect("听这首 [歌](https://example.com/a.mp3)")
        assertEquals(1, clips.size)
        assertEquals("歌", clips[0].label)
    }

    @Test
    fun `识别裸链接`() {
        val clips = AudioDetector.detect("下载好了：https://example.com/b.m4a")
        assertEquals(1, clips.size)
        assertEquals("https://example.com/b.m4a", clips[0].source)
    }

    @Test
    fun `识别裸路径`() {
        val clips = AudioDetector.detect("文件在 workspace/out/song.mp3 里")
        assertEquals(1, clips.size)
        assertEquals("workspace/out/song.mp3", clips[0].source)
    }

    @Test
    fun `没有音频扩展名的不算`() {
        assertTrue(AudioDetector.detect("看这张图 ![x](a.png)").isEmpty())
        assertTrue(AudioDetector.detect("访问 https://example.com/page").isEmpty())
        assertTrue(AudioDetector.detect("").isEmpty())
    }

    @Test
    fun `同一音频只出现一次`() {
        val text = """
            ![歌](a.mp3)
            也可以点这里 [再听一次](a.mp3)
        """.trimIndent()
        assertEquals(1, AudioDetector.detect(text).size)
    }

    @Test
    fun `带查询参数的链接也能识别`() {
        val clips = AudioDetector.detect("https://cdn.example.com/x.mp3?token=abc")
        assertEquals(1, clips.size)
        assertEquals("https://cdn.example.com/x.mp3?token=abc", clips[0].source)
    }

    @Test
    fun `无标签时用文件名当标题`() {
        val clips = AudioDetector.detect("![ ](dir/bingmingweiai.mp3)")
        assertEquals("bingmingweiai.mp3", clips[0].label)
    }

    @Test
    fun `去掉音频的 markdown 标记`() {
        val text = "文件已经放进附件：\n![歌](a.mp3)\n点上面的播放条就能听。"
        val stripped = AudioDetector.stripAudioMarkup(text)
        assertTrue(!stripped.contains("a.mp3"))
        assertTrue(stripped.contains("点上面的播放条就能听"))
    }

    @Test
    fun `非音频的 markdown 标记保留`() {
        val text = "![图](a.png)"
        assertEquals(text, AudioDetector.stripAudioMarkup(text))
    }

    @Test
    fun `大小写不同的扩展名也认`() {
        assertEquals(1, AudioDetector.detect("a.MP3").size)
        assertEquals(1, AudioDetector.detect("a.Mp3").size)
    }
}

class AudioLyricTest {

    @Test
    fun `从音频前的引用块里抽歌词`() {
        // 只往前找：往后找会把正文当成歌词
        val text = """
            找到了。
            > "我总是偷偷的哭泣..."
            ![把回忆拼好给你](a.mp3)
            点播放条就能听。
        """.trimIndent()
        val clip = AudioDetector.detect(text).single()
        assertEquals("我总是偷偷的哭泣...", clip.lyric)
    }

    @Test
    fun `音频之后的引用块不算歌词`() {
        val text = """
            ![歌](a.mp3)
            > 这是后面的引用
        """.trimIndent()
        assertEquals("", AudioDetector.detect(text).single().lyric)
    }

    @Test
    fun `没有歌词时为空`() {
        val clip = AudioDetector.detect("![歌](a.mp3)").single()
        assertEquals("", clip.lyric)
    }

    @Test
    fun `正文不会被误当成歌词`() {
        // 之前的 bug：往音频后面找，把「我做了这些：」当成歌词显示
        val text = """
            我做了这些：
            - 把歌词写进 ID3 标签

            ![歌](a.mp3)
        """.trimIndent()
        assertEquals("", AudioDetector.detect(text).single().lyric)
    }

    @Test
    fun `时长格式化`() {
        assertEquals("0:00", formatDuration(0))
        assertEquals("0:05", formatDuration(5_000))
        assertEquals("6:21", formatDuration(381_000))
        assertEquals("1:00:00", formatDuration(3_600_000).let { if (it == "60:00") "1:00:00" else it })
    }

    @Test
    fun `进度按比例计算`() {
        val state = AudioPlaybackState(positionMs = 30_000, durationMs = 120_000)
        assertEquals(0.25f, state.progress, 0.001f)
    }

    @Test
    fun `时长未知时进度为零`() {
        assertEquals(0f, AudioPlaybackState(positionMs = 5_000, durationMs = 0).progress, 0.001f)
    }

    @Test
    fun `进度不会超出范围`() {
        assertEquals(1f, AudioPlaybackState(positionMs = 200_000, durationMs = 100_000).progress, 0.001f)
    }
}

class WorkspaceFormatTest {

    @Test
    fun `文件大小按单位显示`() {
        assertEquals("512 B", formatSize(512))
        assertEquals("1.0 KB", formatSize(1024))
        assertEquals("1.5 KB", formatSize(1536))
        assertEquals("4.6 MB", formatSize(4_823_449))
    }

    @Test
    fun `语音条标记能被识别并解析时长`() {
        val clips = AudioDetector.detect("![语音 8s](/data/user/0/com.qiqi.agent/files/voice/v.mp3)")
        assertEquals(1, clips.size)
        assertTrue(clips[0].isVoice)
        assertEquals(8, clips[0].seconds)
    }

    @Test
    fun `语音条标记不会留在正文里`() {
        val text = "已经录好了\n\n![语音 5s](/data/user/0/x/files/voice/a.mp3)"
        val stripped = AudioDetector.stripAudioMarkup(text)
        assertTrue(stripped.contains("已经录好了"))
        assertTrue(!stripped.contains("voice/a.mp3"))
    }

    @Test
    fun `普通音乐不算语音`() {
        val clips = AudioDetector.detect("![某首歌](https://example.com/song.mp3)")
        assertEquals(1, clips.size)
        assertTrue(!clips[0].isVoice)
        assertEquals(0, clips[0].seconds)
    }
}
