package com.qiqi.agent.task

import android.content.Context
import com.qiqi.agent.core.loop.AgentLoop
import com.qiqi.agent.core.loop.Budget
import com.qiqi.agent.core.loop.LoopEvent
import com.qiqi.agent.core.model.Message
import com.qiqi.agent.core.tool.ToolRegistry
import com.qiqi.agent.data.Bot
import com.qiqi.agent.data.BotFiles
import com.qiqi.agent.data.BotPrompt
import com.qiqi.agent.data.BotStore
import com.qiqi.agent.data.ProviderStore
import com.qiqi.agent.data.SessionStore
import com.qiqi.agent.data.StoredMessage
import com.qiqi.agent.data.StoredPart
import com.qiqi.agent.data.StoredSession
import com.qiqi.agent.data.toDomain
import com.qiqi.agent.history.HistoryIndex
import com.qiqi.agent.memory.MemoryStore
import com.qiqi.agent.persona.SoulStore
import com.qiqi.agent.provider.ModelClientFactory
import com.qiqi.agent.provider.ProviderProfile
import com.qiqi.agent.skill.SkillStore
import com.qiqi.agent.ui.SystemPrompt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 「生命」的消息生成器：用 Bot 自己的模型和人格，主动说一句话。
 *
 * 与定时任务的区别：这里没有任务、没有提示词模板，也不给工具。它只是把「现在该你
 * 开口了」这件事交给模型，说什么由人格、Soul 和最近的聊天决定。
 */
class ProactiveRunner(private val context: Context) {

    private val sessionStore = SessionStore(context)
    private val providerStore = ProviderStore(context)
    private val botStore = BotStore(context)
    private val historyIndex = HistoryIndex(context)
    private val skillStore = SkillStore(File(context.filesDir, "skills"))

    /**
     * 生成一条主动消息并写进 Bot 的主对话，返回文本；没模型或生成失败返回 null。
     *
     * 只写助手那一条：这条提示本身不应该出现在聊天记录里，否则用户会看到
     * 一句「（这条不是回复，是你主动找对方说话）」的 ghost 消息。
     */
    suspend fun compose(bot: Bot, awayMinutes: Long, now: Long): String? =
        withContext(Dispatchers.IO) {
            val sessionId = bot.mainSessionId ?: return@withContext null
            val catalog = providerStore.load()
            val (provider, model) = target(catalog, bot) ?: return@withContext null

            val session = sessionStore.load(sessionId)
            val memory = if (bot.memoryEnabled) {
                MemoryStore(BotFiles.memory(context, bot.id))
            } else {
                null
            }
            val soul = SoulStore(BotFiles.soul(context, bot.id)).load()

            val history = session?.messages?.takeLast(30)?.map { it.toDomain() }?.toMutableList()
                ?: mutableListOf()
            history.removeAll { it is Message.System }
            history.add(Message.User(cue(awayMinutes, bot.proactiveTimeAware, now)))

            val loop = AgentLoop(
                model = ModelClientFactory.create(provider, model),
                registry = ToolRegistry.EMPTY,
                params = ModelClientFactory.paramsFor(provider, model),
                budget = Budget(maxSteps = 2),
                approval = UnattendedApproval,
            )

            history.add(
                0,
                Message.System(
                    SystemPrompt.build(
                        memory = memory ?: MemoryStore(BotFiles.memory(context, bot.id)),
                        memoryEnabled = memory != null,
                        skills = skillStore,
                        skillsEnabled = bot.useGlobalSkills,
                        capabilities = com.qiqi.agent.device.DeviceCapabilities(),
                        deviceControlEnabled = false,
                        now = now,
                        soul = soul,
                        botPrompt = BotPrompt.render(
                            text = bot.systemPrompt,
                            now = now,
                            deviceInfo = "Android（后台主动消息，看不到屏幕）",
                        ),
                    ),
                ),
            )

            val answer = StringBuilder()
            loop.run(history).collect { event ->
                if (event is LoopEvent.AssistantText) answer.append(event.delta)
            }
            val text = answer.toString().trim()
            if (text.isEmpty()) return@withContext null

            val base = session ?: StoredSession(
                id = sessionId,
                title = "主对话",
                createdAt = now,
                updatedAt = now,
                botId = bot.id,
            )
            val saved = sessionStore.save(
                base.copy(
                    messages = base.messages + StoredMessage(
                        role = "assistant",
                        parts = listOf(StoredPart("text", text = text)),
                    ),
                    unread = true,
                    botId = bot.id,
                ),
            )
            historyIndex.indexSession(saved)
            text
        }

    /** Bot 自己指定了可用的供应商/模型就用它的，否则跟随全局。 */
    private fun target(
        catalog: com.qiqi.agent.provider.ProviderCatalogState,
        bot: Bot,
    ): Pair<ProviderProfile, String>? {
        val ownProvider = bot.providerId?.let { id ->
            catalog.profiles.firstOrNull { it.id == id }
        }
        val ownModel = bot.model
        if (ownProvider != null && ownModel != null && ownProvider.isUsable &&
            ownProvider.modelProfiles.any { it.name == ownModel }
        ) {
            return ownProvider to ownModel
        }
        val provider = catalog.effectiveProvider ?: return null
        val model = catalog.effectiveModel ?: return null
        return provider to model
    }

    /** 交给模型的「由头」。带上时间与离开时长，Ta 才能说出「这么晚还没睡」这种话。 */
    private fun cue(awayMinutes: Long, timeAware: Boolean, now: Long): String {
        val builder = StringBuilder("（这条不是回复，是你主动找对方说点什么。")
        if (timeAware) {
            val stamp = DateTimeFormatter.ofPattern("M月d日 HH:mm")
                .format(Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()))
            builder.append("现在是 ").append(stamp).append("。")
            if (awayMinutes > 0) {
                builder.append("距上次说话大约 ").append(awayMinutes).append(" 分钟。")
            }
        }
        builder.append("像平时那样直接说一两句，不要提「主动消息」，不要解释你在做什么。）")
        return builder.toString()
    }
}
