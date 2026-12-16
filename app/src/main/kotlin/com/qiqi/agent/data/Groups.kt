package com.qiqi.agent.data

import android.content.Context
import com.qiqi.agent.ui.GroupReplyMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 一个群聊：一组 Bot 的固定组合。
 *
 * 群聊和 Bot 一样是一个「所有者」，下面可以有很多个会话——「跟这几位聊工作」
 * 与「跟这几位瞎扯」是两条对话，但成员和发言方式是一套。
 */
@Serializable
data class Group(
    val id: String,
    val name: String = "群聊",
    val memberIds: List<String> = emptyList(),
    /** all / mention / rotate。 */
    val replyMode: String = GroupReplyMode.ALL.id,
    /** ROTATE 模式下一轮轮到第几个成员。 */
    val rotateCursor: Int = 0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    val mode: GroupReplyMode get() = GroupReplyMode.of(replyMode)
}

/** 群聊列表存一个 JSON 文件；数据量很小，不值得拆文件。 */
class GroupStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, "groups.json")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    fun load(): List<Group> = runCatching {
        if (!file.exists()) return emptyList()
        json.decodeFromString<List<Group>>(file.readText())
    }.getOrElse { emptyList() }

    fun save(groups: List<Group>) {
        file.writeText(
            json.encodeToString(kotlinx.serialization.builtins.ListSerializer(Group.serializer()), groups),
        )
    }

    fun upsert(group: Group): List<Group> {
        val current = load().filterNot { it.id == group.id } + group
        val sorted = current.sortedByDescending { it.updatedAt }
        save(sorted)
        return sorted
    }

    fun delete(id: String): List<Group> {
        val left = load().filterNot { it.id == id }
        save(left)
        return left
    }

    /** 只改游标：群聊每轮都会动它，别顺手覆盖成员与名字。 */
    fun setRotateCursor(id: String, cursor: Int): List<Group> {
        val current = load()
        val target = current.firstOrNull { it.id == id } ?: return current
        if (target.rotateCursor == cursor) return current
        return upsert(target.copy(rotateCursor = cursor))
    }
}

/**
 * 旧版本把群聊成员存在会话上（v1.9.66）。
 *
 * 现在群聊是独立实体、一个群可以挂多个会话，成员必须搬到 [Group] 里。
 * 这里只读一次：老会话里 memberIds 有两个以上、且还没有 groupId 的，按会话 id 建群。
 */
internal object GroupMigration {

    /** 老会话里跟群聊有关的那几个字段；现在 [StoredSession] 已经不带了。 */
    @Serializable
    private data class LegacySession(
        val id: String,
        val title: String = "新对话",
        val memberIds: List<String> = emptyList(),
        val replyMode: String = "all",
        val rotateCursor: Int = 0,
        val updatedAt: Long = 0L,
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    suspend fun run(context: Context, store: SessionStore, groupStore: GroupStore) =
        withContext(Dispatchers.IO) {
            val dir = File(context.applicationContext.filesDir, "sessions")
            val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") && f.name != "index.json" }
                ?: return@withContext
            val groups = groupStore.load().toMutableList()
            var changed = false
            files.forEach { file ->
                val legacy = runCatching {
                    json.decodeFromString(LegacySession.serializer(), file.readText())
                }.getOrNull() ?: return@forEach
                if (legacy.memberIds.size < 2) return@forEach
                val session = store.load(legacy.id) ?: return@forEach
                if (session.groupId != null) return@forEach
                val groupId = legacy.id
                if (groups.none { it.id == groupId }) {
                    groups += Group(
                        id = groupId,
                        name = legacy.title.ifBlank { "群聊" },
                        memberIds = legacy.memberIds,
                        replyMode = legacy.replyMode,
                        rotateCursor = legacy.rotateCursor,
                        createdAt = session.createdAt,
                        updatedAt = legacy.updatedAt,
                    )
                }
                store.save(session.copy(groupId = groupId))
                changed = true
            }
            if (changed) groupStore.save(groups.sortedByDescending { it.updatedAt })
        }
}
