package com.qiqi.agent.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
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
import com.qiqi.agent.core.loop.ApprovalDecision
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.ui.theme.QiQiTheme
import com.qiqi.agent.ui.theme.AppElevation
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/**
 * 悬浮审批卡片。
 *
 * 为什么不能直接弹 Activity 里的对话框：审批发生在模型操作**其他** App 的过程中，
 * 一旦把七七切到前台，用户就得手动切回去继续，任务被打断。把卡片画在系统层级上，
 * 当前 App 保持在前台，任务可以连续执行。
 */
class FloatingApproval(
    private val context: Context,
) {
    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var composeView: ComposeView? = null
    private var lifecycleOwner: FloatingLifecycleOwner? = null

    /** 悬浮窗权限是否已授予。未授予时调用方应回退到 Activity 内对话框。 */
    fun canShow(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }

    @SuppressLint("InflateParams")
    fun show(request: PendingApproval, onDecision: (ApprovalDecision) -> Unit) {
        if (!canShow()) return
        dismiss()

        val owner = FloatingLifecycleOwner()
        lifecycleOwner = owner
        val view = ComposeView(context).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                QiQiTheme {
                    ApprovalCard(
                        request = request,
                        onDecision = { decision ->
                            dismiss()
                            onDecision(decision)
                        },
                    )
                }
            }
        }
        composeView = view

        val params = WindowManager.LayoutParams(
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
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = 160
        }

        runCatching { windowManager.addView(view, params) }
        owner.start()
    }

    fun dismiss() {
        composeView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        composeView = null
        lifecycleOwner?.destroy()
        lifecycleOwner = null
    }

    /**
     * 悬浮窗里的 Compose 需要一个 LifecycleOwner。
     * 没有 Activity，只能自己造一个最小的。
     */
    private class FloatingLifecycleOwner :
        LifecycleOwner,
        ViewModelStoreOwner,
        SavedStateRegistryOwner {

        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateController = SavedStateRegistryController.create(this)

        override val lifecycle: Lifecycle get() = lifecycleRegistry
        override val viewModelStore = ViewModelStore()
        override val savedStateRegistry: SavedStateRegistry
            get() = savedStateController.savedStateRegistry

        fun start() {
            savedStateController.performRestore(null)
            lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        }

        fun destroy() {
            lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
            viewModelStore.clear()
        }
    }
}

@Composable
private fun ApprovalCard(request: PendingApproval, onDecision: (ApprovalDecision) -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Medium),
        border = cardBorderStroke(),
        shadowElevation = AppElevation.Popup,
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .widthIn(max = 420.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("需要确认", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.weight(1f))
                Text(
                    text = riskLabel(request.risk),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = toolLabel(request.toolName),
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = request.arguments.take(400),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .heightIn(max = 140.dp)
                    .verticalScroll(rememberScrollState()),
            )
            request.reason?.let { reason ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = reason,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = { onDecision(ApprovalDecision.DENY) }) {
                    Text("拒绝", fontSize = 13.sp)
                }
                if (request.memorizable) {
                    TextButton(onClick = { onDecision(ApprovalDecision.ALLOW_SESSION) }) {
                        Text("都允许", fontSize = 13.sp)
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = RoundedCornerShape(AppRadius.Small),
                ) {
                    TextButton(onClick = { onDecision(ApprovalDecision.ALLOW_ONCE) }) {
                        Text("允许", color = MaterialTheme.colorScheme.onPrimary, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

private fun riskLabel(risk: ToolRisk): String = when (risk) {
    ToolRisk.IRREVERSIBLE -> "不可撤销"
    ToolRisk.SENSITIVE_WRITE -> "会修改内容"
    ToolRisk.SENSITIVE_READ -> "读取敏感信息"
    ToolRisk.READ_ONLY -> "只读"
}

/** 把工具名翻成用户看得懂的动作。 */
private fun toolLabel(name: String): String = when (name) {
    "launch_app" -> "打开应用"
    "tap_mark", "tap" -> "点击屏幕"
    "swipe" -> "滑动屏幕"
    "input_text" -> "输入文字"
    "press_key" -> "按下按键"
    "shell" -> "执行命令"
    "write_file" -> "写入文件"
    "edit_file" -> "修改文件"
    else -> name
}
