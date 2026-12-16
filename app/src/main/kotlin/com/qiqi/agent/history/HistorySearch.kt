package com.qiqi.agent.history

/**
 * 历史检索的纯文本逻辑：归一化、LIKE 模式、片段截取、说话人。
 *
 * 从工具里拆出来是为了能直接测——SQLite 那一层跑不到 JVM 单测里，
 * 但真正容易出错的是这里的转义与截取边界。
 */
object HistorySearch {

    /** 最多回看的上下文：片段前面留 40 字、后面留 60 字。 */
    private const val BEFORE = 40
    private const val AFTER = 60

    /**
     * 建索引用的小写归一化。
     *
     * 中文没有词边界，FTS 的分词在中文上会把整句当一个词，子串根本命中不了；
     * 这里统一转小写后走 LIKE，中英文都是子串匹配，行为可预期。
     */
    fun normalize(text: String): String = text.lowercase()

    /**
     * 把关键词包成 LIKE 模式，并转义 % _ \ 三个通配/转义字符。
     * 需要配合 `LIKE ? ESCAPE '\'` 使用。
     */
    fun likePattern(query: String): String {
        val escaped = query.lowercase()
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        return "%$escaped%"
    }

    /** 消息在结果里怎么称呼说话人。 */
    fun speaker(role: String): String = when (role) {
        "user" -> "用户"
        "assistant" -> "Bot"
        else -> "工具"
    }

    /**
     * 取命中位置周围的一段，两端用省略号标出被截断。
     *
     * [lowercase] 用来做大小写无关的定位；找不到时退回从开头截。
     */
    fun snippet(text: String, query: String): String {
        val flat = text.replace("\n", " ").trim()
        val at = flat.indexOf(query, ignoreCase = true)
        if (at < 0) return flat.take(BEFORE + AFTER) + if (flat.length > BEFORE + AFTER) "…" else ""
        val start = (at - BEFORE).coerceAtLeast(0)
        val end = (at + query.length + AFTER).coerceAtMost(flat.length)
        val body = flat.substring(start, end).trim()
        return (if (start > 0) "…" else "") + body + (if (end < flat.length) "…" else "")
    }
}
