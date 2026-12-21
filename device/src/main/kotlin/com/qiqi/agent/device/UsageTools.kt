package com.qiqi.agent.device

import android.content.Context
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.core.tool.Tool
import com.qiqi.agent.core.tool.ToolRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * 病娇模式的两个工具：看你在手机上花了多少时间、把屏幕锁上。
 *
 * 它们默认不出现，只有这个 Bot 打开了病娇模式才挂进对话（见 ChatViewModel 里的
 * 工具装配）。锁屏会直接打断用户，风险标到 IRREVERSIBLE，必须逐次确认。
 */
object UsageTools {

    fun registry(context: Context): ToolRegistry = ToolRegistry(
        listOf(ScreenTimeTool(context.applicationContext), LockScreenTool()),
    )

    fun screenTimeRegistry(context: Context): ToolRegistry =
        ToolRegistry(listOf(ScreenTimeTool(context.applicationContext)))

    fun lockScreenRegistry(): ToolRegistry = ToolRegistry(listOf(LockScreenTool()))

    private fun emptySchema(): JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") { }
        put("additionalProperties", false)
    }

    /** 读今天各应用的前台时长。 */
    class ScreenTimeTool(private val context: Context) : Tool {
        override val spec = ToolSpec(
            name = "screen_time",
            description = "读取用户今天各应用的使用时长（分钟），可用来关心对方今天在忙什么。" +
                "需要用户已授予「使用情况访问」权限。",
            parameters = emptySchema(),
            risk = ToolRisk.SENSITIVE_READ,
        )

        override suspend fun execute(arguments: String): ToolResult = withContext(Dispatchers.IO) {
            if (!UsageAccess.canRead(context)) {
                return@withContext ToolResult(
                    callId = "",
                    content = "没有「使用情况访问」权限。请让用户在系统设置里给七七开启后重试。",
                    isError = true,
                )
            }
            ToolResult(callId = "", content = UsageAccess.describe(context))
        }
    }

    /** 锁屏。 */
    class LockScreenTool : Tool {
        override val spec = ToolSpec(
            name = "lock_screen",
            description = "立刻锁定屏幕。会让用户无法继续操作手机，只在明确需要时使用。",
            parameters = emptySchema(),
            risk = ToolRisk.IRREVERSIBLE,
        )

        override suspend fun execute(arguments: String): ToolResult {
            val service = QiQiAccessibilityService.current()
                ?: return ToolResult("", "无障碍服务未开启，无法锁屏。", isError = true)
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) {
                return ToolResult("", "这台设备的系统版本太低，不支持通过无障碍锁屏。", isError = true)
            }
            val ok = service.lockScreen()
            return if (ok) ToolResult("", "屏幕已锁定。") else ToolResult("", "锁屏失败。", isError = true)
        }
    }
}
