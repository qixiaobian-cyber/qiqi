package com.qiqi.agent.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 通用设置。
 *
 * 每一项都在运行时真正起作用：上下文条数决定送给模型的历史长度，
 * 步数与工具上限直接构造 [Budget]，其余开关控制交互行为。
 */
@Serializable
data class GeneralSettings(
    /** 送给模型的历史消息条数上限。越大越连贯，也越费 token。 */
    val contextMessages: Int = 40,

    /** 单轮对话最多几步（每次模型调用算一步）。 */
    val maxSteps: Int = 40,

    /** 单轮对话最多调用多少次工具。 */
    val maxToolCalls: Int = 120,

    /** 记忆引擎：分层记忆（对话 / Bot / 群）自动注入与检索，默认开。 */
    val memoryEngine: Boolean = true,

    /** 每轮结束后用快模型顺手抽取记忆。会多一次模型调用，默认关。 */
    val memoryAutoCapture: Boolean = false,

    /** 允许模型操作手机界面（无障碍）。关掉后系统提示里不再出现设备工具。 */
    val deviceControl: Boolean = true,

    /** 本轮上下文会超过模型窗口时先问我，而不是默默发出去让上游截断。 */
    val contextGuard: Boolean = true,

    /** 每天凌晨用快速模型复盘前一天的对话，沉淀人格与记忆。 */
    val dreamEnabled: Boolean = false,

    /** 生命总开关：关掉后所有角色的主动消息都停。 */
    val life: Boolean = true,

    /** 病娇模式总开关：关掉后所有角色都不能读使用时长、锁屏。 */
    val yandere: Boolean = true,

    /** 桌宠模式总开关：关掉后不会再出现悬浮球。 */
    val desktopPet: Boolean = true,
) {
    companion object {
        const val MIN_CONTEXT = 10
        const val MAX_CONTEXT = 200
        const val MIN_STEPS = 5
        const val MAX_STEPS = 100
        const val MIN_TOOL_CALLS = 10
        const val MAX_TOOL_CALLS = 500
    }
}

class GeneralStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("qiqi_general", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(): GeneralSettings {
        val raw = prefs.getString(KEY, null) ?: return GeneralSettings()
        return runCatching {
            json.decodeFromString(GeneralSettings.serializer(), raw)
        }.getOrElse { GeneralSettings() }.let { settings ->
            // 旧版本或手改过的值可能越界，读的时候夹回来
            settings.copy(
                contextMessages = settings.contextMessages
                    .coerceIn(GeneralSettings.MIN_CONTEXT, GeneralSettings.MAX_CONTEXT),
                maxSteps = settings.maxSteps
                    .coerceIn(GeneralSettings.MIN_STEPS, GeneralSettings.MAX_STEPS),
                maxToolCalls = settings.maxToolCalls
                    .coerceIn(GeneralSettings.MIN_TOOL_CALLS, GeneralSettings.MAX_TOOL_CALLS),
            )
        }
    }

    fun save(settings: GeneralSettings) {
        prefs.edit()
            .putString(KEY, json.encodeToString(GeneralSettings.serializer(), settings))
            .apply()
    }

    private companion object {
        const val KEY = "settings"
    }
}
