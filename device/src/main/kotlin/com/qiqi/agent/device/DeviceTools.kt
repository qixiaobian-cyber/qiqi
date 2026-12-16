package com.qiqi.agent.device

import com.qiqi.agent.core.tool.Tool
import com.qiqi.agent.core.loop.CallAssessment
import com.qiqi.agent.core.loop.CallAssessor
import com.qiqi.agent.core.model.ToolCall
import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.core.tool.ToolRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * 设备操控工具族。
 *
 * 所有工具共用一把锁：同一时刻只允许一个任务操作屏幕。多个并发任务抢同一个
 * 前台窗口会互相覆盖对方的操作，结果不可预测。
 */
class DeviceController(
    private val capabilitiesProvider: () -> DeviceCapabilities,
    private val launcher: AppLauncher? = null,
) {
    private val controlLock = Mutex()

    /** 最近一次 observe_screen 得到的标注，供 tap 时按编号查找坐标。 */
    @Volatile
    private var lastMarks: List<Mark> = emptyList()

    /** 取某个编号对应的目标元素文本，供审批前判断敏感词。没有标注时返回 null。 */
    suspend fun markLabelAt(index: Int): String? = lastMarks
        .firstOrNull { it.index == index }
        ?.node?.label
        ?.takeIf { it.isNotBlank() }

    /** 取坐标落在哪个已标注元素内，返回其文本。用于 tap(x,y) 的敏感词判断。 */
    suspend fun labelAt(x: Int, y: Int): String? = lastMarks
        .firstOrNull { mark ->
            val n = mark.node
            x >= n.left && x <= n.right && y >= n.top && y <= n.bottom
        }
        ?.node?.label
        ?.takeIf { it.isNotBlank() }

    suspend fun capabilities(): DeviceCapabilities = capabilitiesProvider()

    suspend fun observe(): ToolResult = controlLock.withLock {
        val caps = capabilities()
        if (!caps.canControlScreen) {
            return@withLock fail(caps.explainUnavailable())
        }

        val service = QiQiAccessibilityService.current()
        val nodes = service?.snapshotNodes().orEmpty()
        val width = caps.screenWidth
        val height = caps.screenHeight

        val marks = SomMarker.buildMarks(nodes, width, height)
        lastMarks = marks

        val bitmap = service?.captureScreen()
        val imageDataUrl = bitmap?.let {
            val url = SomRenderer.render(it, marks)
            it.recycle()
            url
        }

        val description = buildString {
            appendLine("屏幕尺寸 ${width}x${height}，共 ${marks.size} 个可交互元素：")
            appendLine(SomMarker.describe(marks))
            appendLine()
            appendLine("下一步：用 tap_mark 点编号，或用 tap(x,y) 点坐标。")
        }

        ToolResult(
            callId = "",
            content = description,
            images = listOfNotNull(imageDataUrl),
        )
    }

    suspend fun tapMark(index: Int): ToolResult = controlLock.withLock {
        val mark = lastMarks.firstOrNull { it.index == index }
            ?: return@withLock fail("编号 #$index 不存在。请先调用 observe_screen 获取当前界面。")
        val service = QiQiAccessibilityService.current() ?: return@withLock fail("无障碍服务未连接")
        val ok = service.tap(mark.node.centerX, mark.node.centerY)
        if (ok) ToolResult("", "已点击 #$index「${mark.node.label.take(30)}」")
        else fail("点击失败，目标可能已不在屏幕上")
    }

    suspend fun tap(x: Int, y: Int): ToolResult = controlLock.withLock {
        val service = QiQiAccessibilityService.current() ?: return@withLock fail("无障碍服务未连接")
        val ok = service.tap(x, y)
        if (ok) ToolResult("", "已点击 ($x, $y)") else fail("点击失败")
    }

    suspend fun longPress(x: Int, y: Int): ToolResult = controlLock.withLock {
        val service = QiQiAccessibilityService.current() ?: return@withLock fail("无障碍服务未连接")
        val ok = service.longPress(x, y)
        if (ok) ToolResult("", "已长按 ($x, $y)") else fail("长按失败")
    }

    suspend fun swipe(fromX: Int, fromY: Int, toX: Int, toY: Int): ToolResult =
        controlLock.withLock {
            val service = QiQiAccessibilityService.current() ?: return@withLock fail("无障碍服务未连接")
            val ok = service.swipe(fromX, fromY, toX, toY)
            if (ok) ToolResult("", "已滑动 ($fromX,$fromY) → ($toX,$toY)") else fail("滑动失败")
        }

    suspend fun inputText(text: String): ToolResult = controlLock.withLock {
        val service = QiQiAccessibilityService.current() ?: return@withLock fail("无障碍服务未连接")
        if (service.inputText(text)) {
            ToolResult("", "已输入 ${text.length} 个字符")
        } else {
            fail("输入失败：当前没有聚焦的输入框，或该控件不支持直接设值")
        }
    }

    suspend fun pressKey(key: String): ToolResult = controlLock.withLock {
        val service = QiQiAccessibilityService.current() ?: return@withLock fail("无障碍服务未连接")
        val ok = when (key.lowercase()) {
            "back" -> service.globalBack()
            "home" -> service.globalHome()
            "recents" -> service.globalRecents()
            else -> return@withLock fail("不支持的按键：$key（可用 back / home / recents）")
        }
        if (ok) ToolResult("", "已按下 $key") else fail("按键失败")
    }

    suspend fun currentApp(): String? = QiQiAccessibilityService.current()?.currentPackage()

    /** 启动应用。不依赖无障碍权限——这是绕开「回桌面找图标」死循环的关键。 */
    suspend fun launchApp(query: String): ToolResult = controlLock.withLock {
        val launcher = this@DeviceController.launcher
            ?: return@withLock fail("应用启动器未初始化")
        val app = launcher.find(query)
            ?: run {
                // 直接给出候选，省掉模型再调一次 list_apps 的往返
                val suggestions = launcher.suggest(query)
                val hint = if (suggestions.isEmpty()) {
                    "设备上共 ${launcher.installedApps().size} 个可启动应用，可用 list_apps 查看全部。"
                } else {
                    "相近的应用：" + suggestions.joinToString("、") { "${it.label}(${it.packageName})" }
                }
                return@withLock fail("没有找到名为「$query」的应用。$hint")
            }
        if (!launcher.launch(app.packageName)) {
            return@withLock fail("启动「${app.label}」失败，系统拒绝了这个启动请求")
        }
        ToolResult("", "已启动「${app.label}」（${app.packageName}）。请稍等再 observe_screen 查看界面。")
    }

    /** 列出已安装应用，供模型确定准确名称。 */
    suspend fun listApps(): ToolResult = controlLock.withLock {
        val launcher = this@DeviceController.launcher
            ?: return@withLock fail("应用启动器未初始化")
        ToolResult("", launcher.describe())
    }

    private fun fail(message: String) = ToolResult("", message, isError = true)
}

// ---------- 工具声明 ----------

private fun schema(build: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): JsonObject =
    buildJsonObject {
        put("type", "object")
        putJsonObject("properties") { build() }
        put("additionalProperties", false)
    }

private fun param(builder: kotlinx.serialization.json.JsonObjectBuilder, name: String, type: String, desc: String) {
    builder.putJsonObject(name) {
        put("type", type)
        put("description", desc)
    }
}

private fun parse(raw: String): JsonObject =
    if (raw.isBlank()) buildJsonObject { } else runCatching {
        Json.parseToJsonElement(raw).jsonObject
    }.getOrElse { buildJsonObject { } }

private fun JsonObject.str(name: String): String? = this[name]?.jsonPrimitive?.contentOrNull
private fun JsonObject.int(name: String): Int? = this[name]?.jsonPrimitive?.intOrNull

class ObserveScreenTool(private val controller: DeviceController) : Tool {
    override val spec = ToolSpec(
        name = "observe_screen",
        description = "查看当前手机屏幕：返回可交互元素清单（带编号）和一张标注了编号的截图。" +
            "每次操作屏幕后都应重新调用，因为界面可能已经变化。",
        parameters = schema { },
        risk = ToolRisk.READ_ONLY,
    )

    override suspend fun execute(arguments: String): ToolResult = controller.observe()
}

class TapMarkTool(private val controller: DeviceController) : Tool {
    override val spec = ToolSpec(
        name = "tap_mark",
        description = "点击 observe_screen 返回的编号元素。优先用这个而不是 tap 坐标——编号点击更精确。",
        parameters = schema { param(this, "index", "integer", "observe_screen 返回的元素编号") },
        risk = ToolRisk.SENSITIVE_WRITE,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val index = parse(arguments).int("index") ?: return ToolResult("", "缺少参数 index", isError = true)
        return controller.tapMark(index)
    }
}

class TapTool(private val controller: DeviceController) : Tool {
    override val spec = ToolSpec(
        name = "tap",
        description = "按屏幕坐标点击。仅在 tap_mark 不可用（元素没有被标注）时使用。",
        parameters = schema {
            param(this, "x", "integer", "横坐标")
            param(this, "y", "integer", "纵坐标")
        },
        risk = ToolRisk.SENSITIVE_WRITE,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val args = parse(arguments)
        val x = args.int("x") ?: return ToolResult("", "缺少参数 x", isError = true)
        val y = args.int("y") ?: return ToolResult("", "缺少参数 y", isError = true)
        return controller.tap(x, y)
    }
}

class SwipeTool(private val controller: DeviceController) : Tool {
    override val spec = ToolSpec(
        name = "swipe",
        description = "从一点滑动到另一点，用于滚动列表或切换页面。",
        parameters = schema {
            param(this, "from_x", "integer", "起点横坐标")
            param(this, "from_y", "integer", "起点纵坐标")
            param(this, "to_x", "integer", "终点横坐标")
            param(this, "to_y", "integer", "终点纵坐标")
        },
        risk = ToolRisk.SENSITIVE_WRITE,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val args = parse(arguments)
        val fx = args.int("from_x") ?: return ToolResult("", "缺少参数 from_x", isError = true)
        val fy = args.int("from_y") ?: return ToolResult("", "缺少参数 from_y", isError = true)
        val tx = args.int("to_x") ?: return ToolResult("", "缺少参数 to_x", isError = true)
        val ty = args.int("to_y") ?: return ToolResult("", "缺少参数 to_y", isError = true)
        return controller.swipe(fx, fy, tx, ty)
    }
}

class InputTextTool(private val controller: DeviceController) : Tool {
    override val spec = ToolSpec(
        name = "input_text",
        description = "向当前聚焦的输入框输入文本。需要先用 tap_mark 点中输入框使其获得焦点。",
        parameters = schema { param(this, "text", "string", "要输入的文本") },
        risk = ToolRisk.SENSITIVE_WRITE,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val text = parse(arguments).str("text") ?: return ToolResult("", "缺少参数 text", isError = true)
        return controller.inputText(text)
    }
}

class PressKeyTool(private val controller: DeviceController) : Tool {
    override val spec = ToolSpec(
        name = "press_key",
        description = "按下系统按键：back 返回、home 回主屏、recents 最近任务。",
        parameters = schema { param(this, "key", "string", "back / home / recents") },
        risk = ToolRisk.SENSITIVE_WRITE,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val key = parse(arguments).str("key") ?: return ToolResult("", "缺少参数 key", isError = true)
        return controller.pressKey(key)
    }
}

class LaunchAppTool(private val controller: DeviceController) : Tool {
    override val spec = ToolSpec(
        name = "launch_app",
        description = "按名称或包名启动一个已安装的应用。打开 App 时优先用这个，" +
            "不要按 Home 回桌面去找图标——桌面图标位置不确定，会陷入反复回桌面的死循环。",
        parameters = schema {
            param(this, "name", "string", "应用名称或包名，例如「便签」「设置」「com.android.settings」")
        },
        risk = ToolRisk.SENSITIVE_WRITE,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val name = parse(arguments).str("name") ?: return ToolResult("", "缺少参数 name", isError = true)
        return controller.launchApp(name)
    }
}

class ListAppsTool(private val controller: DeviceController) : Tool {
    override val spec = ToolSpec(
        name = "list_apps",
        description = "列出设备上已安装的可启动应用及其包名。不确定应用准确名称时先调用这个。",
        parameters = schema { },
        risk = ToolRisk.READ_ONLY,
    )

    override suspend fun execute(arguments: String): ToolResult = controller.listApps()
}

object DeviceTools {
    fun registry(controller: DeviceController): ToolRegistry = ToolRegistry(
        listOf(
            ObserveScreenTool(controller),
            LaunchAppTool(controller),
            ListAppsTool(controller),
            TapMarkTool(controller),
            TapTool(controller),
            SwipeTool(controller),
            InputTextTool(controller),
            PressKeyTool(controller),
        )
    )

    /**
     * 屏幕动作的风险重估。
     *
     * 点击/输入前看一眼目标位置的元素文本：命中敏感词表的动作升级为
     * IRREVERSIBLE，不可记忆，每次单独确认。目标不知道（tap 坐标处没有
     * 标注、或没有先 observe）时同样要求逐次确认——没有目标信息的点击
     * 不应该被批量授权。
     */
    fun screenAssessor(controller: DeviceController): CallAssessor = object : CallAssessor {
        override suspend fun assess(call: ToolCall, staticRisk: ToolRisk): CallAssessment {
            val base = CallAssessment(
                risk = staticRisk,
                sessionKey = call.name,
                memorizable = staticRisk != ToolRisk.IRREVERSIBLE,
            )
            if (staticRisk == ToolRisk.READ_ONLY) return base

            val target = when (call.name) {
                "tap_mark" -> markLabel(controller, call.arguments)
                "tap" -> controllerLabelAt(parse(call.arguments).int("x"), parse(call.arguments).int("y"))
                "input_text" -> focusedEditableLabel()
                else -> null
            }
            val hit = target?.let { ScreenSensitiveWords.match(it) }
            return when {
                hit != null -> base.copy(
                    risk = ToolRisk.IRREVERSIBLE,
                    memorizable = false,
                    reason = "目标元素「${target.take(24)}」包含敏感动作「$hit」，需要逐次确认",
                )
                call.name == "tap_mark" || call.name == "tap" ->
                    if (target == null) {
                        base.copy(
                            risk = ToolRisk.IRREVERSIBLE,
                            memorizable = false,
                            reason = "点击目标未知（未先 observe_screen），无法判断安全性，需逐次确认",
                        )
                    } else {
                        base
                    }
                else -> base
            }
        }

        private suspend fun markLabel(controller: DeviceController, arguments: String): String? {
            val index = parse(arguments).int("index") ?: return null
            return controller.markLabelAt(index)
        }

        private suspend fun controllerLabelAt(x: Int?, y: Int?): String? {
            if (x == null || y == null) return null
            return controller.labelAt(x, y)
        }

        private fun focusedEditableLabel(): String? {
            val focused = QiQiAccessibilityService.current()
                ?.snapshotNodes()
                ?.firstOrNull { it.editable && it.visible }
            return focused?.label?.takeIf { it.isNotBlank() }
        }
    }
}
