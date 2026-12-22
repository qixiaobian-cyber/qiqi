package com.qiqi.agent.ui

import com.qiqi.agent.core.model.ContentPart
import com.qiqi.agent.core.model.Message

/**
 * 上下文压缩：把早前对话压成一段摘要，只替换发给模型的历史。
 *
 * 界面上的原文与落盘记录都不动——用户回看时要能看到完整对话，
 * 被裁掉的只是模型这一侧的输入。
 */
internal object ContextCompress {

    const val HEADER = "【此前对话摘要】"
    const val SUMMARY_WATERMARK_VERSION = 1

    /** 保留最近这么多条消息原样，更早的才压。 */
    const val KEEP_MESSAGES = 6

    /** 少于这个数就没有压缩的意义，直接告诉用户不用压。 */
    const val MIN_MESSAGES = 4

    /** 单条消息转写时的截断长度，工具结果往往很长。 */
    private const val PER_MESSAGE_LIMIT = 600

    data class Split(
        val summarized: List<Message>,
        val kept: List<Message>,
        val upTo: Int,
    )

    data class SummaryState(val text: String?, val upTo: Int)

    fun restore(
        summary: String?,
        upTo: Int,
        messageCount: Int,
        watermarkVersion: Int = SUMMARY_WATERMARK_VERSION,
    ): SummaryState =
        if (watermarkVersion == SUMMARY_WATERMARK_VERSION &&
            !summary.isNullOrBlank() && upTo in 1..messageCount
        ) {
            SummaryState(summary, upTo)
        } else {
            SummaryState(null, 0)
        }

    /**
     * 从尾部往前留 [keep] 条，切点必须落在一条 user 消息上：
     * 从中间切会把工具结果和发起它的助手消息分开，provider 会直接拒绝。
     */
    fun split(
        messages: List<Message>,
        keep: Int = KEEP_MESSAGES,
        startIndex: Int = 0,
    ): Split? {
        val start = startIndex.coerceIn(0, messages.size)
        val remaining = messages.subList(start, messages.size)
        if (remaining.size < MIN_MESSAGES + 1) return null
        var boundary = (remaining.size - keep).coerceAtLeast(0)
        while (boundary > 0 && remaining[boundary] !is Message.User) boundary--
        if (boundary <= 0) return null
        val upTo = start + boundary
        return Split(
            summarized = messages.subList(start, upTo).toList(),
            kept = messages.subList(upTo, messages.size).toList(),
            upTo = upTo,
        )
    }

    /** 把一段历史转成给模型看的纯文本。图片不转写，只标个数。 */
    fun transcript(messages: List<Message>, limitPerMessage: Int = PER_MESSAGE_LIMIT): String =
        messages.joinToString("\n\n") { message ->
            val body = when (message) {
                is Message.System -> message.text
                is Message.User -> partsText(message.parts)
                is Message.Assistant -> {
                    val calls = message.toolCalls.joinToString("、") { it.name }
                    listOf(partsText(message.parts), if (calls.isBlank()) "" else "（调用工具：$calls）")
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                }
                is Message.Tool -> message.results.joinToString("\n") { it.content }
            }
            val label = when (message) {
                is Message.System -> "系统"
                is Message.User -> "用户"
                is Message.Assistant -> "助手"
                is Message.Tool -> "工具结果"
            }
            "$label：${body.trim().take(limitPerMessage)}"
        }

    private fun partsText(parts: List<ContentPart>): String {
        val text = parts.filterIsInstance<ContentPart.Text>().joinToString("") { it.text }
        val images = parts.count { it is ContentPart.Image }
        return if (images == 0) text else "$text（附图 $images 张）".trim()
    }

    /**
     * 摘要要接着上一次的摘要写：分多次压缩时，前面几轮的内容不能丢。
     */
    fun summaryPrompt(previous: String?, transcript: String): String = buildString {
        append("把下面这段对话压缩成要点摘要，供之后继续对话时当作背景。要求：\n")
        append("1. 保留事实、结论、用户偏好与约定，以及还没做完的事；\n")
        append("2. 丢掉寒暄、重复内容和工具的原始输出细节；\n")
        append("3. 用第三人称陈述，不要加评价，不要输出标题或解释；\n")
        append("4. 控制在 600 字以内。\n")
        if (!previous.isNullOrBlank()) {
            append("\n已有的摘要（新摘要要覆盖它，并接上后面的对话）：\n")
            append(previous.trim().take(2000))
            append("\n")
        }
        append("\n对话记录：\n")
        append(transcript.take(24_000))
    }

    /** 摘要放在系统提示之后、保留消息之前。系统提示不算进 [upTo]。 */
    fun apply(messages: List<Message>, summary: String?, upTo: Int): List<Message> {
        if (summary.isNullOrBlank() || upTo <= 0) return messages
        val system = messages.takeWhile { it is Message.System }
        val rest = messages.drop(system.size)
        if (upTo > rest.size) return messages
        return system +
            Message.User("$HEADER\n${summary.trim()}") +
            rest.drop(upTo)
    }
}
