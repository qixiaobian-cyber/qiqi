package com.qiqi.agent.ui

import android.content.Context
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/** 当前播放状态。全局唯一，不随列表滚动而消失。 */
data class AudioPlaybackState(
    val clip: AudioClip? = null,
    val playing: Boolean = false,
    val positionMs: Int = 0,
    val durationMs: Int = 0,
    val error: String? = null,
    /** 带时间轴的歌词，来自 mp3 的 SYLT 或 USLT 里的 LRC。 */
    val lyrics: List<LyricLine> = emptyList(),
    /** 没有时间轴时的纯文本歌词。 */
    val plainLyrics: String = "",
    /** mp3 里内嵌的封面图，没有则为空。 */
    val cover: ByteArray = ByteArray(0),
) {
    val progress: Float
        get() = if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

    val hasLyrics: Boolean get() = lyrics.isNotEmpty() || plainLyrics.isNotBlank()

    /** 当前应当高亮的那一行。没有时间轴时返回 -1。 */
    val currentLyricIndex: Int
        get() {
            if (lyrics.isEmpty()) return -1
            val index = lyrics.indexOfLast { it.timeMs <= positionMs }
            return if (index < 0) 0 else index
        }
}

/**
 * 音频播放器。整个应用共用一个实例。
 *
 * 之前播放器挂在 Compose 的 remember 上，列表一滚动、条目被回收，
 * DisposableEffect 就会 release 掉 MediaPlayer——表现就是「滑出屏幕就停」。
 * 播放必须活在界面之外，界面只订阅它的状态。
 */
object AudioPlayer {

    private var player: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var ticker: Runnable? = null

    private val _state = MutableStateFlow(AudioPlaybackState())
    val state: StateFlow<AudioPlaybackState> = _state.asStateFlow()

    /** 当前音频的真实路径，供播放页显示。 */
    @Volatile
    var currentPath: String? = null
        private set

    /** 解析音频地址：本地相对路径落到工作区与附件目录，http 直链原样返回。 */
    fun resolve(context: Context, source: String): String? {
        val cleaned = source.trim()
        if (cleaned.startsWith("http://") || cleaned.startsWith("https://")) return cleaned

        // 已经是一个存在的绝对路径（语音条合成在 filesDir/voice 下）
        if (cleaned.startsWith("/")) {
            val direct = File(cleaned)
            if (direct.isFile) return direct.absolutePath
        }

        val relative = cleaned
            .removePrefix("minis://")
            .removePrefix("file://")
            .removePrefix("attachments/")
            .trimStart('/')

        val filesDir = context.applicationContext.filesDir
        val candidates = listOf(
            File(File(filesDir, "workspace"), relative),
            File(File(filesDir, "attachments"), relative),
            File(File(File(filesDir, "workspace"), "attachments"), relative),
            File(File(filesDir, "voice"), relative),
            File(relative),
        )
        return candidates.firstOrNull { it.isFile }?.absolutePath
    }

    /** 播放或暂停同一条音频；点了别的就切过去。 */
    fun toggle(context: Context, clip: AudioClip) {
        val current = _state.value
        if (current.clip?.source == clip.source && player != null) {
            if (current.playing) pause() else resume()
            return
        }
        play(context, clip)
    }

    fun play(context: Context, clip: AudioClip) {
        stopTicker()
        release()

        val path = resolve(context, clip.source)
        if (path == null) {
            _state.value = AudioPlaybackState(clip = clip, error = "找不到这个音频文件")
            return
        }
        currentPath = path

        val mp = MediaPlayer()
        runCatching {
            mp.setDataSource(path)
            mp.setOnCompletionListener {
                stopTicker()
                _state.update { it.copy(playing = false, positionMs = it.durationMs) }
            }
            mp.setOnErrorListener { _, what, _ ->
                stopTicker()
                _state.update { it.copy(playing = false, error = "播放失败（$what）") }
                true
            }
            mp.prepare()
            mp.start()
            player = mp

            // 歌词从 mp3 的 ID3 标签读，而不是从回复正文里猜。
            // 模型把歌词写进了 USLT/SYLT，这里直接取用。
            val lyrics = if (path.startsWith("http", ignoreCase = true)) {
                Id3Lyrics.Result()
            } else {
                Id3Lyrics.read(File(path))
            }

            _state.value = AudioPlaybackState(
                clip = clip,
                playing = true,
                positionMs = 0,
                durationMs = mp.duration.coerceAtLeast(0),
                lyrics = lyrics.synced,
                plainLyrics = lyrics.plain,
                cover = lyrics.cover,
            )
            startTicker()
        }.onFailure {
            runCatching { mp.release() }
            player = null
            _state.value = AudioPlaybackState(clip = clip, error = "播放失败：${it.message}")
        }
    }

    fun pause() {
        val mp = player ?: return
        runCatching { mp.pause() }
        stopTicker()
        _state.update {
            it.copy(playing = false, positionMs = runCatching { mp.currentPosition }.getOrDefault(it.positionMs))
        }
    }

    fun resume() {
        val mp = player ?: return
        runCatching { mp.start() }
        _state.update { it.copy(playing = true) }
        startTicker()
    }

    /** 拖动进度条。 */
    fun seekTo(fraction: Float) {
        val mp = player ?: return
        val duration = _state.value.durationMs
        if (duration <= 0) return
        val target = (duration * fraction.coerceIn(0f, 1f)).toInt()
        runCatching { mp.seekTo(target) }
        _state.update { it.copy(positionMs = target) }
    }

    fun stop() {
        stopTicker()
        release()
        currentPath = null
        _state.value = AudioPlaybackState()
    }

    fun clearError() = _state.update { it.copy(error = null) }

    private fun release() {
        player?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        player = null
    }

    private fun startTicker() {
        stopTicker()
        val runnable = object : Runnable {
            override fun run() {
                val mp = player ?: return
                val position = runCatching { mp.currentPosition }.getOrDefault(0)
                val duration = runCatching { mp.duration }.getOrDefault(0)
                _state.update {
                    it.copy(
                        positionMs = position,
                        durationMs = if (duration > 0) duration else it.durationMs,
                    )
                }
                handler.postDelayed(this, 300)
            }
        }
        ticker = runnable
        handler.post(runnable)
    }

    private fun stopTicker() {
        ticker?.let { handler.removeCallbacks(it) }
        ticker = null
    }
}

internal fun formatDuration(ms: Int): String {
    if (ms <= 0) return "0:00"
    val totalSeconds = ms / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
