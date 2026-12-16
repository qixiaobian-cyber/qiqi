package com.qiqi.agent.data

/**
 * 统计看板的数据。
 *
 * 全部从本地已存的会话算出，不额外记录埋点——埋点要和会话数据保持一致
 * 才有意义，而会话本身就是唯一事实来源。
 */
data class UsageStats(
    val sessionCount: Int = 0,
    val messageCount: Int = 0,
    val userMessageCount: Int = 0,
    val assistantMessageCount: Int = 0,
    val toolCallCount: Int = 0,
    val tokens: Int = 0,
    /** 最近 7 天每天的消息数，从早到晚。 */
    val dailyMessages: List<DayCount> = emptyList(),
    /** 用得最多的工具，按次数降序。 */
    val topTools: List<ToolCount> = emptyList(),
    val firstAt: Long = 0,
    val lastAt: Long = 0,
) {
    val averageMessagesPerSession: Int
        get() = if (sessionCount == 0) 0 else messageCount / sessionCount

    /** 活跃天数：有消息的不同日期数。 */
    val activeDays: Int
        get() = dailyMessages.count { it.count > 0 }
}

data class DayCount(val label: String, val count: Int, val at: Long = 0)

data class ToolCount(val name: String, val count: Int)

/**
 * 把会话列表汇总成统计数据。
 *
 * 纯函数，便于单测：输入会话与「现在」，输出各项指标。
 */
object StatsCalculator {

    /** @param now 当前时间，用来确定「最近 7 天」的范围。测试时可固定。 */
    fun compute(sessions: List<StoredSession>, now: Long = System.currentTimeMillis()): UsageStats {
        if (sessions.isEmpty()) return UsageStats()

        var messages = 0
        var user = 0
        var assistant = 0
        var tools = 0
        var tokens = 0
        var firstAt = Long.MAX_VALUE
        var lastAt = 0L
        val toolCounts = mutableMapOf<String, Int>()
        val dayCounts = mutableMapOf<String, Int>()

        sessions.forEach { session ->
            firstAt = minOf(firstAt, session.createdAt)
            lastAt = maxOf(lastAt, session.updatedAt)

            session.messages.forEach { message ->
                // system 消息是拼出来的上下文，不是用户行为，不计入
                if (message.role == "system") return@forEach

                messages++
                tokens += message.tokens
                when (message.role) {
                    "user" -> user++
                    "assistant" -> assistant++
                }
                message.toolCalls.forEach { call ->
                    tools++
                    toolCounts[call.name] = (toolCounts[call.name] ?: 0) + 1
                }
                if (message.at > 0) {
                    dayCounts[dayKey(message.at)] = (dayCounts[dayKey(message.at)] ?: 0) + 1
                }
            }
        }

        return UsageStats(
            sessionCount = sessions.size,
            messageCount = messages,
            userMessageCount = user,
            assistantMessageCount = assistant,
            toolCallCount = tools,
            tokens = tokens,
            dailyMessages = lastSevenDays(dayCounts, now),
            topTools = toolCounts.entries
                .sortedByDescending { it.value }
                .take(5)
                .map { ToolCount(it.key, it.value) },
            firstAt = if (firstAt == Long.MAX_VALUE) 0 else firstAt,
            lastAt = lastAt,
        )
    }

    private fun dayKey(at: Long): String {
        val date = java.time.Instant.ofEpochMilli(at)
            .atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        return date.toString()
    }

    /** 最近 7 天（含今天）的每日消息数。 */
    private fun lastSevenDays(counts: Map<String, Int>, now: Long): List<DayCount> {
        val zone = java.time.ZoneId.systemDefault()
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return (6 downTo 0).map { offset ->
            val date = today.minusDays(offset.toLong())
            val label = when (offset) {
                0 -> "今天"
                1 -> "昨天"
                else -> "${date.monthValue}/${date.dayOfMonth}"
            }
            DayCount(label, counts[date.toString()] ?: 0)
        }
    }
}
