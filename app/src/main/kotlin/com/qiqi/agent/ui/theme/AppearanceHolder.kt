package com.qiqi.agent.ui.theme

import android.content.Context
import com.qiqi.agent.data.AppearanceSettings
import com.qiqi.agent.data.AppearanceStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 外观设置的全局持有者。
 *
 * 主题必须包在整棵界面树的最外层，而设置项存在 ViewModel 里——两者之间隔着
 * Activity 的 setContent。用一个进程内单例把设置提到主题能读到的地方，
 * 改动即时生效，不必重建 Activity。
 */
object AppearanceHolder {

    private var store: AppearanceStore? = null
    private val _state = MutableStateFlow(AppearanceSettings())

    val state: StateFlow<AppearanceSettings> = _state.asStateFlow()

    val current: AppearanceSettings get() = _state.value

    /** 在 Activity 创建时调一次，从磁盘读出上次的选择。 */
    fun init(context: Context) {
        if (store != null) return
        val s = AppearanceStore(context)
        store = s
        _state.value = s.load()
    }

    /** 更新并落盘。界面会因 StateFlow 变化自动重组。 */
    fun update(settings: AppearanceSettings) {
        _state.value = settings
        store?.save(settings)
    }
}
