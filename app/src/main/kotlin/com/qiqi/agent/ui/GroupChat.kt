package com.qiqi.agent.ui

import com.qiqi.agent.core.model.ContentPart
import com.qiqi.agent.core.model.Message
import com.qiqi.agent.core.model.ToolCall

/**
 * 群聊的发言编排。
 *
 * 三种模式：
 * - [ALL] 用户发一条，成员按顺序逐个回复，后面的能看到前面说过什么。
 * - [MENTION] 只有被 @ 到的成员回复；谁都没 @ 就没人回。
 * - [ROTATE] 每轮只让一个成员回，下次换下一个。
 *
 * 这里只做纯计算，不碰状态：输入成员、消息文本、游标，输出这一轮该谁说话、游标走到哪。
 */
enum class GroupReplyMode(val id: String, val label: String, val hint: String) {
    ALL("all", "全员依次回复", "每个成员各回一次，后发言的能看到前一个人说了什么"),
    MENTION("mention", "只回被 @ 的", "只有 @ 到的成员回复，不 @ 就没人说话"),
    ROTATE("rotate", "轮流发言", "每轮只回一个成员，下一条换下一个");

    companion object {
        fun of(id: String?): GroupReplyMode =
            entries.firstOrNull { it.id == id } ?: ALL
    }
}

/** 这一轮该发言的成员 id，顺序即发言顺序；[nextCursor] 供 ROTATE 记到会话里。 */
data class TurnPlan(
    val speakers: List<String>,
    val nextCursor: Int,
)

/**
 * 算出这一轮谁说话。
 *
 * [members] 是群成员 id；[text] 是用户这条消息；[cursor] 是 ROTATE 的游标。
 * 成员为空返回空计划——调用方按单聊处理。
 */
fun planTurn(
    mode: GroupReplyMode,
    members: List<String>,
    text: String,
    cursor: Int,
    names: Map<String, String> = emptyMap(),
): TurnPlan {
    if (members.isEmpty()) return TurnPlan(emptyList(), cursor)
    return when (mode) {
        GroupReplyMode.ALL -> TurnPlan(members, cursor)

        GroupReplyMode.MENTION -> {
            val hit = members.filter { mentions(it, text, names) }
            TurnPlan(hit, cursor)
        }

        GroupReplyMode.ROTATE -> {
            val index = if (cursor >= 0) cursor % members.size else 0
            TurnPlan(listOf(members[index]), (index + 1) % members.size)
        }
    }
}

/**
 * 判断 [text] 里有没有 @ 到 [botId]。
 *
 * 名字从消息里的 `@xxx` 里取，调用方得先把成员名字喂进来，所以这里只做
 * 「给定候选名字，是否被 @」的匹配；[names] 是「id → 名字」。
 */
fun mentions(botId: String, text: String, names: Map<String, String> = emptyMap()): Boolean {
    val name = names[botId].orEmpty()
    if (name.isNotBlank() && text.contains("@$name")) return true
    // 也允许直接 @id，方便成员改名后仍然能点到
    return text.contains("@$botId")
}

/**
 * 把共享历史整理成某只 Bot 视角的输入。
 *
 * 群里所有发言共用一份历史，但别的 Bot 说的话在协议里不能当成「自己说的」，
 * 否则它会以为自己刚才讲过那些内容。所以别人的发言改写成 user 消息并带上名字，
 * 它们发起的工具调用与结果一并丢掉——那些是另一个执行体的事，混进来只会干扰。
 */
fun groupHistoryFor(
    source: List<Message>,
    selfId: String?,
    nameOf: (String) -> String,
): List<Message> {
    val out = mutableListOf<Message>()
    // 被丢弃的 assistant 消息里出现过的 callId，用来跳过它们的工具结果
    var droppedCalls = emptySet<String>()
    for (message in source) {
        when (message) {
            is Message.Assistant -> {
                val author = message.authorId
                if (author == null || author == selfId) {
                    out += message
                    droppedCalls = emptySet()
                    continue
                }
                val body = message.parts
                    .filterIsInstance<ContentPart.Text>()
                    .joinToString("") { it.text }
                    .trim()
                if (body.isNotEmpty()) {
                    out += Message.User("【${nameOf(author)}】$body")
                }
                droppedCalls = message.toolCalls.map(ToolCall::id).toSet()
            }

            is Message.Tool ->
                if (message.results.none { it.callId in droppedCalls }) out += message

            else -> {
                out += message
                droppedCalls = emptySet()
            }
        }
    }
    return out
}

/**
 * 历史里每条 assistant 消息对应哪个 Bot。
 *
 * 落盘的历史不带作者（那只在界面上用），所以重开会话时按顺序把助手消息
 * 与界面上的机器人消息对齐，拿它们的作者补回来。
 */
fun attachAuthors(
    history: List<Message>,
    authorsInOrder: List<String?>,
): List<Message> {
    var cursor = 0
    return history.map { message ->
        if (message !is Message.Assistant) {
            message
        } else {
            val author = authorsInOrder.getOrNull(cursor)
            cursor++
            if (author.isNullOrBlank()) message else message.copy(authorId = author)
        }
    }
}
