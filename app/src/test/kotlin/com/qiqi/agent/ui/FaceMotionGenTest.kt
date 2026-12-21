package com.qiqi.agent.ui

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceMotionGenTest {

    @Test
    fun `wan27 用 media 数组与 720P`() {
        val body = FaceMotionGen.buildBody("wan2.7-i2v", "oss://a/frame.png", "hi")
        val parameters = body.obj("parameters")
        assertEquals("720P", parameters.str("resolution"))
        val media = body.obj("input").arr("media")
        val first = media.jsonArray[0].jsonObject
        assertEquals("first_frame", first.str("type"))
        assertEquals("oss://a/frame.png", first.str("url"))
        assertFalse(body.obj("input").containsKey("img_url"))
        assertEquals("4", parameters.str("duration"))
    }

    @Test
    fun `wan22 用 img_url 与 480P 且不传时长`() {
        val body = FaceMotionGen.buildBody("wan2.2-i2v-plus", "oss://a/frame.png", "hi")
        assertEquals("480P", body.obj("parameters").str("resolution"))
        assertEquals("oss://a/frame.png", body.obj("input").str("img_url"))
        assertFalse(body.obj("parameters").containsKey("duration"))
    }

    @Test
    fun `wan25 时长只取 5 或 10`() {
        assertEquals(5, FaceMotionGen.durationFor("wan2.5-i2v", 4))
        assertEquals(5, FaceMotionGen.durationFor("wan2.5-i2v", 7))
        assertEquals(10, FaceMotionGen.durationFor("wan2.5-i2v", 8))
        assertNull(FaceMotionGen.durationFor("wan2.2-i2v-plus", 4))
        assertEquals(4, FaceMotionGen.durationFor("wan2.7-i2v", 4))
    }

    @Test
    fun `t2v 模型自动换成 i2v 兄弟`() {
        assertEquals("wan2.5-i2v", FaceMotionGen.videoModelFor("wan2.5-t2v"))
        assertEquals("wan2.7-i2v", FaceMotionGen.videoModelFor("wan2.7-t2v"))
        assertEquals("wan2.7-i2v", FaceMotionGen.videoModelFor("wan2.7-t2v-2026-06-12"))
        assertEquals("wan2.2-i2v-plus", FaceMotionGen.videoModelFor("wan2.2-t2v-plus"))
        assertEquals("custom-video", FaceMotionGen.videoModelFor("custom-video"))
    }

    @Test
    fun `非 DashScope 供应商不走这条视频链路`() {
        assertTrue(FaceMotionGen.supports(profile("https://dashscope.aliyuncs.com/compatible-mode/v1")))
        assertFalse(FaceMotionGen.supports(profile("https://api.openai.com/v1")))
    }

    private fun profile(baseUrl: String) = com.qiqi.agent.provider.ProviderProfile(
        name = "test",
        baseUrl = baseUrl,
        apiKey = "k",
    )

    private fun JsonObject.obj(key: String) = getValue(key).jsonObject

    private fun JsonObject.arr(key: String) = getValue(key)

    private fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content
}
