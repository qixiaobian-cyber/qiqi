package com.qiqi.agent.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.qiqi.agent.data.PetFaceMode
import com.qiqi.agent.ui.theme.QiQiTheme
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/** 桌宠面板里的一条消息（来自 Bot 的主对话）。 */
data class PetMessage(
    val text: String,
    val fromMe: Boolean,
    val isError: Boolean = false,
    val at: Long = 0L,
)

/**
 * 桌宠悬浮窗：当前 Bot 的实时形象（BotFace）悬浮在其他应用上方。
 *
 * 样式对齐 BotHub：收起时是带白边的小圆球；点开展开聊天面板（与主对话同步），
 * 竖屏/横屏自适应面板尺寸与位置。应用在前台时窗口整体摘掉，回到桌面立刻挂回。
 */
class PetOverlay(
    private val context: Context,
    initialBot: Bot,
) {

    private var bot by mutableStateOf(initialBot)
    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private val messages = mutableStateListOf<PetMessage>()
    internal val expanded = mutableStateOf(false)
    private var panelWidthDp by mutableStateOf(294f)
    private var panelHeightDp by mutableStateOf(455f)
    private var panelPortrait by mutableStateOf(true)
    private var view: ComposeView? = null
    private var owner: Owner? = null
    private var params: WindowManager.LayoutParams? = null
    private var attached = false
    private var ballX = 0
    private var ballY = 0
    private var pendingDragX = 0f
    private var pendingDragY = 0f
    private var dragFramePosted = false
    private val dragFrameCallback = Choreographer.FrameCallback { applyPendingDrag() }

    fun show(onSend: (String) -> Unit, onOpenApp: () -> Unit): Boolean {
        if (!canShow() || !dismiss()) return false

        val lifecycleOwner = Owner()
        lifecycleOwner.start()
        owner = lifecycleOwner
        val compose = ComposeView(context).apply {
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                QiQiTheme {
                    val config = LocalConfiguration.current
                    val portrait = config.screenHeightDp >= config.screenWidthDp
                    LaunchedEffect(config.screenWidthDp, config.screenHeightDp) {
                        if (expanded.value) {
                            applyLayout(portrait)
                        } else {
                            keepBallOnScreen()
                        }
                    }
                    val isExpanded = expanded.value
                    if (!isExpanded) {
                        PetBall(
                            bot = bot,
                            onTap = { setExpanded(true) },
                            onDrag = { dx, dy -> move(dx, dy) },
                            onDragEnd = ::finishDrag,
                        )
                    } else {
                        PetPanel(
                            bot = bot,
                            messages = messages,
                            portrait = panelPortrait,
                            panelWidthDp = panelWidthDp,
                            panelHeightDp = panelHeightDp,
                            onSend = onSend,
                            onCollapse = { setExpanded(false) },
                            onOpenApp = onOpenApp,
                        )
                    }
                }
            }
        }
        // 展开后窗口可聚焦，返回键用来收起面板（不然返回键会落到别处）
        compose.setOnKeyListener { _, keyCode, event ->
            if (keyCode == android.view.KeyEvent.KEYCODE_BACK &&
                event.action == android.view.KeyEvent.ACTION_UP &&
                expanded.value
            ) {
                setExpanded(false)
                true
            } else {
                false
            }
        }
        view = compose

        val metrics = screenSize()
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
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
            val density = context.resources.displayMetrics.density
            val ballPx = (48f * density).toInt()
            x = (metrics.first - ballPx - (4f * density).toInt()).coerceAtLeast(0)
            y = (metrics.second - ballPx - (24f * density).toInt()).coerceAtLeast(0)
            width = ballPx
            height = ballPx
        }
        val positionPrefs = context.getSharedPreferences("qiqi_pet_position", Context.MODE_PRIVATE)
        val savedX = positionPrefs.getInt("${bot.id}_x", layout.x)
        val savedY = positionPrefs.getInt("${bot.id}_y", layout.y)
        layout.x = savedX.coerceIn(0, (metrics.first - (48f * context.resources.displayMetrics.density).toInt()).coerceAtLeast(0))
        layout.y = savedY.coerceIn(0, (metrics.second - (48f * context.resources.displayMetrics.density).toInt()).coerceAtLeast(0))
        ballX = layout.x
        ballY = layout.y

        return try {
            windowManager.addView(compose, layout)
            params = layout
            attached = true
            true
        } catch (error: RuntimeException) {
            android.util.Log.w("PetOverlay", "桌宠窗口显示失败", error)
            try {
                if (compose.isAttachedToWindow) windowManager.removeViewImmediate(compose)
            } catch (removeError: RuntimeException) {
                android.util.Log.w("PetOverlay", "添加失败后的窗口清理失败", removeError)
            }
            compose.disposeComposition()
            lifecycleOwner.destroy()
            owner = null
            view = null
            params = null
            attached = false
            false
        }
    }

    fun updateBot(updated: Bot) {
        if (updated.id == bot.id) bot = updated
    }

    fun setMessages(list: List<PetMessage>) {
        messages.clear()
        messages.addAll(list.takeLast(60))
    }

    /** 想看的时候重新拉一遍主对话。 */
    fun refreshMessages(loader: () -> List<PetMessage>) {
        messages.clear()
        messages.addAll(loader().takeLast(60))
    }

    fun setBallVisible(visible: Boolean) {
        val current = view ?: return
        val layout = params ?: return
        if (visible == attached) return
        if (visible) {
            runCatching { windowManager.addView(current, layout) }
                .onSuccess { attached = true }
                .onFailure { android.util.Log.w("PetOverlay", "桌宠窗口挂回失败", it) }
        } else {
            if (expanded.value) {
                expanded.value = false
                restoreBallLayout(update = false)
                layout.flags = layout.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            }
            runCatching { windowManager.removeViewImmediate(current) }
                .onFailure { android.util.Log.w("PetOverlay", "桌宠窗口摘除失败", it) }
            attached = current.isAttachedToWindow
        }
    }

    private fun setExpanded(open: Boolean) {
        if (expanded.value == open) return
        expanded.value = open
        // 展开时窗口可收键盘；收起时必须还原球的位置与 WRAP_CONTENT 尺寸。
        val layout = params ?: return
        val current = view ?: return
        layout.flags = if (open) {
            layout.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            layout.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        if (open) {
            val (w, h) = screenSize()
            applyLayout(h >= w, update = false)
        } else {
            restoreBallLayout(update = false)
        }
        if (attached) {
            runCatching { windowManager.updateViewLayout(current, layout) }
                .onFailure {
                    android.util.Log.e("PetOverlay", "桌宠窗口尺寸更新失败", it)
                    expanded.value = false
                    layout.flags = layout.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    restoreBallLayout(update = false)
                    runCatching { windowManager.updateViewLayout(current, layout) }
                }
        }
    }

    private fun applyLayout(portrait: Boolean, update: Boolean = true) {
        val layout = params ?: return
        val current = view ?: return
        val density = context.resources.displayMetrics.density
        val (screenWidth, screenHeight) = screenSize()
        val screenWidthDp = screenWidth / density
        val screenHeightDp = screenHeight / density
        val widthDp = minOf(if (portrait) 294f else 310f, (screenWidthDp - 8f).coerceAtLeast(180f))
        val topDp = if (portrait) 107f else 45f
        val heightDp = minOf(
            if (portrait) 455f else 296f,
            (screenHeightDp - topDp - 20f).coerceAtLeast(160f),
        )
        panelPortrait = portrait
        panelWidthDp = widthDp
        panelHeightDp = heightDp
        val panelWidthPx = (widthDp * density).toInt()
        val panelHeightPx = (heightDp * density).toInt()
        layout.gravity = Gravity.TOP or Gravity.START
        layout.width = panelWidthPx
        layout.height = panelHeightPx
        layout.x = (screenWidth - panelWidthPx - (4f * density).toInt()).coerceAtLeast(0)
        layout.y = (topDp * density).toInt()
        if (update && attached) runCatching { windowManager.updateViewLayout(current, layout) }
    }

    private fun restoreBallLayout(update: Boolean = true) {
        val layout = params ?: return
        val current = view ?: return
        layout.gravity = Gravity.TOP or Gravity.START
        val ballSize = (48f * context.resources.displayMetrics.density).toInt()
        layout.width = ballSize
        layout.height = ballSize
        layout.x = ballX
        layout.y = ballY
        if (update && attached) runCatching { windowManager.updateViewLayout(current, layout) }
    }

    private fun keepBallOnScreen() {
        val layout = params ?: return
        val current = view ?: return
        val (width, height) = screenSize()
        val size = (48 * context.resources.displayMetrics.density).toInt()
        val nextX = layout.x.coerceIn(0, (width - size).coerceAtLeast(0))
        val nextY = layout.y.coerceIn(0, (height - size).coerceAtLeast(0))
        if (nextX == layout.x && nextY == layout.y) return
        layout.x = nextX
        layout.y = nextY
        saveBallPosition(layout)
        if (attached) runCatching { windowManager.updateViewLayout(current, layout) }
    }

    private fun move(dx: Float, dy: Float) {
        if (expanded.value) return
        pendingDragX += dx
        pendingDragY += dy
        if (dragFramePosted) return
        dragFramePosted = true
        Choreographer.getInstance().postFrameCallback(dragFrameCallback)
    }

    /** 把一批触摸事件合并到下一次屏幕刷新，避免高频事件阻塞主线程。 */
    private fun applyPendingDrag() {
        dragFramePosted = false
        if (expanded.value) return
        val layout = params ?: return
        val current = view ?: return
        val dx = pendingDragX.toInt()
        val dy = pendingDragY.toInt()
        pendingDragX -= dx
        pendingDragY -= dy
        if (dx == 0 && dy == 0) return
        val (width, height) = screenSize()
        val size = (48 * context.resources.displayMetrics.density).toInt()
        layout.x = (layout.x + dx).coerceIn(0, (width - size).coerceAtLeast(0))
        layout.y = (layout.y + dy).coerceIn(0, (height - size).coerceAtLeast(0))
        ballX = layout.x
        ballY = layout.y
        if (attached) runCatching { windowManager.updateViewLayout(current, layout) }
    }

    private fun finishDrag() {
        if (dragFramePosted) {
            Choreographer.getInstance().removeFrameCallback(dragFrameCallback)
        }
        applyPendingDrag()
        pendingDragX = 0f
        pendingDragY = 0f
        params?.let(::saveBallPosition)
    }

    private fun saveBallPosition(layout: WindowManager.LayoutParams) {
        ballX = layout.x
        ballY = layout.y
        context.getSharedPreferences("qiqi_pet_position", Context.MODE_PRIVATE)
            .edit()
            .putInt("${bot.id}_x", ballX)
            .putInt("${bot.id}_y", ballY)
            .apply()
    }

    private fun screenSize(): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            if (bounds.width() > 0 && bounds.height() > 0) return bounds.width() to bounds.height()
        }
        val metrics = context.resources.displayMetrics
        return metrics.widthPixels to metrics.heightPixels
    }

    fun canShow(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            android.provider.Settings.canDrawOverlays(context)
        } else {
            true
        }

    fun dismiss(): Boolean {
        Choreographer.getInstance().removeFrameCallback(dragFrameCallback)
        dragFramePosted = false
        pendingDragX = 0f
        pendingDragY = 0f
        val current = view
        if (current != null) {
            try {
                if (attached) windowManager.removeViewImmediate(current)
            } catch (error: RuntimeException) {
                android.util.Log.w("PetOverlay", "桌宠窗口移除失败", error)
            }
            runCatching { current.disposeComposition() }
        }
        view = null
        owner?.destroy()
        owner = null
        params = null
        attached = false
        expanded.value = false
        return true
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

/** 收起时的桌宠小球：白底圆形 + Bot 形象，直径 48dp（与 BotHub 一致，略小于原来）。 */
@SuppressLint("ClickableViewAccessibility")
@Composable
private fun PetFace(bot: Bot, size: androidx.compose.ui.unit.Dp) {
    if (bot.petFaceMode == PetFaceMode.AVATAR) {
        BotAvatar(bot = bot, size = size)
    } else {
        BotFace(bot = bot, mood = FaceMood.IDLE, size = size)
    }
}

@Composable
private fun PetBall(
    bot: Bot,
    onTap: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var previous = down.position
                    var dragged = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            val current = change.position
                            val delta = current - previous
                            previous = current
                            if (!dragged && (current - down.position).getDistance() > viewConfiguration.touchSlop) {
                                dragged = true
                            }
                            if (dragged && change.pressed) {
                                onDrag(delta.x, delta.y)
                                change.consume()
                            }
                            if (!change.pressed) {
                                if (!dragged) onTap()
                                break
                            }
                        }
                    } finally {
                        if (dragged) onDragEnd()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = Color.White,
            shape = CircleShape,
            shadowElevation = 4.dp,
            modifier = Modifier.size(48.dp),
        ) {
            Box(Modifier.padding(3.dp), contentAlignment = Alignment.Center) {
                PetFace(bot = bot, size = 42.dp)
            }
        }
    }
}

/**
 * 展开后的聊天面板（对齐 BotHub 截图）：
 * 顶栏头像 + 名字 + 展开/收起图标；中间主对话消息（灰气泡 + 居中时间）；底部白色输入条。
 */
@Composable
private fun PetPanel(
    bot: Bot,
    messages: List<PetMessage>,
    portrait: Boolean,
    panelWidthDp: Float,
    panelHeightDp: Float,
    onSend: (String) -> Unit,
    onCollapse: () -> Unit,
    onOpenApp: () -> Unit,
) {
    val panelWidth = panelWidthDp.dp
    val panelHeight = panelHeightDp.dp

    var draft by remember { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.scrollToItem(messages.lastIndex * 2 + 1)
    }

    Surface(
        color = Color(0xFFF9F9F9),
        shape = RoundedCornerShape(28.dp),
        shadowElevation = 12.dp,
        modifier = Modifier.width(panelWidth).height(panelHeight),
    ) {
        Column {
            // 顶栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, top = 16.dp, end = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(color = Color.White, shape = CircleShape, modifier = Modifier.size(46.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        PetFace(bot = bot, size = 46.dp)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = bot.name.ifBlank { "桌宠" },
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF141414),
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onOpenApp),
                    contentAlignment = Alignment.Center,
                ) {
                    ExpandGlyph(size = 20.dp, color = Color(0xFF141414))
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(onClick = {
                            keyboard?.hide()
                            focusManager.clearFocus(force = true)
                            onCollapse()
                        }),
                    contentAlignment = Alignment.Center,
                ) {
                    QiIcon(QiIcon.ChevronDown, size = 22.dp, color = Color(0xFF141414))
                }
            }

            // 消息列表（主对话）
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 14.dp, end = 14.dp, top = 4.dp, bottom = 8.dp,
                ),
            ) {
                var lastShown = 0L
                messages.forEachIndexed { index, message ->
                    val showTime = when {
                        index == 0 -> message.at > 0
                        message.at > 0 && message.at - lastShown > 5 * 60_000L -> true
                        else -> false
                    }
                    item(key = "time-$index") {
                        if (showTime) {
                            Text(
                                text = petTimeLabel(message.at),
                                fontSize = 14.sp,
                                color = Color(0xFFB0B0B0),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            )
                        }
                    }
                    if (message.at > 0) lastShown = message.at
                    item(key = "msg-$index") {
                        PetBubbleRow(message)
                    }
                }
            }

            // 输入条
            Surface(
                color = Color.White,
                shape = RoundedCornerShape(26.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 14.dp)
                    .height(48.dp),
            ) {
                Row(
                    modifier = Modifier.padding(start = 18.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (draft.isEmpty()) {
                            Text("输入消息…", fontSize = 15.sp, color = Color(0xFF8C8C8C))
                        }
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 15.sp, color = Color(0xFF141414)),
                            cursorBrush = SolidColor(Color(0xFF141414)),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (draft.isBlank()) Color(0xFFE2E2E2) else Color(0xFF1C1C1C))
                            .clickable {
                                val text = draft.trim()
                                if (text.isNotEmpty()) {
                                    onSend(text)
                                    draft = ""
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        QiIcon(
                            QiIcon.ArrowUp,
                            size = 20.dp,
                            color = if (draft.isBlank()) Color(0xFF8E8E8E) else Color.White,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PetBubbleRow(message: PetMessage) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.fromMe) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            color = if (message.fromMe) Color(0xFF1C1C1C) else Color(0xFFEFEFEF),
            shape = RoundedCornerShape(18.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (message.isError) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .background(Color(0xFFD9372B), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("!", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = message.text,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    color = if (message.fromMe) Color.White else Color(0xFF141414),
                )
            }
        }
    }
}

/** 展开图标：右上角 + 左下角两个直角括号（BotHub 顶栏那个）。 */
@Composable
private fun ExpandGlyph(size: androidx.compose.ui.unit.Dp, color: Color) {
    Canvas(modifier = Modifier.size(size)) {
        val u = this.size.minDimension / 24f
        val w = 2.1f * u
        val stroke = Stroke(width = w, cap = StrokeCap.Round)
        // 右上角括号
        drawLine(color, Offset(13f * u, 6.5f * u), Offset(17.5f * u, 6.5f * u), w, StrokeCap.Round)
        drawLine(color, Offset(17.5f * u, 6.5f * u), Offset(17.5f * u, 11f * u), w, StrokeCap.Round)
        // 左下角括号
        drawLine(color, Offset(11f * u, 17.5f * u), Offset(6.5f * u, 17.5f * u), w, StrokeCap.Round)
        drawLine(color, Offset(6.5f * u, 17.5f * u), Offset(6.5f * u, 13f * u), w, StrokeCap.Round)
        stroke
    }
}

/** 面板里的时间分隔：近 7 天显示「周X HH:mm」，更早显示「M月d日 HH:mm」。 */
internal fun petTimeLabel(at: Long): String {
    if (at <= 0) return ""
    val zone = ZoneId.systemDefault()
    val time = Instant.ofEpochMilli(at).atZone(zone)
    val now = ZonedDateTime.now(zone)
    val clock = "%02d:%02d".format(time.hour, time.minute)
    val recent = time.toLocalDate().isAfter(now.toLocalDate().minusDays(7))
    return if (recent) {
        val weekday = when (time.dayOfWeek.value) {
            1 -> "周一"
            2 -> "周二"
            3 -> "周三"
            4 -> "周四"
            5 -> "周五"
            6 -> "周六"
            else -> "周日"
        }
        "$weekday $clock"
    } else {
        "${time.monthValue}月${time.dayOfMonth}日 $clock"
    }
}
