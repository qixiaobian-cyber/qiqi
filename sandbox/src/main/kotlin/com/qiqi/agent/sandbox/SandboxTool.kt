package com.qiqi.agent.sandbox

import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.core.tool.Tool
import com.qiqi.agent.core.tool.ToolRegistry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

private fun args(raw: String) =
    runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrElse { buildJsonObject { } }

/** 在 Linux 沙箱里执行命令。 */
class SandboxTool(private val runner: SandboxRunner) : Tool {

    override val spec = ToolSpec(
        name = "sandbox_run",
        description = "在 Alpine Linux 沙箱里执行 shell 命令。沙箱有独立的根文件系统，可以跑 Python/shell 脚本。" +
            "/root 是沙箱自己的工作目录；应用的 workspace 挂载在 /workspace，两边文件互通（产物写到 /workspace/attachments 即聊天附件）。",
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("command") {
                    put("type", "string")
                    put("description", "要执行的 shell 命令")
                }
                putJsonObject("timeout") {
                    put("type", "integer")
                    put("description", "超时秒数，默认 60，最大 300")
                }
            }
            put("required", buildJsonArray { add(JsonPrimitive("command")) })
            put("additionalProperties", false)
        },
        risk = ToolRisk.SENSITIVE_WRITE,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val a = args(arguments)
        val command = a["command"]?.jsonPrimitive?.contentOrNull
            ?: return ToolResult("", "缺少参数 command", isError = true)
        val timeout = (a["timeout"]?.jsonPrimitive?.intOrNull ?: 60).coerceIn(1, 300)

        val result = runner.run(command, timeout.toLong())
        val body = buildString {
            if (result.stdout.isNotBlank()) appendLine(result.stdout.trimEnd())
            if (result.stderr.isNotBlank()) {
                if (isNotEmpty()) appendLine()
                appendLine("--- stderr ---")
                appendLine(result.stderr.trimEnd())
            }
            if (isEmpty()) append("（没有输出）")
            if (result.timedOut) append("\n\n（执行超时，已终止）")
            if (!result.timedOut && result.exitCode != 0) append("\n\n（退出码 ${result.exitCode}）")
        }
        return ToolResult("", body, isError = !result.ok)
    }
}

/** 沙箱自检，逐层报告哪一步失败。 */
class SandboxDiagnoseTool(private val runner: SandboxRunner) : Tool {

    override val spec = ToolSpec(
        name = "sandbox_diagnose",
        description = "检查 Linux 沙箱各环节是否正常：proot、loader、rootfs 是否就位，" +
            "以及能否真正启动。沙箱报错时先用它定位。",
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") { }
            put("additionalProperties", false)
        },
        risk = ToolRisk.READ_ONLY,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val report = runner.diagnose()
        return ToolResult("", report.joinToString("\n"))
    }
}

object SandboxTools {
    fun registry(runner: SandboxRunner): ToolRegistry =
        ToolRegistry(listOf(SandboxTool(runner), SandboxDiagnoseTool(runner)))
}
