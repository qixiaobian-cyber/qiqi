package com.qiqi.agent.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class VoiceTranscriptTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `文字稿与音频同目录同名`() {
        val audio = File(temp.root, "voice_abc.mp3")
        val txt = VoiceTranscript.fileFor(audio)
        assertEquals(temp.root, txt.parentFile)
        assertEquals("voice_abc.txt", txt.name)
    }

    @Test
    fun `写入后能读回`() {
        val audio = File(temp.root, "voice_abc.mp3").apply { writeBytes(byteArrayOf(0)) }
        VoiceTranscript.write(audio, "今天天气不错")
        assertEquals("今天天气不错", VoiceTranscript.read(audio))
    }

    @Test
    fun `没有文字稿时返回 null`() {
        val audio = File(temp.root, "voice_none.mp3").apply { writeBytes(byteArrayOf(0)) }
        assertNull(VoiceTranscript.read(audio))
    }

    @Test
    fun `空白文字稿返回 null`() {
        val audio = File(temp.root, "voice_blank.mp3").apply { writeBytes(byteArrayOf(0)) }
        VoiceTranscript.write(audio, "   \n  ")
        assertNull(VoiceTranscript.read(audio))
    }

    @Test
    fun `文字稿写入失败不影响音频`() {
        // 音频文件所在目录不存在时写 txt 会抛，但不应传播出去
        val audio = File(temp.root, "no_such_dir/voice.mp3")
        VoiceTranscript.write(audio, "内容")
        assertTrue(!audio.exists())
    }
}
