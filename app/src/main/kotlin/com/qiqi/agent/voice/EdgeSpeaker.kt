package com.qiqi.agent.voice

import android.content.Context
import android.media.MediaPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Edge 在线朗读。
 *
 * 比系统 TTS 好在一个地方：音色是神经语音，中文听起来不像机器，
 * 而且不用用户自己去装语音包。代价是需要联网。
 *
 * 合成一次把整段音频收齐再播，而不是边收边播——回复通常只有几百字，
 * 一次性拿到再播实现简单、断流风险低，用户感知不到延迟。
 */
class EdgeSpeaker(context: Context) {

    private val appContext = context.applicationContext
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private var player: MediaPlayer? = null
    private var socket: WebSocket? = null
    private val tempFiles = mutableListOf<File>()

    /** 最近一次失败的原因，供界面展示。 */
    @Volatile
    var error: String? = null
        private set

    /**
     * 合成并播放。返回 false 表示没念成（网络或服务端问题），
     * 调用方可以据此回退到系统 TTS。
     */
    suspend fun speak(
        text: String,
        voice: String,
        rate: Float,
        pitch: Float,
        onDone: () -> Unit,
    ): Boolean {
        val spoken = VoiceText.prepare(text)
        if (spoken.isBlank()) {
            onDone()
            return true
        }

        // 分块各自是一个完整 MP3 流，直接拼接会让部分播放器只认第一段，
        // 所以分块合成、按顺序播放，而不是拼成一个文件。
        val pieces = VoiceText.chunk(spoken, max = 1200)
        val files = mutableListOf<File>()
        for (piece in pieces) {
            val bytes = synthesizeOne(piece, voice, rate, pitch) ?: return false
            val file = File(appContext.cacheDir, "edge_tts_${UUID.randomUUID()}.mp3")
            withContext(Dispatchers.IO) { file.writeBytes(bytes) }
            tempFiles += file
            files += file
        }
        if (files.isEmpty()) return false

        withContext(Dispatchers.Main) { playQueue(files, 0, onDone) }
        return true
    }

    /**
     * 合成到文件，不播放。语音条用。
     *
     * 分段合成的每个片段都是独立 MP3 流，直接拼接会让部分播放器只认第一段，
     * 所以多段时只取第一段并返回 false——语音条本来就不适合长文本，
     * 让调用方提示缩短，好过给一个播放到一半就断的文件。
     */
    suspend fun synthesizeToFile(
        text: String,
        voice: String,
        rate: Float,
        pitch: Float,
        target: File,
    ): Boolean {
        val spoken = VoiceText.prepare(text)
        if (spoken.isBlank()) return false
        if (VoiceText.chunk(spoken, max = 1200).size > 1) {
            error = "语音条过长，请控制在 1200 字以内"
            return false
        }

        val bytes = synthesizeOne(spoken, voice, rate, pitch) ?: return false
        withContext(Dispatchers.IO) { target.writeBytes(bytes) }
        return true
    }

    private suspend fun synthesizeOne(
        text: String,
        voice: String,
        rate: Float,
        pitch: Float,
    ): ByteArray? {
        val connectionId = UUID.randomUUID().toString().replace("-", "")
        val gec = EdgeProtocol.secMsGec(System.currentTimeMillis() / 1000)
        val url = EdgeProtocol.buildUrl(connectionId, gec)

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", EdgeProtocol.USER_AGENT)
            .header("Origin", "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold")
            .header("Pragma", "no-cache")
            .header("Cache-Control", "no-cache")
            .build()

        return withTimeoutOrNull(30_000) {
            suspendCancellableCoroutine { cont ->
                val audio = java.io.ByteArrayOutputStream()
                var settled = false

                fun finish(result: ByteArray?) {
                    if (settled) return
                    settled = true
                    socket?.close(1000, null)
                    socket = null
                    if (result == null) error = error ?: "Edge 朗读没有返回音频"
                    cont.resume(result)
                }

                val listener = object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        socket = webSocket
                        webSocket.send(EdgeProtocol.configFrame())
                        webSocket.send(
                            EdgeProtocol.ssmlFrame(
                                requestId = UUID.randomUUID().toString().replace("-", ""),
                                text = text,
                                voice = voice,
                                rate = rate,
                                pitch = pitch,
                            ),
                        )
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val (headers, _) = EdgeProtocol.parseTextFrame(text)
                        if (headers["Path"] == "turn.end") finish(audio.toByteArray())
                    }

                    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                        val (headers, data) = EdgeProtocol.parseBinaryFrame(bytes.toByteArray())
                        if (headers["Path"] == "audio" && data.isNotEmpty()) audio.write(data)
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        error = when (val code = response?.code) {
                            401, 403 -> "Edge 朗读鉴权失败（$code），服务端可能改了协议"
                            429 -> "请求太频繁，稍后再试"
                            null -> "连不上 Edge 朗读服务：${t.message ?: "网络异常"}"
                            else -> "Edge 朗读服务返回 $code"
                        }
                        finish(null)
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        finish(audio.toByteArray().takeIf { it.isNotEmpty() })
                    }
                }

                socket = client.newWebSocket(request, listener)
                cont.invokeOnCancellation {
                    socket?.cancel()
                    socket = null
                }
            }
        } ?: run {
            error = "Edge 朗读超时"
            socket?.cancel()
            socket = null
            null
        }
    }

    private fun playQueue(files: List<File>, index: Int, onDone: () -> Unit) {
        if (index >= files.size) {
            onDone()
            clearTemp()
            return
        }
        val mp = MediaPlayer()
        player = mp
        try {
            mp.setDataSource(files[index].absolutePath)
            mp.setOnCompletionListener {
                mp.release()
                if (player === mp) player = null
                playQueue(files, index + 1, onDone)
            }
            mp.setOnErrorListener { _, what, extra ->
                error = "播放失败（$what/$extra）"
                mp.release()
                if (player === mp) player = null
                onDone()
                clearTemp()
                true
            }
            mp.prepare()
            mp.start()
        } catch (e: Exception) {
            error = "播放失败：${e.message}"
            mp.release()
            if (player === mp) player = null
            onDone()
            clearTemp()
        }
    }

    fun stop() {
        player?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        player = null
        clearTemp()
    }

    private fun clearTemp() {
        tempFiles.forEach { runCatching { it.delete() } }
        tempFiles.clear()
    }

    fun release() {
        stop()
        socket?.cancel()
        socket = null
        client.dispatcher.executorService.shutdown()
    }
}
