package com.qiqi.agent.voice

import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Edge「大声朗读」的协议细节。
 *
 * 微软这套服务不需要 API Key，用的是 Edge 内置的固定 client token；
 * 但 2026 年起要求带 Sec-MS-GEC 令牌，且合成域名从 speech.platform.bing.com
 * 迁到了 api.msedgeservices.com（旧域名直接 403）。这里的常量与算法
 * 对齐 edge-tts 7.3.x。
 *
 * 全部做成纯函数，便于在没有网络和 Android 的环境里单测。
 */
object EdgeProtocol {

    const val TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"

    /** 必须与令牌算法匹配：v1 令牌配 `1-`，v2 令牌配 `2-`，错配会被 403。 */
    const val GEC_VERSION = "1-143.0.3650.75"

    const val WS_URL = "wss://api.msedgeservices.com/tts/cognitiveservices/websocket/v1"

    /** 输出格式固定 48kbps CBR 单声道 MP3，Android 的 MediaPlayer 直接能放。 */
    const val OUTPUT_FORMAT = "audio-24khz-48kbitrate-mono-mp3"

    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36 Edg/143.0.0.0"

    private const val WIN_EPOCH_SECONDS = 11_644_473_600L

    /**
     * Sec-MS-GEC 令牌：把时间换算成 Windows 文件时间、截到 5 分钟整，
     * 拼上固定 token 后取 SHA-256 大写十六进制。
     *
     * 5 分钟取整是服务端要求，且它同时也兜住了客户端时钟的轻微偏差。
     */
    fun secMsGec(unixSeconds: Long, token: String = TOKEN): String {
        var ticks = unixSeconds + WIN_EPOCH_SECONDS
        ticks -= ticks % 300
        val raw = "${ticks * 10_000_000}$token"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.US_ASCII))
        return digest.joinToString("") { "%02X".format(it) }
    }

    fun buildUrl(
        connectionId: String,
        gec: String,
        token: String = TOKEN,
        version: String = GEC_VERSION,
    ): String = "$WS_URL?Ocp-Apim-Subscription-Key=$token" +
        "&Sec-MS-GEC=$gec" +
        "&Sec-MS-GEC-Version=$version" +
        "&ConnectionId=$connectionId"

    /** Edge 要求的时间戳格式，末尾那个多出来的 Z 是它自己的历史 bug，照抄才被接受。 */
    fun timestamp(nowMillis: Long = System.currentTimeMillis()): String {
        val fmt = DateTimeFormatter.ofPattern(
            "EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'",
            Locale.US,
        )
        return fmt.format(Instant.ofEpochMilli(nowMillis).atZone(ZoneOffset.UTC))
    }

    /** 第一条消息：告诉服务端要什么格式的音频。 */
    fun configFrame(nowMillis: Long = System.currentTimeMillis()): String =
        "X-Timestamp:${timestamp(nowMillis)}\r\n" +
            "Content-Type:application/json; charset=utf-8\r\n" +
            "Path:speech.config\r\n\r\n" +
            """{"context":{"synthesis":{"audio":{"metadataoptions":""" +
            """{"sentenceBoundaryEnabled":"false","wordBoundaryEnabled":"false"},""" +
            """"outputFormat":"$OUTPUT_FORMAT"}}}}""" +
            "\r\n"

    /** 第二条消息：SSML。语速与音调按 Edge 的百分比/赫兹写法换算。 */
    fun ssmlFrame(
        requestId: String,
        text: String,
        voice: String,
        rate: Float = 1.0f,
        pitch: Float = 1.0f,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        val ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='en-US'>" +
            "<voice name='${escapeXml(voice)}'>" +
            "<prosody pitch='${percentToHz(pitch)}' rate='${percent(rate)}' volume='+0%'>" +
            escapeXml(text) +
            "</prosody></voice></speak>"
        return "X-RequestId:$requestId\r\n" +
            "Content-Type:application/ssml+xml\r\n" +
            "X-Timestamp:${timestamp(nowMillis)}Z\r\n" +
            "Path:ssml\r\n\r\n" +
            ssml
    }

    /** 倍数转 Edge 的百分比写法，1.0 → `+0%`。 */
    fun percent(multiplier: Float): String {
        val pct = ((multiplier - 1f) * 100f).toInt()
        return if (pct >= 0) "+$pct%" else "$pct%"
    }

    /**
     * 音调。Edge 的 pitch 用相对基准的赫兹偏移，不是百分比；
     * 这里按 1.0 为基准做线性换算，0.5 低一个八度左右。
     */
    fun percentToHz(multiplier: Float): String {
        val hz = ((multiplier - 1f) * 50f).toInt()
        return if (hz >= 0) "+${hz}Hz" else "${hz}Hz"
    }

    fun escapeXml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    /** 文本帧：`headers\r\n\r\nbody`，按空行切开。 */
    fun parseTextFrame(frame: String): Pair<Map<String, String>, String> {
        val idx = frame.indexOf("\r\n\r\n")
        if (idx < 0) return emptyMap<String, String>() to frame
        return parseHeaders(frame.substring(0, idx)) to frame.substring(idx + 4)
    }

    /**
     * 二进制帧：前两字节是大端头长度，头本身以 `\r\n` 结尾，
     * 然后还多一个 `\r\n`，音频数据从 `len + 2` 开始。
     */
    fun parseBinaryFrame(frame: ByteArray): Pair<Map<String, String>, ByteArray> {
        if (frame.size < 2) return emptyMap<String, String>() to ByteArray(0)
        val headerLength = ((frame[0].toInt() and 0xFF) shl 8) or (frame[1].toInt() and 0xFF)
        if (headerLength + 2 > frame.size) return emptyMap<String, String>() to ByteArray(0)
        val headerText = String(frame, 2, headerLength, Charsets.UTF_8)
        val data = frame.copyOfRange(headerLength + 2, frame.size)
        return parseHeaders(headerText) to data
    }

    private fun parseHeaders(text: String): Map<String, String> =
        text.split("\r\n")
            .mapNotNull { line ->
                val colon = line.indexOf(':')
                if (colon <= 0) null else line.substring(0, colon).trim() to line.substring(colon + 1).trim()
            }
            .toMap()

    /** 内置音色。语音列表接口在部分网络下连不通，所以不依赖它。 */
    val VOICES: List<EdgeVoice> = listOf(
        EdgeVoice("zh-CN-XiaoxiaoNeural", "晓晓", "女声，通用"),
        EdgeVoice("zh-CN-XiaoyiNeural", "晓伊", "女声，轻快"),
        EdgeVoice("zh-CN-YunxiNeural", "云希", "男声，通用"),
        EdgeVoice("zh-CN-YunjianNeural", "云健", "男声，浑厚"),
        EdgeVoice("zh-CN-YunyangNeural", "云扬", "男声，播音"),
        EdgeVoice("zh-CN-liaoning-XiaobeiNeural", "晓北", "女声，东北话"),
        EdgeVoice("zh-CN-shaanxi-XiaoniNeural", "晓妮", "女声，陕西话"),
        EdgeVoice("zh-HK-HiuMaanNeural", "曉曼", "粤语女声"),
        EdgeVoice("zh-TW-HsiaoChenNeural", "曉臻", "台湾女声"),
    )

    val DEFAULT_VOICE = "zh-CN-XiaoxiaoNeural"
}

data class EdgeVoice(val id: String, val label: String, val hint: String)
