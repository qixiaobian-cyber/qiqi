package com.qiqi.agent.task

import android.content.Context
import com.qiqi.agent.core.loop.AgentLoop
import com.qiqi.agent.core.loop.ApprovalDecision
import com.qiqi.agent.core.loop.ApprovalGate
import com.qiqi.agent.core.loop.Budget
import com.qiqi.agent.core.loop.LoopEvent
import com.qiqi.agent.core.model.Message
import com.qiqi.agent.core.model.ModelParams
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.tools.BuiltinTools
import com.qiqi.agent.data.BotStore
import com.qiqi.agent.data.SessionStore
import com.qiqi.agent.data.EnvRules
import com.qiqi.agent.data.EnvStore
import com.qiqi.agent.data.ProviderStore
import com.qiqi.agent.data.StoredMessage
import com.qiqi.agent.data.StoredPart
import com.qiqi.agent.data.toDomain
import com.qiqi.agent.memory.MemoryStore
import com.qiqi.agent.memory.MemoryTools
import com.qiqi.agent.provider.ModelClientFactory
import com.qiqi.agent.sandbox.SandboxLayout
import com.qiqi.agent.sandbox.SandboxRunner
import com.qiqi.agent.sandbox.SandboxTools
import com.qiqi.agent.skill.SkillStore
import com.qiqi.agent.skill.SkillTools
import com.qiqi.agent.ui.SystemPrompt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 无人值守地跑一次定时任务。
 *
 * 与界面里那条路径的区别只有两点：没有 ViewModel，也没有用户在场点审批。
 * 后者决定了这里的审批策略必须比手动对话更保守 —— 见 [UnattendedApproval]。
 */
class TaskRunner(private val context: Context) {

    private val sessionStore = SessionStore(context)
    private val providerStore = ProviderStore(context)
    private val taskStore = TaskStore(context)
    private val historyIndex = com.qiqi.agent.history.HistoryIndex(context)

    private val skillStore = SkillStore(File(context.filesDir, "skills"))
    private val memoryStore = MemoryStore(File(context.filesDir, "MEMORY.md"))
    private val nativeDir = File(context.applicationInfo.nativeLibraryDir)
    private val sandboxLayout = SandboxLayout(
        base = File(context.filesDir, "sandbox"),
        prootPath = File(nativeDir, "libproot.so"),
        loaderPath = File(nativeDir, "libproot-loader.so"),
    )
    private val envStore = EnvStore(context)
    private val sandboxRunner = SandboxRunner(sandboxLayout) {
        EnvRules.toMap(envStore.load())
    }

    /**
     * 跑一次任务，返回写进会话的助手回复（失败时是错误说明）。
     *
     * 无论成败都会在任务上记一条 [TaskRun]，并推送系统通知——
     * 定时任务的价值就在于用户没盯着屏幕时也能收到。
     */
    suspend fun run(taskId: String): Result<String> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val task = taskStore.find(taskId)
            ?: return@withContext Result.failure(IllegalStateException("任务不存在"))

        val catalog = providerStore.load()
        val provider = catalog.effectiveProvider
            ?: return@withContext fail(startedAt, task, "没有可用的模型服务")
        val model = catalog.effectiveModel
            ?: return@withContext fail(startedAt, task, "没有选择模型")

        // 结果要写进会话：没指定就新建一个，标题用任务名，便于回看。
        // 任务跑在任务指定的 Bot（无则跟随投递会话所属 Bot）的身份上：
        // Bot 的记忆、Soul、人格提示词都跟着身份走，否则不同 Bot 的定时任务
        // 会互相串记忆，用户设的「只给工作 Bot 记」也会被打破。
        val botStore = BotStore(context)
        val bots = botStore.load().bots
        val session = task.sessionId?.let { sessionStore.load(it) }
            ?: sessionStore.create(title = task.name, botId = task.botId ?: botStore.load().activeId)
        val bot = when {
            task.botId != null -> bots.firstOrNull { it.id == task.botId }
            else -> session.botId?.let { id -> bots.firstOrNull { it.id == id } }
        }
        val memory = when {
            bot == null -> memoryStore
            bot.memoryEnabled -> MemoryStore(
                com.qiqi.agent.data.BotFiles.memory(context, bot.id),
            )
            else -> null
        }
        val soul = com.qiqi.agent.persona.SoulStore(
            if (bot == null) File(context.filesDir, "SOUL.md")
            else com.qiqi.agent.data.BotFiles.soul(context, bot.id),
        ).load()

        val history = session.messages.map { it.toDomain() }.toMutableList()
        history.add(Message.User(task.prompt))

        val client = ModelClientFactory.create(provider, model)
        val registry = BuiltinTools.registry(File(context.filesDir, "workspace")) {
            EnvRules.toMap(envStore.load())
        }
            .mergeWith(SkillTools.registry(skillStore))
            .let { if (memory != null) it.mergeWith(MemoryTools.registry(memory)) else it }
            .mergeWith(SandboxTools.registry(sandboxRunner))
        // 设备操控会动别的 App，无人值守时不开放
        val loop = AgentLoop(
            model = client,
            registry = registry,
            params = ModelClientFactory.paramsFor(provider, model),
            budget = Budget(maxSteps = 12),
            approval = UnattendedApproval,
        )

        history.removeAll { it is Message.System }
        history.add(
            0,
            Message.System(
                SystemPrompt.build(
                    memory = memory ?: memoryStore,
                    memoryEnabled = memory != null,
                    skills = skillStore,
                    skillsEnabled = bot?.useGlobalSkills != false,
                    capabilities = com.qiqi.agent.device.DeviceCapabilities(),
                    deviceControlEnabled = false,
                    soul = soul,
                    botPrompt = bot?.let {
                        com.qiqi.agent.data.BotPrompt.render(
                            text = it.systemPrompt,
                            now = System.currentTimeMillis(),
                            deviceInfo = "Android（无人值守后台任务，设备信息略）",
                        )
                    },
                ),
            ),
        )

        val answer = StringBuilder()
        val errors = mutableListOf<String>()
        loop.run(history).collect { event ->
            when (event) {
                is LoopEvent.AssistantText -> answer.append(event.delta)
                is LoopEvent.Failed -> errors += event.message
                is LoopEvent.TurnFinished,
                is LoopEvent.ToolStarted,
                is LoopEvent.ToolFinished,
                is LoopEvent.ApprovalRequired,
                is LoopEvent.HandOverRequired,
                is LoopEvent.ReasoningText,
                is LoopEvent.Cancelled,
                is LoopEvent.Paused,
                -> Unit
            }
        }

        val finishedAt = System.currentTimeMillis()
        val text = answer.toString().trim()
        val ok = text.isNotEmpty() && errors.isEmpty()
        val message = when {
            text.isNotEmpty() -> text
            errors.isNotEmpty() -> "任务失败：${errors.joinToString("；")}"
            else -> "模型没有返回内容"
        }

        // 只把最终回复写回会话。注入的提示词与中间工具调用属于本次执行，
        // 写进去会让用户看到自己没发过的「用户消息」。
        val appended = session.messages + StoredMessage(
            role = "assistant",
            parts = listOf(StoredPart("text", text = message)),
            taskName = task.name,
        )
        sessionStore.save(
            session.copy(
                title = if (session.title == "新对话") task.name else session.title,
                messages = appended,
                // 无人值守跑出来的回复，用户肯定没看过
                unread = true,
                botId = session.botId,
            ),
        ).let { saved ->
            // 任务回复也要进历史索引，否则 search_history 永远搜不到它
            historyIndex.indexSession(saved)
        }

        taskStore.recordRun(
            task.id,
            TaskRun(
                startedAt = startedAt,
                finishedAt = finishedAt,
                ok = ok,
                message = if (errors.isEmpty()) "" else errors.joinToString("；"),
                output = message.take(500),
            ),
        )

        // 一次性任务跑完就没有下一次了，停用并撤掉调度
        if (task.trigger == TaskTrigger.ONCE) {
            taskStore.save(task.copy(enabled = false))
            TaskScheduler.cancel(context, task.id)
        }

        TaskNotifier.post(context, task, message, session.id)

        if (!ok) Result.failure(IllegalStateException(message)) else Result.success(message)
    }

    /** 连模型都没跑起来时也要留记录并通知，否则用户以为任务跑过了。 */
    private suspend fun fail(startedAt: Long, task: ScheduledTask, reason: String): Result<String> {
        val finishedAt = System.currentTimeMillis()
        taskStore.recordRun(
            task.id,
            TaskRun(startedAt = startedAt, finishedAt = finishedAt, ok = false, message = reason),
        )
        if (task.trigger == TaskTrigger.ONCE) {
            taskStore.save(task.copy(enabled = false))
            TaskScheduler.cancel(context, task.id)
        }
        TaskNotifier.post(context, task, reason, task.sessionId)
        return Result.failure(IllegalStateException(reason))
    }
}

/**
 * 无人值守时的审批策略：只放行只读操作，其余一律拒绝。
 *
 * 定时任务在后台跑，用户不在场，没人能确认「发这条消息」或「删这个文件」。
 * 与其让它等着一个永远不会到来的点击，不如直接拒绝，并把拒绝原因作为
 * 工具结果回给模型，让它换个做法或如实说明做不到。
 */
object UnattendedApproval : ApprovalGate {
    override suspend fun request(
        call: com.qiqi.agent.core.model.ToolCall,
        risk: ToolRisk,
        assessment: com.qiqi.agent.core.loop.CallAssessment,
    ): ApprovalDecision = when (risk) {
        ToolRisk.READ_ONLY -> ApprovalDecision.ALLOW_ONCE
        ToolRisk.SENSITIVE_READ,
        ToolRisk.SENSITIVE_WRITE,
        ToolRisk.IRREVERSIBLE,
        -> ApprovalDecision.DENY
    }

    /** 没有用户在场，接管屏幕无人应答，直接报告失败。 */
    override suspend fun awaitHandOver(call: com.qiqi.agent.core.model.ToolCall): Boolean = false
}
