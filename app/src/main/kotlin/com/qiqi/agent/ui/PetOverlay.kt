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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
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
import com.qiqi.agent.data.Bot
import com.qiqi.agent.ui.theme.QiQiTheme
import com.qiqi.agent.ui.theme.cardBorderStroke

/** 桌宠气泡里的一条消息。 */
data class PetBubble(val text: String, val fromMe: Boolean)

/**
 * 桌宠悬浮窗：当前 Bot 的实时形象（BotFace）悬浮在其他应用上方。
 *
 * 点形象展开 BotHub 式聊天面板（消息列表 + 输入框），再点收起按钮回到小球。
 * 不依赖无障碍服务：不再读屏，只做悬浮形象与对话。七七自己在前台时由服务隐藏窗口。
 */
class PetOverlay(
    private val context: Context,
    private val bot: Bot,
) {

    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private val bubbles = mutableStateListOf<PetBubble>()
    private var view: ComposeView? = null
    private var owner: Owner? = null
    private var params: WindowManager.LayoutParams? = null
    private var focusable = false

    fun show(onSend: (String) -> Unit): Boolean {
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
                        bot = bot,
                        bubbles = bubbles,
                        onSend = onSend,
                        onTypingChanged = ::setTyping,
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
        while (bubbles.size > 20) bubbles.removeAt(0)
    }

    /** 七七在前台时隐藏悬浮窗，切到别的应用再显示。 */
    fun setVisible(visible: Boolean) {
        val current = view ?: return
        val target = if (visible) View.VISIBLE else View.GONE
        if (current.visibility != target) current.visibility = target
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
        val width = current.width.takeIf { it > 0 } ?: (56 * metrics.density).toInt()
        val height = current.height.takeIf { it > 0 } ?: (56 * metrics.density).toInt()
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
 * 悬浮桌宠：收起时是 Bot 的实时形象，点一下展开聊天面板。
 *
 * 面板顶部是 Bot 头像、名字和收起按钮；中间是最近的消息；底部输入框发送给 Bot。
 * 拖动只作用在形象小球的空白区域，避免面板内滚动被拦截。
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
private fun PetPanel(
    bot: Bot,
    bubbles: List<PetBubble>,
    onSend: (String) -> Unit,
    onTypingChanged: (Boolean) -> Unit,
    onDrag: (Float, Float) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()

    LaunchedEffect(expanded, bubbles.size) {
        if (expanded) {
            focusRequester.requestFocus()
            keyboard?.show()
            if (bubbles.isNotEmpty()) listState.animateScrollToItem(bubbles.size - 1)
        }
    }

    if (!expanded) {
        // 收起：Bot 的实时形象小球，拖动移动位置，点击展开面板
        Box(
            modifier = Modifier
                .size(64.dp)
                .pointerInput(Unit) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        onDrag(drag.x, drag.y)
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { expanded = true })
                },
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = CircleShape,
                shadowElevation = 6.dp,
                border = cardBorderStroke(),
                modifier = Modifier.size(60.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    BotFace(bot = bot, mood = FaceMood.IDLE, size = 54.dp)
                }
            }
        }
    } else {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            shadowElevation = 10.dp,
            border = cardBorderStroke(),
            modifier = Modifier.widthIn(min = 280.dp, max = 320.dp),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // 顶栏：头像、名字、收起
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BotFace(bot = bot, mood = FaceMood.IDLE, size = 34.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        bot.name.ifBlank { "桌宠" },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        shape = CircleShape,
                        modifier = Modifier.size(30.dp).pointerInput(Unit) {
                            detectTapGestures {
                                expanded = false
                                keyboard?.hide()
                                focusManager.clearFocus(force = true)
                                onTypingChanged(false)
                            }
                        },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            QiIcon(QiIcon.ChevronDown, size = 15.dp, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }

                // 消息列表
                if (bubbles.isEmpty()) {
                    Text(
                        "有什么想说的？",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(bubbles) { bubble ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = if (bubble.fromMe) Arrangement.End else Arrangement.Start,
                            ) {
                                Surface(
                                    color = if (bubble.fromMe) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.background,
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Text(
                                        text = bubble.text,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        color = if (bubble.fromMe) MaterialTheme.colorScheme.surface
                                        else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // 输入框
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            textStyle = TextStyle(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface),
                            modifier = Modifier.weight(1f).focusRequester(focusRequester),
                        )
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.onSurface,
                            shape = CircleShape,
                            modifier = Modifier.size(28.dp).pointerInput(Unit) {
                                detectTapGestures {
                                    val text = draft.trim()
                                    if (text.isNotEmpty()) {
                                        onSend(text)
                                        draft = ""
                                    }
                                }
                            },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                QiIcon(QiIcon.ArrowUp, size = 14.dp, color = MaterialTheme.colorScheme.surface)
                            }
                        }
                    }
                }
            }
        }
    }
}
