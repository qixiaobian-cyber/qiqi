package com.qiqi.agent.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceReplyIntentTest {

    @Test
    fun `明确想听声音时识别`() {
        assertTrue(requestsVoiceReply("想听姐姐叫我宝宝"))
        assertTrue(requestsVoiceReply("发条语音给我"))
        assertTrue(requestsVoiceReply("念给我听，我想听到你的声音"))
        assertTrue(requestsVoiceReply("用语音回复我"))
    }

    @Test
    fun `普通聊天与听歌不会误触发`() {
        assertFalse(requestsVoiceReply("帮我查一下今天天气"))
        assertFalse(requestsVoiceReply("来首歌"))
        assertFalse(requestsVoiceReply(""))
    }

    @Test
    fun `语音脚本去掉动作旁白`() {
        assertEquals(
            "宝宝，我在呢",
            voiceScriptFromReply("（顿了顿）宝宝，我在呢").trim(),
        )
    }

    @Test
    fun `去掉旁白后没有文字时退回原文`() {
        assertEquals("（全在动作里）", voiceScriptFromReply("（全在动作里）"))
    }
}
