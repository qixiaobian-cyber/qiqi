package com.qiqi.agent.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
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
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import com.qiqi.agent.core.loop.ApprovalDecision
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.ui.theme.QiQiTheme
import com.qiqi.agent.ui.theme.AppElevation
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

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

    fun canShow(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Settings.canDrawOverlays(context) else true

    @SuppressLint("InflateParams")
    fun show(request: PendingApproval, onDecision: (ApprovalDecision) -> Unit): Boolean {
        if (!canShow() || !dismiss()) return false

        val owner = FloatingLifecycleOwner()
        owner.start()
        lifecycleOwner = owner
        val view = ComposeView(context).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                QiQiTheme {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(AppRadius.Large),
                        border = cardBorderStroke(),
                        shadowElevation = AppElevation.Popup,
                        modifier = Modifier.padding(horizontal = 12.dp).widthIn(max = 420.dp),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            ApprovalBody(request)
                            Spacer(Modifier.height(12.dp))
                            ApprovalActions(request) { decision ->
                                dismiss()
                                onDecision(decision)
                            }
                        }
                    }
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

        return try {
            windowManager.addView(view, params)
            true
        } catch (error: RuntimeException) {
            android.util.Log.w("FloatingApproval", "审批窗口显示失败", error)
            dismiss()
            false
        }
    }

    fun dismiss(): Boolean {
        val view = composeView
        if (view != null) {
            try {
                if (view.isAttachedToWindow) windowManager.removeViewImmediate(view)
            } catch (error: RuntimeException) {
                android.util.Log.w("FloatingApproval", "审批窗口移除失败", error)
                return false
            }
            view.disposeComposition()
        }
        composeView = null
        lifecycleOwner?.destroy()
        lifecycleOwner = null
        return true
    }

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
internal fun ApprovalBody(request: PendingApproval) {
    val details = approvalDetails(request.arguments)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("操作审批", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("七七请求执行", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Surface(
                color = riskContainer(request.risk),
                shape = RoundedCornerShape(50),
            ) {
                Text(
                    riskLabel(request.risk),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = riskColor(request.risk),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }

        Text(toolLabel(request.toolName), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        approvalStep(request.arguments)?.takeIf { it.isNotBlank() }?.let {
            Text(it, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (details.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(AppRadius.Medium),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .heightIn(max = 150.dp)
                        .verticalScroll(screenScroll("FloatingApproval.kt:0"))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    details.forEach { (label, value) ->
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                label,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.widthIn(min = 48.dp),
                            )
                            Text(value, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        request.reason?.takeIf { it.isNotBlank() }?.let {
            Text(it, fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
internal fun ApprovalActions(request: PendingApproval, onDecision: (ApprovalDecision) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(50),
            modifier = Modifier.weight(1f),
        ) {
            TextButton(onClick = { onDecision(ApprovalDecision.DENY) }) {
                Text("拒绝", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        if (request.memorizable) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(50),
                modifier = Modifier.weight(1.25f),
            ) {
                TextButton(onClick = { onDecision(ApprovalDecision.ALLOW_SESSION) }) {
                    Text("本会话允许", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
        Surface(
            color = MaterialTheme.colorScheme.onSurface,
            shape = RoundedCornerShape(50),
            modifier = Modifier.weight(1f),
        ) {
            TextButton(onClick = { onDecision(ApprovalDecision.ALLOW_ONCE) }) {
                Text("允许一次", color = MaterialTheme.colorScheme.surface, fontSize = 13.sp)
            }
        }
    }
}

private fun approvalDetails(raw: String): List<Pair<String, String>> {
    val values = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
    if (values == null) return raw.trim().takeIf { it.isNotBlank() }?.let { listOf("参数" to it.take(400)) }.orEmpty()
    return values.entries
        .filterNot { it.key == "step" }
        .take(5)
        .map { (key, value) -> approvalFieldLabel(key) to approvalValue(value) }
}

private fun approvalStep(raw: String): String? = runCatching {
    (Json.parseToJsonElement(raw) as? JsonObject)?.get("step")?.let { (it as? JsonPrimitive)?.contentOrNull }
}.getOrNull()

private fun approvalValue(value: kotlinx.serialization.json.JsonElement): String =
    ((value as? JsonPrimitive)?.contentOrNull ?: value.toString()).take(240)

private fun approvalFieldLabel(key: String): String = when (key.lowercase()) {
    "app", "package", "package_name", "package_name_or_id" -> "应用"
    "text", "content", "message", "value" -> "内容"
    "path", "file", "filename" -> "文件"
    "command", "cmd" -> "命令"
    "url", "uri" -> "地址"
    "query", "keyword" -> "搜索"
    "x", "y" -> key.uppercase()
    else -> key
}

private fun riskLabel(risk: ToolRisk): String = when (risk) {
    ToolRisk.IRREVERSIBLE -> "不可撤销"
    ToolRisk.SENSITIVE_WRITE -> "会修改内容"
    ToolRisk.SENSITIVE_READ -> "读取敏感信息"
    ToolRisk.READ_ONLY -> "只读"
}

@Composable
private fun riskColor(risk: ToolRisk) = when (risk) {
    ToolRisk.IRREVERSIBLE, ToolRisk.SENSITIVE_WRITE -> MaterialTheme.colorScheme.error
    ToolRisk.SENSITIVE_READ -> MaterialTheme.colorScheme.tertiary
    ToolRisk.READ_ONLY -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun riskContainer(risk: ToolRisk) = when (risk) {
    ToolRisk.IRREVERSIBLE, ToolRisk.SENSITIVE_WRITE -> MaterialTheme.colorScheme.errorContainer
    ToolRisk.SENSITIVE_READ -> MaterialTheme.colorScheme.tertiaryContainer
    ToolRisk.READ_ONLY -> MaterialTheme.colorScheme.surfaceVariant
}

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
