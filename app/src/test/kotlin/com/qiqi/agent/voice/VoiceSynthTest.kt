package com.qiqi.agent.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceSynthTest {

    @Test
    fun `系统朗读模式生成语音条时回退 Edge`() {
        assertEquals(VoiceEngine.EDGE, synthesisEngine(VoiceEngine.SYSTEM))
        assertEquals(VoiceEngine.OPENAI, synthesisEngine(VoiceEngine.OPENAI))
        assertEquals(VoiceEngine.EDGE, synthesisEngine(VoiceEngine.EDGE))
    }
}
