package com.qiqi.agent.core.loop

import com.qiqi.agent.core.model.ToolCall
import com.qiqi.agent.core.model.ToolRisk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** 审批决定。 */
enum class ApprovalDecision {
    ALLOW_ONCE,
    ALLOW_SESSION,

    /** 拒绝并把拒绝原因作为工具结果回给模型。 */
    DENY,

    /**
     * 把屏幕交给用户：密码、验证码、支付确认这类必须本人在场的步骤。
     * 循环不会执行这次调用，等用户完成后把「重新观察屏幕」的指引回给模型。
     */
    HAND_OVER,
}

/**
 * 一次工具调用的风险重估。
 *
 * 工具声明的静态档位刻画的是「这个工具一般有多危险」；[CallAssessor] 在每次
 * 调用前结合参数与实时屏幕状态细化它：点击的目标按钮写着「确认支付」，比
 * 「点击屏幕」这个静态描述值得更认真的对待。
 */
data class CallAssessment(
    /** 重估后的风险档位，可能高于工具静态档位。 */
    val risk: ToolRisk,
    /**
     * 会话级授权的绑定粒度。
     *
     * 「本会话都允许」记住的不是工具名而是这个 key：`shell:git` 的授权不覆盖
     * `shell:curl`，`tap:com.xxx` 的授权不越过应用边界。
     */
    val sessionKey: String,
    /** false 时「本会话都允许」不可用，每次都要单独确认。 */
    val memorizable: Boolean = true,
    /** 命中敏感条件的原因，显示在审批卡上。 */
    val reason: String? = null,
)

/** 每次工具调用前的风险重估入口。 */
interface CallAssessor {
    suspend fun assess(call: ToolCall, staticRisk: ToolRisk): CallAssessment
}

/**
 * 默认重估：不接触屏幕状态，只看参数。
 *
 * 授权按「工具 + 目标」绑定。shell 以命令的第一个程序名作为目标——
 * 允许 `git status` 不代表允许 `curl`；命令带管道或组合时退回整个工具名，
 * 因为组合命令的中间步骤不受第一个词约束。
 */
object StaticCallAssessor : CallAssessor {
    override suspend fun assess(call: ToolCall, staticRisk: ToolRisk): CallAssessment = when (call.name) {
        "shell" -> shellAssessment(call, staticRisk)
        "sandbox_run" -> sandboxAssessment(call, staticRisk)
        else -> CallAssessment(
            risk = staticRisk,
            sessionKey = call.name,
            memorizable = staticRisk != ToolRisk.IRREVERSIBLE,
        )
    }

    private fun shellAssessment(call: ToolCall, staticRisk: ToolRisk): CallAssessment {
        val command = parseCommand(call.arguments)
        val composed = command != null && command.any { it == '|' || it == ';' || it in "&&" }
        val program = if (composed == true) null else command?.let(::firstProgram)
        val dangerous = command != null && DangerousShell.isDangerous(command)
        return CallAssessment(
            risk = staticRisk,
            sessionKey = if (program != null) "shell:$program" else "shell",
            memorizable = staticRisk != ToolRisk.IRREVERSIBLE && !dangerous,
            reason = if (dangerous) "命令包含危险模式（递归删除/提权/管道执行脚本等）" else null,
        )
    }

    /**
     * 沙箱命令按会话记忆整个 sandbox_run：首次允许后安全命令不再逐条弹窗；
     * 命中危险模式（rm -rf、管道执行脚本等）仍然每次单独确认。
     */
    private fun sandboxAssessment(call: ToolCall, staticRisk: ToolRisk): CallAssessment {
        val command = parseCommand(call.arguments)
        val dangerous = command != null && DangerousShell.isDangerous(command)
        return CallAssessment(
            risk = staticRisk,
            sessionKey = "sandbox_run",
            memorizable = staticRisk != ToolRisk.IRREVERSIBLE && !dangerous,
            reason = if (dangerous) "沙箱命令包含危险模式（递归删除/管道执行脚本等）" else null,
        )
    }

    private fun parseCommand(arguments: String): String? = runCatching {
        Json.parseToJsonElement(arguments).jsonObject["command"]?.jsonPrimitive?.content
    }.getOrNull()

    /** 第一个程序名：跳过 `FOO=bar` 形式的环境变量赋值，去掉路径前缀。 */
    private fun firstProgram(command: String): String? =
        command.trim().split(WHITESPACE)
            .firstOrNull { !it.contains('=') }
            ?.substringAfterLast('/')

    private val WHITESPACE = Regex("\\s+")
}

/**
 * 危险 shell 命令识别。命中的命令每次都必须单独确认，
 * 任何会话级授权都不覆盖——这是授权记忆的硬边界。
 */
object DangerousShell {
    private val PIPE_TO_SHELL = Regex("""\|\s*(sh|bash|zsh|ash|dash|su)\b""")
    private val SUDO = Regex("""(^|[\s;|&])sudo(\s|$)""")
    private val SYSTEM_COMMANDS = Regex("""\b(mkfs(\.\w+)?|shutdown|reboot|poweroff)\b""")
    private val DD_RAW_DEVICE = Regex("""\bdd\b[^;|&]*\bof=/dev/(sd|nvme|mmcblk|hd)""")

    fun isDangerous(command: String): Boolean {
        // 反斜杠续行先拼回去：`rm -\` 换行 `rf` 实际执行的是 `rm -rf`，
        // 拼接时去掉行尾的 `-` 与行首的空格，避免拆开后的两段都匹配不上
        val joined = command.replace(Regex("-\\\\\\s*\\n\\s*"), "-")
            .replace("\\\n", " ")
        if (PIPE_TO_SHELL.containsMatchIn(joined)) return true
        if (SUDO.containsMatchIn(joined)) return true
        if (SYSTEM_COMMANDS.containsMatchIn(joined)) return true
        if (DD_RAW_DEVICE.containsMatchIn(joined)) return true
        return hasRmRecursiveForce(joined)
    }

    /** 识别 `rm -rf`、`rm -r -f`、`rm --recursive --force` 等组合。 */
    private fun hasRmRecursiveForce(command: String): Boolean {
        val tokens = command.trim().split(WHITESPACE)
        var i = 0
        while (i < tokens.size) {
            if (tokens[i] == "rm" || tokens[i].endsWith("/rm")) {
                var recursive = false
                var force = false
                var j = i + 1
                while (j < tokens.size && tokens[j].startsWith("-")) {
                    val flag = tokens[j]
                    if (flag.startsWith("--")) {
                        if (flag == "--recursive") recursive = true
                        if (flag == "--force") force = true
                    } else {
                        if (flag.any { it == 'r' || it == 'R' }) recursive = true
                        if (flag.any { it == 'f' }) force = true
                    }
                    j++
                }
                if (recursive && force) return true
                i = j
            } else {
                i++
            }
        }
        return false
    }

    private val WHITESPACE = Regex("\\s+")
}

/** 审批请求的应答入口。UI 通过它决定是否放行一次工具调用。 */
interface ApprovalGate {
    suspend fun request(call: ToolCall, risk: ToolRisk, assessment: CallAssessment): ApprovalDecision

    /**
     * 用户接管屏幕后的等待点。
     *
     * 挂起直到用户表示完成（true）或取消（false）。无人值守场景没有用户在场，
     * 实现应直接返回 false。
     */
    suspend fun awaitHandOver(call: ToolCall): Boolean = false
}

/** 一直放行，用于只读工具或测试。 */
val AlwaysAllow = object : ApprovalGate {
    override suspend fun request(call: ToolCall, risk: ToolRisk, assessment: CallAssessment) =
        ApprovalDecision.ALLOW_ONCE
}

/**
 * 记住「本会话内允许」的决定。
 *
 * 记忆的粒度是 [CallAssessment.sessionKey] 而不是工具名：允许过 `shell:git`
 * 不代表允许 `shell:curl`。[CallAssessment.memorizable] 为 false 的调用
 * （支付按钮、危险命令、被污染后的外发）永远不进记忆，每次都单独问。
 */
class SessionApprovalGate(
    private val delegate: ApprovalGate,
    /** 传同一个集合可让同一会话的多次请求共享「本会话允许」。 */
    private val allowed: MutableSet<String> = mutableSetOf(),
) : ApprovalGate {

    override suspend fun request(
        call: ToolCall,
        risk: ToolRisk,
        assessment: CallAssessment,
    ): ApprovalDecision {
        if (assessment.memorizable && assessment.sessionKey in allowed) {
            return ApprovalDecision.ALLOW_SESSION
        }
        val decision = delegate.request(call, risk, assessment)
        if (decision == ApprovalDecision.ALLOW_SESSION && assessment.memorizable) {
            allowed += assessment.sessionKey
        }
        return decision
    }

    override suspend fun awaitHandOver(call: ToolCall): Boolean = delegate.awaitHandOver(call)

    /** 清空已记住的决定，用于新会话或用户主动重置。 */
    fun reset() = allowed.clear()
}
