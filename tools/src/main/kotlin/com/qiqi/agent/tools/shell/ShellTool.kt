package com.qiqi.agent.tools.shell

import com.qiqi.agent.core.tool.Tool
import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.tools.fs.Sandbox
import com.qiqi.agent.tools.fs.parseArgs
import com.qiqi.agent.tools.fs.stringArg
import com.qiqi.agent.tools.fs.truncate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.util.concurrent.TimeUnit

/**
 * 执行 shell 命令。
 *
 * 工作目录固定在沙箱内，但命令本身**不受**沙箱约束——Android 上没有可用的
 * chroot 时，`sh` 能访问应用自身能访问的一切。因此这个工具的风险等级是
 * [ToolRisk.SENSITIVE_WRITE]，每次执行都需要用户审批。
 */
class ShellTool(
    private val sandbox: Sandbox,
    private val timeoutSeconds: Long = 60,
    /** 用户配置的环境变量，随每条命令注入。 */
    private val environment: () -> Map<String, String> = { emptyMap() },
) : Tool {
    override val spec = ToolSpec(
        name = "shell",
        description = "在设备的 shell 中执行一条命令，返回标准输出与标准错误。工作目录为工作区根目录。" +
            "命令会在超时后强制结束。适合查看系统信息、处理文件、运行脚本。",
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("command") {
                    put("type", "string")
                    put("description", "要执行的 shell 命令")
                }
                putJsonObject("timeout_seconds") {
                    put("type", "integer")
                    put("description", "超时秒数，默认 60，最大 300")
                }
            }
            put("required", buildJsonArray { add(JsonPrimitive("command")) })
            put("additionalProperties", false)
        },
        risk = ToolRisk.SENSITIVE_WRITE,
    )

    override suspend fun execute(arguments: String): ToolResult = withContext(Dispatchers.IO) {
        val args = parseArgs(arguments)
        val command = args.stringArg("command") ?: return@withContext fail("缺少参数 command")
        val timeout = (args["timeout_seconds"]?.jsonPrimitive?.int ?: timeoutSeconds.toInt())
            .coerceIn(1, 300)

        val process = try {
            val builder = ProcessBuilder("/system/bin/sh", "-c", command)
                .directory(sandbox.rootPath.toFile())
                .redirectErrorStream(true)
            // 用户自定义变量追加到继承来的环境上，不覆盖系统自带的那部分
            val extra = environment()
            if (extra.isNotEmpty()) builder.environment().putAll(extra)
            builder.start()
        } catch (e: Exception) {
            return@withContext fail("无法启动 shell：${e.message}")
        }

        val output = StringBuilder()
        val reader = process.inputStream.bufferedReader()
        val readerThread = Thread {
            runCatching {
                reader.forEachLine { line ->
                    synchronized(output) {
                        if (output.length < MAX_CHARS) output.appendLine(line)
                    }
                }
            }
        }.apply { isDaemon = true; start() }

        val finished = process.waitFor(timeout.toLong(), TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            readerThread.join(1_000)
            return@withContext fail("命令超时（${timeout}s）已被终止。输出：\n" + truncate(synchronized(output) { output.toString() }))
        }
        readerThread.join(2_000)

        val text = synchronized(output) { output.toString() }
        val exit = process.exitValue()
        val body = buildString {
            if (text.isNotBlank()) append(truncate(text))
            if (exit != 0) {
                if (isNotEmpty()) appendLine()
                append("退出码：$exit")
            }
        }.ifBlank { "（无输出，退出码 $exit）" }

        ToolResult("", body, isError = exit != 0)
    }

    private fun fail(message: String) = ToolResult("", message, isError = true)

    private companion object {
        const val MAX_CHARS = 20_000
    }
}
