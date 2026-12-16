package com.qiqi.agent.voice

import android.content.Context

/** 朗读引擎。 */
enum class VoiceEngine {
    /** 系统自带 TTS，离线可用，中文要系统装了语音包。 */
    SYSTEM,

    /** Edge 在线神经语音，音质明显更好，需要联网。 */
    EDGE,
}

/**
 * 语音播报的偏好。
 *
 * 只保留「自动朗读新回复」这一个开关：手动朗读每条消息由消息旁的按钮触发，
 * 不需要额外的总开关，否则关掉总开关后按钮就变成死键，用户会以为是坏了。
 */
data class VoiceSettings(
    val engine: VoiceEngine = VoiceEngine.SYSTEM,
    val autoSpeak: Boolean = false,
    val rate: Float = 1.0f,
    val pitch: Float = 1.0f,
    /** Edge 音色 id，仅 [VoiceEngine.EDGE] 下有意义。 */
    val edgeVoice: String = EdgeProtocol.DEFAULT_VOICE,
    /** Edge 失败时自动退回系统 TTS，避免没网就彻底没声音。 */
    val fallbackToSystem: Boolean = true,
) {
    companion object {
        const val MIN_RATE = 0.5f
        const val MAX_RATE = 2.0f
        const val MIN_PITCH = 0.5f
        const val MAX_PITCH = 2.0f
    }
}

class VoiceStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("qiqi_voice", Context.MODE_PRIVATE)

    fun load(): VoiceSettings = VoiceSettings(
        engine = runCatching {
            VoiceEngine.valueOf(prefs.getString(KEY_ENGINE, VoiceEngine.SYSTEM.name)!!)
        }.getOrElse { VoiceEngine.SYSTEM },
        autoSpeak = prefs.getBoolean(KEY_AUTO_SPEAK, false),
        rate = prefs.getFloat(KEY_RATE, 1.0f).coerceIn(VoiceSettings.MIN_RATE, VoiceSettings.MAX_RATE),
        pitch = prefs.getFloat(KEY_PITCH, 1.0f).coerceIn(VoiceSettings.MIN_PITCH, VoiceSettings.MAX_PITCH),
        edgeVoice = prefs.getString(KEY_EDGE_VOICE, EdgeProtocol.DEFAULT_VOICE)
            ?.takeIf { it.isNotBlank() } ?: EdgeProtocol.DEFAULT_VOICE,
        fallbackToSystem = prefs.getBoolean(KEY_FALLBACK, true),
    )

    fun save(settings: VoiceSettings) {
        prefs.edit()
            .putString(KEY_ENGINE, settings.engine.name)
            .putBoolean(KEY_AUTO_SPEAK, settings.autoSpeak)
            .putFloat(KEY_RATE, settings.rate)
            .putFloat(KEY_PITCH, settings.pitch)
            .putString(KEY_EDGE_VOICE, settings.edgeVoice)
            .putBoolean(KEY_FALLBACK, settings.fallbackToSystem)
            .apply()
    }

    private companion object {
        const val KEY_ENGINE = "engine"
        const val KEY_AUTO_SPEAK = "auto_speak"
        const val KEY_RATE = "rate"
        const val KEY_PITCH = "pitch"
        const val KEY_EDGE_VOICE = "edge_voice"
        const val KEY_FALLBACK = "fallback"
    }
}
