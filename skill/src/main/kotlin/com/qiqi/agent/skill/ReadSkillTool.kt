package com.qiqi.agent.skill

import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.core.tool.Tool
import com.qiqi.agent.core.tool.ToolRegistry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** 读取技能正文。技能索引在系统提示里，正文按需拉取。 */
class ReadSkillTool(private val store: SkillStore) : Tool {

    override val spec = ToolSpec(
        name = "read_skill",
        description = "读取一个技能的完整说明。技能索引已在系统提示中列出，需要具体步骤时用这个工具。",
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("name") {
                    put("type", "string")
                    put("description", "技能名称，取自系统提示中的技能索引")
                }
            }
            put("required", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("name")) })
            put("additionalProperties", false)
        },
        risk = ToolRisk.READ_ONLY,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val name = runCatching {
            Json.parseToJsonElement(arguments).jsonObject["name"]?.jsonPrimitive?.contentOrNull
        }.getOrNull() ?: return ToolResult("", "缺少参数 name", isError = true)

        val skills = store.list()
        val skill = skills.firstOrNull { it.id == name }
            ?: skills.firstOrNull { it.name == name }
            ?: skills.firstOrNull { it.name.contains(name, ignoreCase = true) }
            ?: return ToolResult(
                "",
                "没有找到技能「$name」。可用技能：${skills.joinToString("、") { it.name }}",
                isError = true,
            )

        val body = skill.body.ifBlank { "（该技能没有正文）" }
        return ToolResult("", "## 技能：${skill.name}\n\n$body")
    }
}

object SkillTools {
    fun registry(store: SkillStore): ToolRegistry = ToolRegistry(listOf(ReadSkillTool(store)))
}
