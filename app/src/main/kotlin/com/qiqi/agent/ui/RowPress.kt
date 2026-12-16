package com.qiqi.agent.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/**
 * 列表行的点击入口。
 *
 * 不再叠任何按下效果：涟漪在暖米色底上是一层灰，按下墨色更是把整行蒙住，
 * 两者都让界面显脏。点击反馈交给页面跳转和状态变化。
 */
@Composable
fun Modifier.rowPress(onClick: () -> Unit): Modifier = this.clickable(
    interactionSource = remember { MutableInteractionSource() },
    indication = null,
    onClick = onClick,
)
