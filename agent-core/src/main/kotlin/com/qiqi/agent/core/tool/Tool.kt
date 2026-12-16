package com.qiqi.agent.core.tool

import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolSpec
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** 工具执行器。只负责执行单个调用，不决定何时执行。 */
interface Tool {
    val spec: ToolSpec

    suspend fun execute(arguments: String): ToolResult
}

/**
 * 本轮可用的工具集合。
 *
 * [specs] 用于向模型声明，[find] 用于分发。两者必须一致：声明了却找不到实现，
 * 会在执行阶段暴露为工具错误而不是静默忽略。
 */
class ToolRegistry(tools: List<Tool>) {
    private val byName: Map<String, Tool> = tools.associateBy { it.spec.name }

    /**
     * 向模型声明的工具列表。
     *
     * 每个工具的 schema 里统一注入 `step` 参数：模型每次调用都要用一句人话
     * 说明自己在做什么，界面拿它做状态行。集中在这里注入，单个工具就不必
     * 各自重复声明。
     */
    val specs: List<ToolSpec> = tools.map { it.spec.withStepParam() }

    fun find(name: String): Tool? = byName[name]

    /** 收窄到指定工具名，用于子任务降权。只会减少，不会增加。 */
    fun narrowTo(names: Set<String>): ToolRegistry =
        ToolRegistry(byName.values.filter { it.spec.name in names })

    /** 只保留只读工具，用于计划模式：模型能动嘴不能动手。 */
    fun readOnlyOnly(): ToolRegistry =
        ToolRegistry(byName.values.filter { it.spec.risk == ToolRisk.READ_ONLY })

    /** 合并另一个注册表。同名工具以 [other] 为准。 */
    fun mergeWith(other: ToolRegistry): ToolRegistry =
        ToolRegistry(byName.values.toList() + other.byName.values)

    companion object {
        val EMPTY = ToolRegistry(emptyList())
    }
}

private fun ToolSpec.withStepParam(): ToolSpec {
    val properties = parameters["properties"] as? JsonObject ?: buildJsonObject { }
    if ("step" in properties) return this
    val merged = buildJsonObject {
        properties.forEach { (key, value) -> put(key, value) }
        putJsonObject("step") {
            put("type", "string")
            put("description", STEP_DESCRIPTION)
        }
    }
    val newParameters = buildJsonObject {
        parameters.forEach { (key, value) ->
            if (key == "properties") put(key, merged) else put(key, value)
        }
    }
    return copy(parameters = newParameters)
}

private const val STEP_DESCRIPTION =
    "用一句不超过 20 字的中文说明这一步在做什么，会显示在界面上给用户看。" +
        "例如「打开携程」「输入出发地」。不要写命令行、不要泄露密码类内容。"
