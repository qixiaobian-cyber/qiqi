package com.qiqi.agent.dream

import com.qiqi.agent.data.StoredMessage
import com.qiqi.agent.data.StoredSession
import java.time.Instant
import java.time.ZoneId

/**
 * 梦境复盘的纯文本层。
 *
 * 只做「选哪些对话、怎么拼给模型、怎么写回给用户」这三件事，不碰 Context、
 * 不调模型、不落盘，因此可以在 JVM 单测里覆盖时间窗口与分组逻辑。
 */
object DreamText {

    const val RECAP_SESSION_ID = "qiqi_dream_recap"
    const val RECAP_SESSION_TITLE = "梦境复盘"

    /** 每组最多喂给模型多少条消息，避免长会话把快模型的上下文吃光。 */
    const val LINES_PER_GROUP = 40

    /** 单次提示词的字符上限。 */
    const val TRANSCRIPT_LIMIT = 6000

    /** 每天几点跑。凌晨跑完，用户起床就能看到。 */
    const val DREAM_HOUR = 3

    /** 复盘会话固定归属当前活跃 Bot，抽屉里才找得到。 */
    data class DreamGroup(
        val botId: String?,
        val lines: List<String>,
        val sessionTitles: List<String>,
    )

    /** 一个身份的复盘结果，用来拼用户可读的回顾。 */
    data class RecapEntry(
        val botName: String,
        val review: List<String>,
        val messageCount: Int,
        val soulUpdated: Boolean,
        val memoryUpdated: Boolean,
    )

    /** 昨天的自然日窗口 [start, end)，按本地时区切分。 */
    fun dayWindow(now: Long, zone: ZoneId = ZoneId.systemDefault()): LongRange {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start = today.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = today.atStartOfDay(zone).toInstant().toEpochMilli()
        return start until end
    }

    /** 手动触发用最近 [hours] 小时，而不是自然日：当天刚聊完也能立刻复盘。 */
    fun rollingWindow(now: Long, hours: Long = 24): LongRange =
        (now - hours * 3_600_000L) until now

    /** 同一自然日的标记，供后台任务去重。 */
    fun dayKey(now: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString()

    /** 下一次凌晨的延迟毫秒数。用日历推算，跨夏令时不会漂移。 */
    fun nextRunDelay(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        var date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        var target = date.atTime(DREAM_HOUR, 0).atZone(zone).toInstant().toEpochMilli()
        if (target <= now) {
            date = date.plusDays(1)
            target = date.atTime(DREAM_HOUR, 0).atZone(zone).toInstant().toEpochMilli()
        }
        return target - now
    }

    /** 回顾标题里的日期。只拼数字，不依赖设备语言与格式化器。 */
    fun label(startMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val date = Instant.ofEpochMilli(startMillis).atZone(zone).toLocalDate()
        return "${date.monthValue}月${date.dayOfMonth}日"
    }

    /** 老数据的消息没有 at，退回会话最后更新时间。 */
    fun messageAt(message: StoredMessage, session: StoredSession): Long =
        if (message.at > 0) message.at else session.updatedAt

    /** 只取人能读懂的 user / assistant 文本。 */
    fun messageLine(message: StoredMessage, speaker: String? = null): String? {
        if (message.role != "user" && message.role != "assistant") return null
        val text = message.parts.mapNotNull { it.text }.joinToString("").trim()
        if (text.isBlank()) return null
        val who = when {
            message.role == "user" -> "用户"
            // 群聊里得写名字，否则复盘会把几个人说的话记成同一个人
            !speaker.isNullOrBlank() -> speaker
            else -> "七七"
        }
        return "$who：" + text
    }

    /**
     * 按会话所属 Bot 分组，只保留窗口内的消息。
     *
     * 复盘会话自身要排除，否则每天都会把昨天的回顾再喂给模型，越滚越长。
     * 会话按 updatedAt 从旧到新排，组内消息按时间从旧到新排。
     */
    fun groupSessions(
        sessions: List<StoredSession>,
        window: LongRange,
        /** 群成员：[groupId] → 成员 id；群聊会话按成员分发到各自的复盘里。 */
        membersOfGroup: (String) -> List<String> = { emptyList() },
        /** 发言人 id → 名字，只为让群聊的回顾里能分清谁说的。 */
        nameOf: (String) -> String = { "" },
    ): List<DreamGroup> {
        val buckets = linkedMapOf<String?, MutableGroup>()
        sessions
            .filter { it.id != RECAP_SESSION_ID }
            .sortedBy { it.updatedAt }
            .forEach { session ->
                val inWindow = session.messages
                    .map { message -> messageAt(message, session) to message }
                    .filter { (at, _) -> at in window }
                    .sortedBy { it.first }
                val lines = inWindow.mapNotNull { (_, message) ->
                    messageLine(message, message.author?.let { nameOf(it) })
                }
                if (lines.isEmpty()) return@forEach
                // 群聊没有单一归属：谁参与过就进谁的复盘，否则群里的对话没人记得
                val owners = session.groupId
                    ?.let { id -> membersOfGroup(id) }
                    ?.takeIf { it.isNotEmpty() }
                    ?: listOf(session.botId)
                owners.forEach { owner ->
                    val bucket = buckets.getOrPut(owner) { MutableGroup() }
                    bucket.lines += lines
                    if (session.title !in bucket.sessionTitles) {
                        bucket.sessionTitles += session.title
                    }
                }
            }
        return buckets.map { (botId, bucket) ->
            DreamGroup(botId, bucket.lines, bucket.sessionTitles)
        }
    }

    private class MutableGroup {
        val lines = mutableListOf<String>()
        val sessionTitles = mutableListOf<String>()
    }

    /** 实际会喂给模型的行：只保留最近的若干条。 */
    fun transcriptLines(lines: List<String>): List<String> = lines.takeLast(LINES_PER_GROUP)

    /** 从尾部截字符，保证丢掉的是更早的对话而不是最新的。 */
    fun transcript(lines: List<String>): String {
        val joined = transcriptLines(lines).joinToString("\n")
        return if (joined.length <= TRANSCRIPT_LIMIT) joined else joined.takeLast(TRANSCRIPT_LIMIT)
    }

    /** 提炼昨日回顾的提示词。刻意只输出短列表，便于落进会话与通知。 */
    fun reviewPrompt(transcript: String): String = """
        把下面这段对话整理成一份简短复盘，供用户第二天回看。
        只写：主要聊了什么、有哪些还没完成的约定或待办、值得留意的一句话。
        输出 2-4 条短句，每条以「- 」开头，不要写标题、不要复述对话原文、不要寒暄。
        没有实质内容就只输出「- （无）」。

        对话：
        $transcript
    """.trimIndent()

    /** 模型常带出标题、代码块和解释文字，这里只留列表行。 */
    fun cleanReview(text: String): List<String> {
        val ignored = setOf("（无）", "(无)", "无", "（无内容）")
        return text.lines()
            .map { it.trim() }
            .filter { it.startsWith("-") || it.startsWith("•") }
            .map { it.removePrefix("-").removePrefix("•").trim() }
            .filter { it.isNotBlank() && it !in ignored }
            .distinct()
            .take(6)
            .map { if (it.length > 120) it.take(120) + "…" else it }
    }

    /** 写进「梦境复盘」会话的那条消息。无对话时给手动触发一个明确回执。 */
    fun recapBody(label: String, entries: List<RecapEntry>): String = buildString {
        appendLine("$label · $RECAP_SESSION_TITLE")
        appendLine()
        if (entries.isEmpty()) {
            appendLine("这段时间内没有新的对话，没有可沉淀的内容。")
            return@buildString
        }
        entries.forEach { entry ->
            appendLine("【${entry.botName}】${entry.messageCount} 条对话")
            if (entry.review.isEmpty()) {
                appendLine("- 这次没有整理出要点")
            } else {
                entry.review.forEach { appendLine("- $it") }
            }
            val updates = buildList {
                if (entry.soulUpdated) add("人格已更新")
                if (entry.memoryUpdated) add("记忆已更新")
            }
            if (updates.isNotEmpty()) appendLine(updates.joinToString(" · "))
            appendLine()
        }
    }.trimEnd()

    /** 通知里只放一句话，长回顾落在会话里。 */
    fun notificationSummary(entries: List<RecapEntry>): String =
        if (entries.isEmpty()) {
            "这段时间内没有新的对话，没有可沉淀的内容。"
        } else {
            "复盘了 ${entries.size} 个身份、共 ${entries.sumOf { it.messageCount }} 条对话，" +
                "结果已写进「$RECAP_SESSION_TITLE」会话。"
        }
}
