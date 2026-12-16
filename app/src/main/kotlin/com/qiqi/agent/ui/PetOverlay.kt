package com.qiqi.agent.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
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

    /** 单击小球：把屏幕上的字发出去；长按：自己打字。 */
    fun show(onScreenTap: () -> Unit, onSend: (String) -> Unit) {
        if (!canShow()) return
        dismiss()

        val lifecycleOwner = Owner()
        owner = lifecycleOwner
        val compose = ComposeView(context).apply {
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
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 320
        }
        params = layout

        runCatching { windowManager.addView(compose, layout) }
        lifecycleOwner.start()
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

    fun dismiss() {
        view?.let { runCatching { windowManager.removeView(it) } }
        view = null
        owner?.destroy()
        owner = null
        params = null
    }

    private fun move(dx: Float, dy: Float) {
        val layout = params ?: return
        val screen = context.resources.displayMetrics
        layout.x = (layout.x + dx.toInt()).coerceIn(0, (screen.widthPixels - 60).coerceAtLeast(0))
        layout.y = (layout.y + dy.toInt()).coerceIn(0, (screen.heightPixels - 60).coerceAtLeast(0))
        val current = view ?: return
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
    onClose: () -> Unit,
    onDrag: (Float, Float) -> Unit,
) {
    var typing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.width(230.dp),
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
                modifier = Modifier.fillMaxWidth(),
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
                        modifier = Modifier.weight(1f),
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
                                typing = false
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
                        onLongPress = { typing = true },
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
