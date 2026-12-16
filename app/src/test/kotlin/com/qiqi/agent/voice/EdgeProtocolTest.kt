package com.qiqi.agent.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeProtocolTest {

    @Test
    fun `令牌与官方实现一致`() {
        // 与 edge-tts 7.3.1 的 v1 算法在 2026-10-30 10:50 UTC 算出的结果对齐
        assertEquals(
            "5A81BAF1FA0361B09BF60C440677D917BB311A78A261DF8703E8F106133D4BEA",
            EdgeProtocol.secMsGec(1_793_357_400L),
        )
    }

    @Test
    fun `同一五分钟内令牌相同`() {
        val base = 1_793_357_400L
        assertEquals(EdgeProtocol.secMsGec(base), EdgeProtocol.secMsGec(base + 1))
        assertEquals(EdgeProtocol.secMsGec(base), EdgeProtocol.secMsGec(base + 299))
    }

    @Test
    fun `跨五分钟令牌变化`() {
        val base = 1_793_357_400L
        assertTrue(EdgeProtocol.secMsGec(base) != EdgeProtocol.secMsGec(base + 300))
    }

    @Test
    fun `令牌是六十四位大写十六进制`() {
        val gec = EdgeProtocol.secMsGec(1_793_357_400L)
        assertEquals(64, gec.length)
        assertTrue(gec.all { it in '0'..'9' || it in 'A'..'F' })
    }

    @Test
    fun `连接地址带齐四个参数`() {
        val url = EdgeProtocol.buildUrl("abc123", "GECVALUE")
        assertTrue(url.startsWith("wss://api.msedgeservices.com/tts/cognitiveservices/websocket/v1?"))
        assertTrue(url.contains("Ocp-Apim-Subscription-Key=${EdgeProtocol.TOKEN}"))
        assertTrue(url.contains("Sec-MS-GEC=GECVALUE"))
        assertTrue(url.contains("Sec-MS-GEC-Version=${EdgeProtocol.GEC_VERSION}"))
        assertTrue(url.contains("ConnectionId=abc123"))
    }

    @Test
    fun `语速换算成百分比`() {
        assertEquals("+0%", EdgeProtocol.percent(1.0f))
        assertEquals("+50%", EdgeProtocol.percent(1.5f))
        assertEquals("-50%", EdgeProtocol.percent(0.5f))
        assertEquals("+100%", EdgeProtocol.percent(2.0f))
    }

    @Test
    fun `音调换算成赫兹`() {
        assertEquals("+0Hz", EdgeProtocol.percentToHz(1.0f))
        assertEquals("+50Hz", EdgeProtocol.percentToHz(2.0f))
        assertEquals("-25Hz", EdgeProtocol.percentToHz(0.5f))
    }

    @Test
    fun `配置帧声明 mp3 输出`() {
        val frame = EdgeProtocol.configFrame(0)
        assertTrue(frame.startsWith("X-Timestamp:"))
        assertTrue(frame.contains("Path:speech.config\r\n\r\n"))
        assertTrue(frame.contains(EdgeProtocol.OUTPUT_FORMAT))
    }

    @Test
    fun `SSML 帧把文本与音色都带上`() {
        val frame = EdgeProtocol.ssmlFrame(
            requestId = "rid",
            text = "你好世界",
            voice = "zh-CN-XiaoxiaoNeural",
            rate = 1.5f,
            pitch = 1.0f,
            nowMillis = 0,
        )
        assertTrue(frame.contains("X-RequestId:rid"))
        assertTrue(frame.contains("Path:ssml\r\n\r\n"))
        assertTrue(frame.contains("<voice name='zh-CN-XiaoxiaoNeural'>"))
        assertTrue(frame.contains("rate='+50%'"))
        assertTrue(frame.contains("你好世界"))
    }

    @Test
    fun `SSML 里的特殊字符被转义`() {
        val frame = EdgeProtocol.ssmlFrame("rid", "a<b & c>d \"e\" 'f'", "v", nowMillis = 0)
        assertTrue(frame.contains("a&lt;b &amp; c&gt;d &quot;e&quot; &apos;f&apos;"))
        assertTrue(!frame.contains("a<b"))
    }

    @Test
    fun `解析文本帧的头与正文`() {
        val (headers, body) = EdgeProtocol.parseTextFrame(
            "X-RequestId:abc\r\nPath:turn.end\r\n\r\n{\"x\":1}",
        )
        assertEquals("abc", headers["X-RequestId"])
        assertEquals("turn.end", headers["Path"])
        assertEquals("{\"x\":1}", body)
    }

    @Test
    fun `解析二进制帧的音频数据`() {
        // 实测帧：头部长度包含最后一个头部行的 \r\n，音频紧跟在头部后面，没有额外分隔符
        val header = "X-RequestId:abc\r\nContent-Type:audio/mpeg\r\nPath:audio\r\n"
        val headerBytes = header.toByteArray()
        val audio = byteArrayOf(0xFF.toByte(), 0xF3.toByte(), 0x64, 0xC4.toByte())
        val frame = byteArrayOf(
            (headerBytes.size shr 8).toByte(),
            (headerBytes.size and 0xFF).toByte(),
        ) + headerBytes + audio

        val (headers, data) = EdgeProtocol.parseBinaryFrame(frame)
        assertEquals("audio", headers["Path"])
        assertEquals("audio/mpeg", headers["Content-Type"])
        assertTrue(audio.contentEquals(data))
    }

    @Test
    fun `二进制帧长度不足时不崩溃`() {
        val (headers, data) = EdgeProtocol.parseBinaryFrame(byteArrayOf(1))
        assertTrue(headers.isEmpty())
        assertTrue(data.isEmpty())
    }

    @Test
    fun `头长度超过帧长时不崩溃`() {
        val (headers, data) = EdgeProtocol.parseBinaryFrame(byteArrayOf(0x7F, 0x7F, 1, 2))
        assertTrue(headers.isEmpty())
        assertTrue(data.isEmpty())
    }

    @Test
    fun `内置音色都是中文且 id 唯一`() {
        assertTrue(EdgeProtocol.VOICES.size >= 5)
        assertEquals(
            EdgeProtocol.VOICES.size,
            EdgeProtocol.VOICES.map { it.id }.toSet().size,
        )
        assertTrue(EdgeProtocol.VOICES.all { it.id.startsWith("zh-") })
        assertTrue(EdgeProtocol.VOICES.any { it.id == EdgeProtocol.DEFAULT_VOICE })
    }
}
