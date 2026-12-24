package com.qiqi.agent.data

import android.content.Context
import com.qiqi.agent.core.model.ContentPart
import com.qiqi.agent.core.model.Message
import com.qiqi.agent.core.model.ToolCall
import com.qiqi.agent.core.model.ToolResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class StoredPart(
    val type: String,
    val text: String? = null,
    val dataUrl: String? = null,
)

@Serializable
data class StoredAttachment(
    val name: String,
    val path: String,
)

@Serializable
data class StoredToolCall(
    val id: String,
    val name: String,
    val arguments: String,
    val step: String = "",
)

@Serializable
data class StoredToolResult(
    val callId: String,
    val content: String,
    val isError: Boolean = false,
    /** 工具名与参数只用于界面展示，重开会话后仍能正确分组。 */
    val name: String = "",
    val arguments: String = "",
    val step: String = "",
)

@Serializable
data class StoredMessage(
    /** system / user / assistant / tool */
    val role: String,
    val parts: List<StoredPart> = emptyList(),
    val toolCalls: List<StoredToolCall> = emptyList(),
    val toolResults: List<StoredToolResult> = emptyList(),
    /** 这条消息是定时任务跑出来的，值是任务名。界面据此显示任务卡片头部。 */
    val taskName: String? = null,
    /** 这一轮的 token 用量，用于重开会话后仍能显示操作栏右侧的数字。 */
    val tokens: Int = 0,
    /** 产生时间，用于时间分隔。旧数据缺失时为 0，界面会跳过。 */
    val at: Long = 0,
    /** 工具调用的参数，与 toolResults 按下标对应。 */
    val toolArguments: String = "",
    /** 思考过程。 */
    val reasoning: String = "",
    /** 思考耗时（毫秒），用于「思考完成（耗时 x 秒）」。 */
    val reasoningMs: Long = 0,
    /** 群聊里这条助手消息是哪个 Bot 说的。 */
    val author: String? = null,
    /** 用户消息引用的原文（「说话人：内容」）。 */
    val quote: String? = null,
    val displayText: String? = null,
    val inputText: String? = null,
    val conversationRefs: List<ConversationRef> = emptyList(),
    /** 用户这条消息带的非图片附件，重开会话后仍能显示卡片并打开。 */
    val attachments: List<StoredAttachment> = emptyList(),
)

@Serializable
data class StoredSession(
    val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val messages: List<StoredMessage> = emptyList(),
    /** 置顶会话排在最前，不参与日期分组。 */
    val pinned: Boolean = false,
    /** 有没看过的回复（定时任务、或不在聊天页时跑完的一轮）。 */
    val unread: Boolean = false,
    /** 这个会话属于哪个 Bot，切换面板据此标未读。 */
    val botId: String? = null,
    /** 计划模式：只做只读调研，不给写类工具。 */
    val planMode: Boolean = false,
    /** 本会话目标，写进系统提示。 */
    val goal: String? = null,
    /** 早前对话压缩成的摘要：只替换发给模型的历史，界面仍显示原文。 */
    val contextSummary: String? = null,
    /** 已经压进摘要的前多少条消息（不含系统提示）。 */
    val summaryUpTo: Int = 0,
    val summaryWatermarkVersion: Int = 0,
    /** 群聊会话属于哪个群；null 表示单聊。 */
    val groupId: String? = null,
) {
    val isGroup: Boolean get() = groupId != null
}

/** 会话按时间分组，与 BotHub 的抽屉一致。 */
enum class SessionGroup(val label: String) {
    PINNED("已置顶"),
    TODAY("今天"),
    YESTERDAY("昨天"),
    LAST_7_DAYS("7 天内"),
    LAST_30_DAYS("30 天内"),
    EARLIER("更早"),
}

fun StoredSession.group(now: Long = System.currentTimeMillis()): SessionGroup {
    if (pinned) return SessionGroup.PINNED
    val dayMs = 24L * 60 * 60 * 1000
    // 按设备本地时区计算当天零点，跨时区不会分错组
    val zone = java.util.TimeZone.getDefault()
    val startOfToday = now - (now + zone.getOffset(now)) % dayMs
    return when {
        updatedAt >= startOfToday -> SessionGroup.TODAY
        updatedAt >= startOfToday - dayMs -> SessionGroup.YESTERDAY
        updatedAt >= startOfToday - 7 * dayMs -> SessionGroup.LAST_7_DAYS
        updatedAt >= startOfToday - 30 * dayMs -> SessionGroup.LAST_30_DAYS
        else -> SessionGroup.EARLIER
    }
}

/** 会话仓库：每个会话一个 JSON 文件，索引另存一份，避免列表页读全部正文。 */
class SessionStore(context: Context) {

    private val dir = File(context.filesDir, "sessions").apply { mkdirs() }
    private val indexFile = File(dir, "index.json")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    suspend fun listSessions(): List<StoredSession> = withContext(Dispatchers.IO) {
        if (!indexFile.exists()) return@withContext emptyList()
        runCatching {
            json.decodeFromString<List<StoredSession>>(indexFile.readText())
        }.getOrElse { emptyList() }
            .sortedByDescending { it.updatedAt }
    }

    /**
     * 同步读取一个会话。只在 ViewModel 初始化时用：那时要赶在第一帧之前
     * 把上次的会话拿到，用协程会先渲染一帧空白。
     */
    fun loadNow(id: String): StoredSession? {
        val file = File(dir, "$id.json")
        if (!file.exists()) return null
        return runCatching { json.decodeFromString<StoredSession>(file.readText()) }.getOrNull()
    }

    suspend fun load(id: String): StoredSession? = withContext(Dispatchers.IO) {
        val file = File(dir, "$id.json")
        if (!file.exists()) return@withContext null
        runCatching { json.decodeFromString<StoredSession>(file.readText()) }.getOrNull()
    }

    suspend fun save(session: StoredSession): StoredSession = withContext(Dispatchers.IO) {
        val updated = session.copy(updatedAt = System.currentTimeMillis())
        File(dir, "${session.id}.json").writeText(json.encodeToString(StoredSession.serializer(), updated))
        upsertIndex(updated)
        updated
    }

    suspend fun create(
        title: String = "新对话",
        botId: String? = null,
        groupId: String? = null,
    ): StoredSession = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val session = StoredSession(
            id = UUID.randomUUID().toString(),
            title = title,
            createdAt = now,
            updatedAt = now,
            botId = botId,
            groupId = groupId,
        )
        File(dir, "${session.id}.json").writeText(json.encodeToString(StoredSession.serializer(), session))
        upsertIndex(session)
        session
    }

    /** 改名：不动 updatedAt，不然随手改个名字就把它顶到最前。 */
    suspend fun rename(id: String, title: String): List<StoredSession> = withContext(Dispatchers.IO) {
        val session = load(id) ?: return@withContext listSessions()
        val updated = session.copy(title = title)
        File(dir, "$id.json").writeText(json.encodeToString(StoredSession.serializer(), updated))
        upsertIndex(updated)
        listSessions()
    }

    /** 切换置顶。返回更新后的完整列表，供界面直接刷新。 */
    suspend fun setPinned(id: String, pinned: Boolean): List<StoredSession> = withContext(Dispatchers.IO) {
        val session = load(id) ?: return@withContext listSessions()
        save(session.copy(pinned = pinned))
        listSessions()
    }

    /**
     * 改未读标记。不动 updatedAt：标已读不该把老会话顶到最前。
     * [botId] 只在标未读时传，用来记住这条新消息是哪个 Bot 说的。
     */
    suspend fun setUnread(id: String, unread: Boolean, botId: String? = null) =
        withContext(Dispatchers.IO) {
            val session = load(id) ?: return@withContext
            val owner = botId ?: session.botId
            if (session.unread == unread && session.botId == owner) return@withContext
            val updated = session.copy(unread = unread, botId = owner)
            File(dir, "$id.json").writeText(
                json.encodeToString(StoredSession.serializer(), updated),
            )
            upsertIndex(updated)
        }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        File(dir, "$id.json").delete()
        val index = listSessions().filterNot { it.id == id }
        indexFile.writeText(json.encodeToString(kotlinx.serialization.builtins.ListSerializer(StoredSession.serializer()), index))
    }

    private fun upsertIndex(session: StoredSession) {
        val current = if (indexFile.exists()) {
            runCatching {
                json.decodeFromString<List<StoredSession>>(indexFile.readText())
            }.getOrElse { emptyList() }
        } else {
            emptyList()
        }
        // 索引只保留元数据，不带 messages，避免列表页把正文全读进内存
        val slim = current.filterNot { it.id == session.id } + session.copy(messages = emptyList())
        indexFile.writeText(
            json.encodeToString(
                kotlinx.serialization.builtins.ListSerializer(StoredSession.serializer()),
                slim.sortedByDescending { it.updatedAt },
            )
        )
    }
}

// ---- 领域模型与存储模型互转 ----

fun Message.toStored(): StoredMessage = when (this) {
    is Message.System -> StoredMessage(role = "system", parts = listOf(StoredPart("text", text = text)))
    is Message.User -> StoredMessage(role = "user", parts = parts.map { it.toStored() })
    is Message.Assistant -> StoredMessage(
        role = "assistant",
        parts = parts.map { it.toStored() },
        toolCalls = toolCalls.map { StoredToolCall(it.id, it.name, it.arguments, it.step) },
        author = authorId,
        reasoning = reasoning.orEmpty(),
    )
    is Message.Tool -> StoredMessage(
        role = "tool",
        toolResults = results.map { StoredToolResult(it.callId, it.content, it.isError) },
    )
}

fun StoredMessage.toDomain(): Message = when (role) {
    "system" -> Message.System(parts.joinToString("") { it.text.orEmpty() })
    "user" -> Message.User(parts.map { it.toDomain() })
    "assistant" -> Message.Assistant(
        parts = parts.map { it.toDomain() },
        toolCalls = toolCalls.map { ToolCall(it.id, it.name, it.arguments, it.step) },
        authorId = author,
        reasoning = reasoning.takeIf { it.isNotBlank() },
    )
    "tool" -> Message.Tool(toolResults.map { ToolResult(it.callId, it.content, it.isError) })
    else -> Message.User(parts.joinToString("") { it.text.orEmpty() })
}

private fun ContentPart.toStored(): StoredPart = when (this) {
    is ContentPart.Text -> StoredPart("text", text = text)
    is ContentPart.Image -> StoredPart("image", dataUrl = dataUrl)
}

private fun StoredPart.toDomain(): ContentPart = when (type) {
    "image" -> ContentPart.Image(dataUrl.orEmpty())
    else -> ContentPart.Text(text.orEmpty())
}
