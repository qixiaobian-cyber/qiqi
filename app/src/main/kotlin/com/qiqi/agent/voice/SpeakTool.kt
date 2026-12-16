package com.qiqi.agent.voice

import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.core.tool.Tool
import com.qiqi.agent.core.tool.ToolRegistry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * 让模型把一段话念成语音条。
 *
 * 合成结果以 Markdown 音频标记返回，聊天界面已有的 AudioDetector 会把它
 * 渲染成可点的播放条，不需要额外的消息字段。
 */
class SpeakTool(
    private val synth: VoiceSynth,
    private val settings: () -> VoiceSettings,
) : Tool {

    override val spec = ToolSpec(
        name = "speak",
        description = "把一段文字合成语音条发给用户。用户要求「说给我听」「发语音」" +
            "或需要语气表达时使用。合成后音频会作为一条可播放的语音出现在回复里。" +
            "只念用户真正需要听的内容，不要把整段回复重复念一遍。",
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("text") {
                    put("type", "string")
                    put("description", "要念出来的文字，1200 字以内，口语化")
                }
            }
            put("required", buildJsonArray { add(JsonPrimitive("text")) })
            put("additionalProperties", false)
        },
        risk = ToolRisk.READ_ONLY,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val text = runCatching {
            Json.parseToJsonElement(arguments).jsonObject["text"]?.jsonPrimitive?.content
        }.getOrNull()?.trim()

        if (text.isNullOrBlank()) {
            return ToolResult("", "缺少参数 text", isError = true)
        }
        if (text.length > 1200) {
            return ToolResult("", "文字超过 1200 字，请精简后重试", isError = true)
        }

        val result = synth.synthesize(text, settings())
        val file = result.file
            ?: return ToolResult("", result.error ?: "语音合成失败", isError = true)

        val seconds = synth.durationSeconds(file)
        // 用 Markdown 音频标记返回，界面据此渲染播放条
        val markup = "![语音 ${seconds}s](${file.absolutePath})"
        return ToolResult("", markup, isError = false)
    }

    companion object {
        fun registry(synth: VoiceSynth, settings: () -> VoiceSettings): ToolRegistry =
            ToolRegistry(listOf(SpeakTool(synth, settings)))
    }
}
