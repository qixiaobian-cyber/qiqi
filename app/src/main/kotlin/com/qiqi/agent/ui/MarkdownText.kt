package com.qiqi.agent.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

/**
 * 行内 Markdown：只处理 `**粗体**` 与 `` `代码` ``。
 *
 * 不做完整 Markdown——列表、标题、链接在对话里很少见，真要做就得引一个库，
 * 而这里 90% 的收益来自「别把星号原样显示出来」。
 * 两个标记都成对出现才生效，落单的星号保持原样，避免把 `2 * 3 * 4` 吃掉。
 */
object MarkdownText {

    fun render(text: String): AnnotatedString = buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("**", i) -> {
                    val close = text.indexOf("**", i + 2)
                    if (close > i + 2) {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                            append(text.substring(i + 2, close))
                        }
                        i = close + 2
                    } else {
                        append(text[i])
                        i++
                    }
                }

                text[i] == '`' -> {
                    val close = text.indexOf('`', i + 1)
                    if (close > i + 1) {
                        withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) {
                            append(text.substring(i + 1, close))
                        }
                        i = close + 1
                    } else {
                        append(text[i])
                        i++
                    }
                }

                else -> {
                    append(text[i])
                    i++
                }
            }
        }
    }
}
