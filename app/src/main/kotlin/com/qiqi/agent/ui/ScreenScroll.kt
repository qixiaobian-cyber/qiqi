package com.qiqi.agent.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState

/**
 * 页面滚动位置。
 *
 * `rememberScrollState()` 的状态跟着页面组合走：离开页面就没了，返回时回到顶部。
 * 这里按 key 把滚动状态留在进程里，返回上一页时接着原来的位置。
 */
object ScreenScrolls {
    private val states = mutableMapOf<String, ScrollState>()

    fun state(key: String, initial: Int = 0): ScrollState =
        states.getOrPut(key) { ScrollState(initial) }
}

internal fun screenScroll(key: String, initial: Int = 0): ScrollState = ScreenScrolls.state(key, initial)


/**
 * 列表页的滚动位置（LazyColumn 用）。
 *
 * 与 [ScreenScrolls] 同理：LazyColumn 的默认状态跟着组合走，离开页面就回到顶部；
 * 这里按 key 留在进程里，返回上一页时接着原来的位置。
 */
object ScreenListStates {
    private val states = mutableMapOf<String, LazyListState>()

    fun state(key: String): LazyListState = states.getOrPut(key) { LazyListState() }
}

internal fun screenListScroll(key: String): LazyListState = ScreenListStates.state(key)
