package com.qiqi.agent.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.qiqi.agent.ui.theme.QiQiTheme

/** 桌宠气泡里的一条消息。 */
data class PetBubble(val text: String, val fromMe: Boolean)

/**
 * 桌宠悬浮窗：一个可拖动的小球 + 最近几条气泡。
 *
 * 为什么不放在 ChatViewModel 里：桌宠要能在别的应用上面待着，生命周期必须挂在
 * Service 上；而且它不属于某一个页面，页面销毁了它还得在。
 */
class PetOverlay(
    private val context: Context,
    private val botName: String,
    private val botAvatar: String,
) {

    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private val bubbles = mutableStateListOf<PetBubble>()
    private var view: ComposeView? = null
    private var owner: Owner? = null
    private var params: WindowManager.LayoutParams? = null
    private var focusable = false

    /** 单击小球：把屏幕上的字发出去；长按：自己打字。 */
    fun show(onScreenTap: () -> Unit, onSend: (String) -> Unit): Boolean {
        if (!canShow() || !dismiss()) return false

        val lifecycleOwner = Owner()
        lifecycleOwner.start()
        owner = lifecycleOwner
        val compose = ComposeView(context).apply {
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            setContent {
                QiQiTheme {
                    PetPanel(
                        botName = botName,
                        botAvatar = botAvatar,
                        bubbles = bubbles,
                        onScreenTap = onScreenTap,
                        onSend = onSend,
                        onTypingChanged = ::setTyping,
                        onClose = { bubbles.clear() },
                        onDrag = { dx, dy -> move(dx, dy) },
                    )
                }
            }
        }
        view = compose

        val layout = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 320
            width = WindowManager.LayoutParams.WRAP_CONTENT
            height = WindowManager.LayoutParams.WRAP_CONTENT
        }

        return try {
            windowManager.addView(compose, layout)
            params = layout
            true
        } catch (error: RuntimeException) {
            android.util.Log.w("PetOverlay", "桌宠窗口显示失败", error)
            try {
                if (compose.isAttachedToWindow) windowManager.removeViewImmediate(compose)
            } catch (removeError: RuntimeException) {
                android.util.Log.w("PetOverlay", "添加失败后的窗口清理失败", removeError)
                return false
            }
            compose.disposeComposition()
            lifecycleOwner.destroy()
            owner = null
            view = null
            params = null
            false
        }
    }

    fun addBubble(text: String, fromMe: Boolean) {
        bubbles.add(PetBubble(text, fromMe))
        while (bubbles.size > 3) bubbles.removeAt(0)
    }

    fun canShow(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            android.provider.Settings.canDrawOverlays(context)
        } else {
            true
        }

    fun dismiss(): Boolean {
        val current = view
        if (current != null) {
            try {
                if (current.isAttachedToWindow) windowManager.removeViewImmediate(current)
            } catch (error: RuntimeException) {
                android.util.Log.w("PetOverlay", "桌宠窗口移除失败", error)
                return false
            }
            current.disposeComposition()
        }
        view = null
        owner?.destroy()
        owner = null
        params = null
        focusable = false
        return true
    }

    private fun setTyping(typing: Boolean) {
        val current = view ?: return
        val layout = params ?: return
        val nextFocusable = typing
        if (focusable == nextFocusable) return

        val nextFlags = if (nextFocusable) {
            layout.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            layout.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        val previousFlags = layout.flags
        try {
            layout.flags = nextFlags
            windowManager.updateViewLayout(current, layout)
            focusable = nextFocusable
        } catch (error: RuntimeException) {
            layout.flags = previousFlags
            android.util.Log.w("PetOverlay", "桌宠输入焦点切换失败", error)
        }
    }

    private fun move(dx: Float, dy: Float) {
        val layout = params ?: return
        val metrics = context.resources.displayMetrics
        val current = view ?: return
        val width = current.width.takeIf { it > 0 } ?: (52 * metrics.density).toInt()
        val height = current.height.takeIf { it > 0 } ?: (52 * metrics.density).toInt()
        layout.x = (layout.x + dx.toInt()).coerceIn(0, (metrics.widthPixels - width).coerceAtLeast(0))
        layout.y = (layout.y + dy.toInt()).coerceIn(0, (metrics.heightPixels - height).coerceAtLeast(0))
        runCatching { windowManager.updateViewLayout(current, layout) }
    }

    /** 悬浮窗里的 Compose 需要一个 LifecycleOwner，只能自己造一个最小的。 */
    private class Owner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val savedState = SavedStateRegistryController.create(this)

        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore = ViewModelStore()
        override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

        fun start() {
            savedState.performRestore(null)
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun destroy() {
            registry.currentState = Lifecycle.State.DESTROYED
            viewModelStore.clear()
        }
    }
}

/**
 * 小球 + 气泡。
 *
 * 交互刻意做小：单击问「你在看什么」，长按自己打字，点气泡关掉。
 * 悬浮窗会吃掉它覆盖区域的触摸，所以能点的地方只有这个小球，别做成大面板。
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
private fun PetPanel(
    botName: String,
    botAvatar: String,
    bubbles: List<PetBubble>,
    onScreenTap: () -> Unit,
    onSend: (String) -> Unit,
    onTypingChanged: (Boolean) -> Unit,
    onClose: () -> Unit,
    onDrag: (Float, Float) -> Unit,
) {
    var typing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(typing) {
        if (typing) {
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }

    Column(
        modifier = Modifier
            .widthIn(max = 230.dp)
            .heightIn(max = 300.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        bubbles.takeLast(3).forEach { bubble ->
            Surface(
                color = if (bubble.fromMe) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.9f)
                } else {
                    MaterialTheme.colorScheme.surface
                },
                shape = RoundedCornerShape(14.dp),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) { detectTapGestures { onClose() } },
            ) {
                Text(
                    text = bubble.text,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    maxLines = 3,
                    color = if (bubble.fromMe) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
        }

        if (typing) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 52.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 12.sp),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(focusRequester),
                    )
                    Text(
                        "发送",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.pointerInput(Unit) {
                            detectTapGestures {
                                val text = draft.trim()
                                if (text.isNotEmpty()) onSend(text)
                                draft = ""
                                keyboard?.hide()
                                focusManager.clearFocus(force = true)
                                typing = false
                                onTypingChanged(false)
                            }
                        },
                    )
                }
            }
        }

        // 小球：拖动、单击问屏幕、长按打字
        Box(
            modifier = Modifier
                .size(52.dp)
                .pointerInput(Unit) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        onDrag(drag.x, drag.y)
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onScreenTap() },
                        onLongPress = {
                            typing = true
                            onTypingChanged(true)
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(botAvatar.ifBlank { botName.take(1) }, fontSize = 22.sp)
            }
        }
    }
}
