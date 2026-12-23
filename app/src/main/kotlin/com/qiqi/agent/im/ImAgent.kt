package com.qiqi.agent.im

import android.content.Context
import com.qiqi.agent.core.loop.AgentLoop
import com.qiqi.agent.core.loop.ApprovalDecision
import com.qiqi.agent.core.loop.ApprovalGate
import com.qiqi.agent.core.loop.Budget
import com.qiqi.agent.core.loop.CallAssessment
import com.qiqi.agent.core.loop.LoopEvent
import com.qiqi.agent.core.model.Message
import com.qiqi.agent.core.model.ToolCall
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.data.BotStore
import com.qiqi.agent.data.BotFiles
import com.qiqi.agent.data.BotPrompt
import com.qiqi.agent.data.EnvRules
import com.qiqi.agent.data.EnvStore
import com.qiqi.agent.data.ProviderStore
import com.qiqi.agent.data.SessionStore
import com.qiqi.agent.data.StoredMessage
import com.qiqi.agent.data.StoredPart
import com.qiqi.agent.data.toDomain
import com.qiqi.agent.device.DeviceCapabilities
import com.qiqi.agent.history.HistoryIndex
import com.qiqi.agent.memory.MemoryStore
import com.qiqi.agent.memory.MemoryTools
import com.qiqi.agent.persona.SoulStore
import com.qiqi.agent.provider.ModelClientFactory
import com.qiqi.agent.sandbox.SandboxLayout
import com.qiqi.agent.sandbox.SandboxRunner
import com.qiqi.agent.sandbox.SandboxTools
import com.qiqi.agent.skill.SkillStore
import com.qiqi.agent.skill.SkillTools
import com.qiqi.agent.task.ScheduledTask
import com.qiqi.agent.task.TaskNotifier
import com.qiqi.agent.tools.BuiltinTools
import com.qiqi.agent.ui.SystemPrompt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * 把一条 IM 消息交给绑定的 Bot 处理，并把回复发回原渠道。
 *
 * 与 TaskRunner 的区别：
 * - 用用户选的主模型（不是后台的 effectiveProvider），因为 IM 对话也会被用来干活。
 * - 有真实用户在对话，所以审批策略比无人值守宽松一档：只读放行，敏感操作仍拒绝
 *   ——IM 里没法弹窗确认，放任它写文件、发消息是危险的。
 * - 每个「渠道 + 对方」维持一条独立会话，直接复用 SessionStore，所以聊天记录
 *   能在 App 里翻到，也能被 search_history 检索。
 */
class ImAgent(private val context: Context) {

    private val sessionStore = SessionStore(context)
    private val historyIndex = HistoryIndex(context)
    private val providerStore = ProviderStore(context)
    private val botStore = BotStore(context)
    private val skillStore = SkillStore(File(context.filesDir, "skills"))
    private val memoryStore = MemoryStore(File(context.filesDir, "MEMORY.md"))
    private val envStore = EnvStore(context)
    private val nativeDir = File(context.applicationInfo.nativeLibraryDir)
    private val sandboxLayout = SandboxLayout(
        base = File(context.filesDir, "sandbox"),
        prootPath = File(nativeDir, "libproot.so"),
        loaderPath = File(nativeDir, "libproot-loader.so"),
    )
    private val sandboxRunner = SandboxRunner(sandboxLayout) {
        EnvRules.toMap(envStore.load())
    }

    /** 每个 IM 会话一把锁：同一个人连发多条时按顺序处理，避免并发写乱会话文件。 */
    private val locks = ConcurrentHashMap<String, Mutex>()

    /**
     * 处理一条入站消息，返回要发回去的文本。
     *
     * 出错时返回一句可读的失败说明而不是抛异常——IM 那头用户看不到 App 日志。
     */
    suspend fun handle(incoming: ImIncoming, botId: String?): String = withContext(Dispatchers.IO) {
        // 同一个会话串行（否则两次「读会话→追加→save」会互相覆盖），不同会话可并行
        val lock = locks.getOrPut(sessionKey(incoming)) { Mutex() }
        lock.withLock {
            runCatching { reply(incoming, botId, null) }
                .getOrElse { error -> "处理失败了：${error.message ?: "未知错误"}" }
        }
    }

    /**
     * 直接写进指定会话（桌宠面板用它把消息落进 Bot 的主对话）。
     */
    suspend fun handleInSession(sessionId: String, botId: String?, text: String): String =
        withContext(Dispatchers.IO) {
            val incoming = ImIncoming(
                channelId = "pet",
                conversationId = botId ?: "",
                senderLabel = "桌宠",
                text = text,
            )
            val lock = locks.getOrPut("session:$sessionId") { Mutex() }
            lock.withLock {
                runCatching { reply(incoming, botId, sessionId) }
                    .getOrElse { error -> "处理失败了：${error.message ?: "未知错误"}" }
            }
        }

    private suspend fun reply(incoming: ImIncoming, botId: String?, sessionIdOverride: String?): String {
        val catalog = providerStore.load()
        val provider = catalog.effectiveProvider
            ?: return "还没配置可用的模型服务，先在 App 里配一个再聊。"
        val model = catalog.effectiveModel
            ?: return "还没选择模型，先在 App 里选一个再聊。"

        val session = if (sessionIdOverride != null) {
            sessionStore.load(sessionIdOverride) ?: com.qiqi.agent.data.StoredSession(
                id = sessionIdOverride,
                title = incoming.text.take(20).ifBlank { NEW_TITLE },
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
                botId = botId,
            )
        } else {
            sessionFor(incoming, botId)
        }
        val bot = session.botId?.let { id -> botStore.load().bots.firstOrNull { it.id == id } }
        val memory = when {
            bot == null -> memoryStore
            bot.memoryEnabled -> MemoryStore(BotFiles.memory(context, bot.id))
            else -> null
        }
        val soul = SoulStore(
            if (bot == null) File(context.filesDir, "SOUL.md")
            else BotFiles.soul(context, bot.id),
        ).load()

        val history = session.messages.map { it.toDomain() }.toMutableList()
        history.removeAll { it is Message.System }
        history.add(Message.User(incoming.text))

        val registry = BuiltinTools.registry(File(context.filesDir, "workspace")) {
            EnvRules.toMap(envStore.load())
        }
            .mergeWith(SkillTools.registry(skillStore))
            .let { if (memory != null) it.mergeWith(MemoryTools.registry(memory)) else it }
            .mergeWith(SandboxTools.registry(sandboxRunner))

        val loop = AgentLoop(
            model = ModelClientFactory.create(provider, model),
            registry = registry,
            params = ModelClientFactory.paramsFor(provider, model),
            budget = Budget(maxSteps = 20),
            approval = ImApproval,
        )

        history.add(
            0,
            Message.System(
                SystemPrompt.build(
                    memory = memory ?: memoryStore,
                    memoryEnabled = memory != null,
                    skills = skillStore,
                    skillsEnabled = bot?.useGlobalSkills != false,
                    capabilities = DeviceCapabilities(),
                    // IM 里没人看着屏幕，设备操控一律不开
                    deviceControlEnabled = false,
                    soul = soul,
                    botPrompt = bot?.let {
                        BotPrompt.render(
                            text = it.systemPrompt,
                            now = System.currentTimeMillis(),
                            deviceInfo = "Android（通过 ${incoming.channelId} 远程对话，看不到屏幕）",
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
                else -> Unit
            }
        }

        val text = answer.toString().trim()
        val finalText = when {
            text.isNotEmpty() -> text
            errors.isNotEmpty() -> "出错了：${errors.joinToString("；")}"
            else -> "这次没有生成回复。"
        }

        // 只把用户消息与最终回复落会话，注入的提示词和中间工具调用不写
        val now = System.currentTimeMillis()
        val appended = session.messages + listOf(
            StoredMessage(role = "user", parts = listOf(StoredPart("text", text = incoming.text)), at = now),
            StoredMessage(role = "assistant", parts = listOf(StoredPart("text", text = finalText)), at = now + 1),
        )
        val saved = sessionStore.save(
            session.copy(
                title = if (session.title == NEW_TITLE) incoming.text.take(20) else session.title,
                messages = appended,
            ),
        )
        historyIndex.indexSession(saved)
        return finalText
    }

    /**
     * 找到（或建立）这条 IM 会话对应的本地会话。
     *
     * 用固定 id 前缀把 IM 会话与手动建的会话区分开，同一个对方始终落在同一条会话里，
     * 隔天接着聊仍然有上下文。
     */
    private suspend fun sessionFor(
        incoming: ImIncoming,
        botId: String?,
    ): com.qiqi.agent.data.StoredSession {
        val id = "im_${incoming.channelId}_${incoming.conversationId}".take(120)
        val existing = sessionStore.load(id)
        if (existing != null) {
            // 用户可能改了绑定身份，以当前绑定为准
            return if (existing.botId == botId) existing else existing.copy(botId = botId)
        }
        val owner = botId ?: botStore.load().activeId
        return com.qiqi.agent.data.StoredSession(
            id = id,
            title = incoming.text.take(20).ifBlank { NEW_TITLE },
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
            botId = owner,
        )
    }

    private fun sessionKey(incoming: ImIncoming): String =
        "${incoming.channelId}:${incoming.conversationId}"
}

/**
 * IM 场景的审批：只读放行，其余拒绝。
 *
 * 手机那头可能正好有别人在用，IM 里又没有确认弹窗，让模型在无人确认的情况下
 * 写文件、发消息风险太大。拒绝原因会作为工具结果回给模型，它可以改用只读手段
 * 或如实说明做不到。
 */
object ImApproval : ApprovalGate {
    override suspend fun request(
        call: ToolCall,
        risk: ToolRisk,
        assessment: CallAssessment,
    ): ApprovalDecision = when (risk) {
        ToolRisk.READ_ONLY -> ApprovalDecision.ALLOW_ONCE
        ToolRisk.SENSITIVE_READ,
        ToolRisk.SENSITIVE_WRITE,
        ToolRisk.IRREVERSIBLE,
        -> ApprovalDecision.DENY
    }

    override suspend fun awaitHandOver(call: ToolCall): Boolean = false
}

private const val NEW_TITLE = "新对话"
