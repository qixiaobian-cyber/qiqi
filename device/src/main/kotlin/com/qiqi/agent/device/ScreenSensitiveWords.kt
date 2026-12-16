package com.qiqi.agent.device

/**
 * 屏幕敏感词表。
 *
 * 点击/输入的目标元素文本命中这些词时，说明这个动作很可能在支付、下单、
 * 发消息或删除——每次都必须单独确认，任何会话级授权都不覆盖。
 *
 * 刻意保持具体：「支付」单独一个词会误伤应用名「支付宝」，所以只收
 * 按钮上真正出现的完整短语；应用名作为元素 label 的一部分时也不会命中
 * （「支付宝」不含表中的任何词）。
 */
object ScreenSensitiveWords {
    val words: List<String> = listOf(
        "确认支付",
        "立即支付",
        "确认付款",
        "立即付款",
        "付款",
        "转账",
        "确认订单",
        "提交订单",
        "立即购买",
        "确认下单",
        "发送",
        "删除",
        "注销",
        "解绑",
        "支付",
        "同意并继续",
        "立即开通",
        "续费",
        "pay now",
        "confirm payment",
        "purchase",
        "transfer",
        "place order",
        "delete",
    )

    /** 元素文本是否命中。大小写不敏感。 */
    fun match(label: String): String? {
        if (label.isBlank()) return null
        val lower = label.lowercase()
        return words.firstOrNull { lower.contains(it.lowercase()) }
    }
}
