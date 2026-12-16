package com.qiqi.agent.ui

import java.util.Locale

/** 上下文占用的分项。token 数是估算，不是真实 tokenizer 的结果。 */
enum class ContextKind(val label: String, val color: Long) {
    MESSAGES("消息", 0xFF3B82F6),
    TOOLS("系统工具", 0xFFF97316),
    SKILLS("技能", 0xFFF5B301),
    PROMPT("系统提示词", 0xFF9AA0A6),
    MEMORY("记忆文件", 0xFFA855F7),
    BOT("Bot 目录", 0xFFEC4899),
}

data class ContextSegment(val kind: ContextKind, val tokens: Int)

/** 进度条上的一段：预留与剩余不是分项，单独画。 */
data class ContextBar(val color: Long, val weight: Int)

/**
 * 一次请求的上下文占用。
 *
 * [reserve] 是留给自动压缩的空间，固定按窗口的 [RESERVE_RATIO] 预留：
 * 等真到顶了再裁历史，模型会先看到一段被硬切掉的对话，效果比提前留出余量差得多。
 */
data class ContextUsage(
    val segments: List<ContextSegment>,
    val window: Int,
    val reserve: Int = (window * RESERVE_RATIO).toInt(),
) {
    val used: Int get() = segments.sumOf { it.tokens }

    val remaining: Int get() = (window - used - reserve).coerceAtLeast(0)

    val ratio: Float get() = if (window <= 0) 0f else (used.toFloat() / window).coerceIn(0f, 1f)

    val percent: Float get() = ratio * 100f

    /** 工具清单是运行时拼出来的，重开面板时没有 registry 可用，只能沿用上一轮的值。 */
    val toolTokens: Int get() = tokensOf(ContextKind.TOOLS)

    fun tokensOf(kind: ContextKind): Int =
        segments.firstOrNull { it.kind == kind }?.tokens ?: 0

    fun percentOf(tokens: Int): Float =
        if (window <= 0) 0f else tokens * 100f / window

    fun bars(): List<ContextBar> = buildList {
        segments.forEach { add(ContextBar(it.kind.color, it.tokens)) }
        add(ContextBar(RESERVE_COLOR, reserve))
        add(ContextBar(REMAINING_COLOR, remaining))
    }

    companion object {
        /** 模型没填上下文长度时按这个算，是主流大模型的常见值。 */
        const val DEFAULT_CONTEXT_WINDOW = 128_000

        const val RESERVE_RATIO = 0.25f

        const val RESERVE_COLOR = 0xFF4B5563

        const val REMAINING_COLOR = 0xFFE5E1D6
    }
}

/**
 * 粗估一段文本的 token 数。
 *
 * 中日韩字符基本一字符一 token，拉丁文约四字符一 token。算得不准无所谓——
 * 这个数字只用来提示用户还剩多少空间，多一点少一点不影响请求。
 */
fun estimateTokens(text: String): Int {
    if (text.isEmpty()) return 0
    var cjk = 0
    var other = 0
    for (ch in text) {
        if (ch.code >= 0x2E80) cjk++ else other++
    }
    return cjk + (other + 3) / 4
}

/** 59.6K / 1M / 302：小数目直接给原值，大数目才压缩。 */
fun formatTokenCount(tokens: Int): String = when {
    tokens < 1_000 -> tokens.toString()
    tokens < 1_000_000 -> String.format(Locale.US, "%.1fK", tokens / 1000.0)
    else -> {
        val millions = tokens / 1_000_000.0
        if (kotlin.math.abs(millions - Math.round(millions)) < 0.05f) {
            String.format(Locale.US, "%.0fM", millions)
        } else {
            String.format(Locale.US, "%.1fM", millions)
        }
    }
}

fun formatPercent(percent: Float): String = String.format(Locale.US, "%.1f%%", percent)
