package com.qiqi.agent.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceImageGenPromptTest {

    @Test
    fun `默认提示词聚焦头像而非全身`() {
        val prompt = faceCandidatePrompt("一位黑发少女，白色针织衫", "", 0, null)
        assertTrue(prompt.contains("profile-avatar portrait"))
        assertFalse(prompt.contains("Full-body portrait"))
        assertFalse(prompt.contains("whole figure visible"))
    }

    @Test
    fun `写实风格使用近景真人肖像措辞`() {
        val prompt = faceCandidatePrompt("黑发少女", FaceStyle.REALISTIC.phrase, 1, false)
        assertTrue(prompt.contains("Head-and-shoulders portrait with lifelike proportions"))
        assertFalse(prompt.contains("Full-body portrait"))
    }

    @Test
    fun `用户明确要求全身时使用全身构图`() {
        val prompt = faceCandidatePrompt("穿蓝衣的小兽，全身照", FaceStyle.MUSE.phrase, 2, true)
        assertTrue(prompt.contains("Full-body portrait, head to toe visible"))
    }

    @Test
    fun `不同候选只改变表情不篡改描述服装`() {
        val prompt = faceCandidatePrompt("红发，黑色外套", FaceStyle.PHOTO.phrase, 3, false)
        assertTrue(prompt.contains("Keep the described identity, hair, clothing, age, and details faithful"))
        assertTrue(prompt.contains("a thoughtful, relaxed expression"))
        assertFalse(prompt.contains("tiny outfit"))
    }
}
