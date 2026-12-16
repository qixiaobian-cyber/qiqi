package com.qiqi.agent.device

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Build
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

/**
 * 无障碍服务：提供节点树、截图与手势。
 *
 * 单例持有是必要的——系统只允许一个实例，而工具层需要在不持有 Service 引用的
 * 情况下调用它（工具在后台协程里执行）。
 */
class QiQiAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance.set(this)
    }

    override fun onDestroy() {
        instance.set(null)
        super.onDestroy()
    }

    override fun onInterrupt() = Unit

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 不做事件驱动，只在工具调用时按需读取树；持续监听只会白耗电
    }

    /** 读取当前窗口的节点树，扁平化为 [UiNode] 列表。 */
    fun snapshotNodes(): List<UiNode> {
        val root = rootInActiveWindow ?: return emptyList()
        val out = mutableListOf<UiNode>()
        collect(root, out, depth = 0)
        return out
    }

    private fun collect(node: AccessibilityNodeInfo?, out: MutableList<UiNode>, depth: Int) {
        if (node == null || depth > MAX_DEPTH || out.size >= MAX_NODES) return
        val bounds = android.graphics.Rect()
        node.getBoundsInScreen(bounds)
        if (bounds.width() > 0 && bounds.height() > 0) {
            out += UiNode(
                left = bounds.left,
                top = bounds.top,
                right = bounds.right,
                bottom = bounds.bottom,
                label = node.contentDescription?.toString()
                    ?: node.text?.toString()
                    ?: node.hintText?.toString()
                    ?: "",
                className = node.className?.toString().orEmpty(),
                clickable = node.isClickable,
                editable = node.isEditable,
                scrollable = node.isScrollable,
                enabled = node.isEnabled,
                visible = node.isVisibleToUser,
            )
        }
        for (i in 0 until node.childCount) {
            collect(node.getChild(i), out, depth + 1)
        }
    }

    /** 截图回调的执行器。系统要求显式传入，不能依赖主线程。 */
    private val executor: java.util.concurrent.Executor =
        java.util.concurrent.Executors.newSingleThreadExecutor()

    /** 截图（API 30+）。 */
    suspend fun captureScreen(): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return suspendCancellableCoroutine { continuation ->
            try {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    executor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(result: ScreenshotResult) {
                            val hardware = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                            val software = hardware?.copy(Bitmap.Config.ARGB_8888, false)
                            result.hardwareBuffer.close()
                            if (continuation.isActive) continuation.resume(software)
                        }

                        override fun onFailure(errorCode: Int) {
                            if (continuation.isActive) continuation.resume(null)
                        }
                    },
                )
            } catch (e: Exception) {
                if (continuation.isActive) continuation.resume(null)
            }
        }
    }

    /** 点击一个坐标。 */
    suspend fun tap(x: Int, y: Int): Boolean {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        return dispatch(path, 60)
    }

    /** 长按。 */
    suspend fun longPress(x: Int, y: Int, durationMs: Long = 600): Boolean {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        return dispatch(path, durationMs)
    }

    /** 滑动。 */
    suspend fun swipe(
        fromX: Int,
        fromY: Int,
        toX: Int,
        toY: Int,
        durationMs: Long = 300,
    ): Boolean {
        val path = Path().apply {
            moveTo(fromX.toFloat(), fromY.toFloat())
            lineTo(toX.toFloat(), toY.toFloat())
        }
        return dispatch(path, durationMs)
    }

    private suspend fun dispatch(path: Path, durationMs: Long): Boolean =
        suspendCancellableCoroutine { continuation ->
            val stroke = GestureDescription.StrokeDescription(path, 0, durationMs.coerceAtLeast(1))
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            val ok = dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (continuation.isActive) continuation.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (continuation.isActive) continuation.resume(false)
                    }
                },
                null,
            )
            if (!ok && continuation.isActive) continuation.resume(false)
        }

    /** 全局返回 / 主页 / 最近任务。 */
    fun globalBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun globalHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun globalRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)

    /**
     * 锁屏。
     *
     * Android 9 起无障碍能直接锁屏，不需要设备管理器；8.0/8.1 只能提示用户
     * 自己按电源键，不值得为了两个版本引入一整套 Device Admin。
     */
    fun lockScreen(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        return performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
    }

    /**
     * 当前屏幕上的文字，按出现顺序拼成一段。
     *
     * 桌宠「点一下看看你在看什么」走的就是这里：节点里的 text/contentDescription
     * 已经覆盖了绝大多数界面的可见文字，比截图 + OCR 便宜得多。
     */
    fun screenText(limit: Int = 2000): String =
        snapshotNodes()
            .asSequence()
            .map { it.label.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" ")
            .take(limit)

    /**
     * 在聚焦的输入框里输入文本。
     *
     * 无障碍的 ACTION_SET_TEXT 对很多 App 无效（尤其是自定义输入控件），
     * 所以优先用粘贴；失败时由上层回退到 Shizuku 的 input text。
     */
    fun inputText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val focused = findFocusedEditable(root) ?: return false
        val args = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findFocusedEditable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable && node.isFocused) return node
        for (i in 0 until node.childCount) {
            findFocusedEditable(node.getChild(i))?.let { return it }
        }
        return null
    }

    /** 当前前台应用的包名，用于判断操作是否跨了 App。 */
    fun currentPackage(): String? {
        val root = rootInActiveWindow ?: return null
        return root.packageName?.toString()
    }

    companion object {
        private const val MAX_DEPTH = 40
        private const val MAX_NODES = 2000

        val instance = AtomicReference<QiQiAccessibilityService?>(null)

        fun current(): QiQiAccessibilityService? = instance.get()
    }
}
