package com.qiqi.agent.dream

import android.content.Context
import com.qiqi.agent.core.model.ContentPart
import com.qiqi.agent.core.model.Message
import com.qiqi.agent.data.BotFiles
import com.qiqi.agent.data.BotStore
import com.qiqi.agent.data.ModelRolesStore
import com.qiqi.agent.data.ProviderStore
import com.qiqi.agent.provider.ProviderProfile
import com.qiqi.agent.data.SessionStore
import com.qiqi.agent.data.StoredMessage
import com.qiqi.agent.data.StoredPart
import com.qiqi.agent.data.StoredSession
import com.qiqi.agent.history.HistoryIndex
import com.qiqi.agent.memory.MemoryStore
import com.qiqi.agent.persona.Evolution
import com.qiqi.agent.persona.SoulStore
import com.qiqi.agent.provider.ModelClientFactory
import com.qiqi.agent.task.ScheduledTask
import com.qiqi.agent.task.TaskNotifier
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/** 没有可用模型时抛这个：重试不会变好，等用户配好再跑。 */
class DreamNotConfiguredException(message: String) : IllegalStateException(message)

/** 复盘写进记忆引擎的来源标记。 */
private const val DREAM_SOURCE = "dream"

/**
 * 每日梦境复盘。
 *
 * 独立于 TaskRunner：不走 AgentLoop / 审批链，也不借用主对话模型，而是用快速模型
 * 直接做几次短调用，把结果写进与下一轮对话注入时完全相同的 Soul / MEMORY.md 文件。
 * [manual] 为 true 时复盘最近 24 小时且跳过「同一天只跑一次」的去重，供设置页手动触发。
 */
class DreamRunner(private val context: Context) {

    private val app = context.applicationContext
    private val sessionStore = SessionStore(app)
    private val historyIndex = HistoryIndex(app)
    private val memoryEngine = com.qiqi.agent.memory.MemoryEngine(File(app.filesDir, "memory-engine"))

    /** 手动与定时可能瘢上：两路都会先读会话再 save，不互斥会丢掉前一条回顾。 */
    private val lock = Mutex()

    /** 返回给用户的简短回执；模型或配置出错时抛异常交给调用方重试。 */
    suspend fun run(manual: Boolean): String = lock.withLock {
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val dayKey = DreamText.dayKey(now)
        if (!manual && prefs.getString(KEY_LAST_DAY, null) == dayKey) {
            return@withLock "今天的梦境复盘已经跑过了"
        }

        val (provider, model) = fastModel()
            ?: throw DreamNotConfiguredException("先配一个可用的模型")
        val window = if (manual) DreamText.rollingWindow(now) else DreamText.dayWindow(now)
        val label = DreamText.label(if (manual) now else window.first)

        val sessions = sessionStore.listSessions().mapNotNull { sessionStore.load(it.id) }
        val bots = BotStore(app).load()
        val groupStore = com.qiqi.agent.data.GroupStore(app)
        val groups = DreamText.groupSessions(
            sessions = sessions,
            window = window,
            membersOfGroup = { id ->
                groupStore.load().firstOrNull { it.id == id }?.memberIds.orEmpty()
            },
            nameOf = { id -> bots.bots.firstOrNull { it.id == id }?.name.orEmpty() },
        )
        val entries = mutableListOf<DreamText.RecapEntry>()
        val failures = mutableListOf<String>()

        groups.forEach { group ->
            val bot = group.botId?.let { id -> bots.bots.firstOrNull { it.id == id } }
            val name = bot?.name ?: "全局对话"
            val transcript = DreamText.transcript(group.lines)
            val outcome = runCatching {
                recapGroup(group.botId, bot?.memoryEnabled != false, provider, model, transcript)
            }
            outcome.fold(
                onSuccess = { (review, soulUpdated, memoryUpdated) ->
                    entries += DreamText.RecapEntry(
                        botName = name,
                        review = review,
                        messageCount = group.lines.size,
                        soulUpdated = soulUpdated,
                        memoryUpdated = memoryUpdated,
                    )
                },
                onFailure = { failures += "$name：${it.message ?: "提炼失败"}" },
            )
        }

        // 没有对话时只记「今天跑过」，不往会话里灌空回顾，也不弹通知
        if (manual || entries.isNotEmpty()) {
            val recap = DreamText.recapBody(label, entries)
            val saved = writeRecap(now, bots.activeId, recap)
            historyIndex.indexSession(saved)
            TaskNotifier.post(app, notifyTask(), DreamText.notificationSummary(entries), saved.id)
        }
        // 手动跑不占用当天的定时额度，否则用户半夜点一下，凌晨那班就被跳过了
        if (!manual) prefs.edit().putString(KEY_LAST_DAY, dayKey).apply()

        // 全部身份都失败才算这次复盘失败，Worker 才会重试；部分失败仍算成功
        if (entries.isEmpty() && failures.isNotEmpty()) {
            throw IllegalStateException(failures.joinToString("；"))
        }

        return buildList {
            add("复盘 ${entries.size} 个身份、共 ${entries.sumOf { it.messageCount }} 条对话")
            addAll(failures)
        }.joinToString("；")
    }

    /**
     * 一个身份的三次短调用：人格、记忆、给用户的回顾。
     * 单次失败只影响这一组，其余身份照常复盘。
     */
    private suspend fun recapGroup(
        botId: String?,
        memoryEnabled: Boolean,
        provider: ProviderProfile,
        model: String,
        transcript: String,
    ): Triple<List<String>, Boolean, Boolean> {
        var soulUpdated = false
        var memoryUpdated = false

        val soulFile = if (botId == null) {
            File(app.filesDir, "SOUL.md")
        } else {
            BotFiles.soul(app, botId)
        }
        val soulStore = SoulStore(soulFile)
        val current = soulStore.load()
        val soul = Evolution.parseSoulReply(
            ask(provider, model, Evolution.soulPrompt(transcript)),
            current.basedOnTurns + transcript.lines().size,
        )
        if (!soul.isEmpty) {
            soulStore.save(soul)
            soulUpdated = true
        }

        if (memoryEnabled) {
            val memoryFile = if (botId == null) {
                File(app.filesDir, "MEMORY.md")
            } else {
                BotFiles.memory(app, botId)
            }
            val store = MemoryStore(memoryFile)
            val bullets = Evolution.parseMemoryBullets(
                ask(provider, model, Evolution.memoryPrompt(transcript, store.read().content))
            )
            if (bullets.isNotEmpty()) {
                // 用户在复盘期间手改过文件会造成 revision 冲突；重读再合并，不覆盖他的改动
                for (attempt in 0 until 3) {
                    val snapshot = store.read()
                    val merged = Evolution.mergeMemory(snapshot.content, bullets)
                    if (store.write(merged, snapshot.revision).isSuccess) {
                        memoryUpdated = true
                        break
                    }
                }
                // 同一批条目再进记忆引擎：那边有衰减与检索，Markdown 只做长期存档
                val engineScope = botId
                    ?.let { com.qiqi.agent.memory.MemoryScope.Bot(it) }
                    ?: com.qiqi.agent.memory.MemoryScope.Global
                bullets.forEach { bullet ->
                    runCatching {
                        memoryEngine.remember(
                            scope = engineScope,
                            text = bullet,
                            kind = com.qiqi.agent.memory.MemoryItem.KIND_FACT,
                            source = DREAM_SOURCE,
                        )
                    }
                }
            }
        }

        val review = DreamText.cleanReview(
            ask(provider, model, DreamText.reviewPrompt(transcript))
        )
        return Triple(review, soulUpdated, memoryUpdated)
    }

    private suspend fun ask(provider: ProviderProfile, model: String, prompt: String): String {
        val response = ModelClientFactory.create(provider, model).complete(
            messages = listOf(Message.User(prompt)),
            tools = emptyList(),
            params = ModelClientFactory.paramsFor(provider, model),
            sink = null,
        )
        return response.parts.filterIsInstance<ContentPart.Text>().joinToString("") { it.text }
    }

    /** 与 ChatViewModel.fastModel 等价，但从磁盘配置重建，不依赖 ViewModel 状态。 */
    private fun fastModel(): Pair<ProviderProfile, String>? {
        val catalog = ProviderStore(app).load()
        val roles = ModelRolesStore(app).load()
        if (roles.hasFast) {
            val provider = catalog.profiles.firstOrNull { it.id == roles.fastProviderId }
            val model = roles.fastModel
            if (provider != null && model != null && provider.isUsable &&
                provider.modelProfiles.any { it.name == model }
            ) {
                return provider to model
            }
        }
        val provider = catalog.effectiveProvider ?: return null
        val model = catalog.effectiveModel ?: return null
        return provider to model
    }

    /** 固定会话，每次追加一条回顾；归属当前活跃 Bot，抽屉与通知点击才找得到。 */
    private suspend fun writeRecap(now: Long, activeBotId: String?, body: String): StoredSession {
        val existing = sessionStore.load(DreamText.RECAP_SESSION_ID)
        val base = existing ?: StoredSession(
            id = DreamText.RECAP_SESSION_ID,
            title = DreamText.RECAP_SESSION_TITLE,
            createdAt = now,
            updatedAt = now,
            botId = activeBotId,
        )
        return sessionStore.save(
            base.copy(
                messages = base.messages + StoredMessage(
                    role = "assistant",
                    parts = listOf(StoredPart("text", text = body)),
                    taskName = DreamText.RECAP_SESSION_TITLE,
                    at = now,
                ),
                unread = true,
                botId = activeBotId ?: base.botId,
            ),
        )
    }

    private fun notifyTask() = ScheduledTask(
        id = DreamText.RECAP_SESSION_ID,
        name = DreamText.RECAP_SESSION_TITLE,
        prompt = "",
    )

    private companion object {
        const val PREFS = "qiqi_dream"
        const val KEY_LAST_DAY = "last_day"
    }
}
