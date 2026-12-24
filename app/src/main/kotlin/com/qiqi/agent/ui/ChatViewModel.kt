package com.qiqi.agent.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewModelScope
import com.qiqi.agent.core.loop.AgentLoop
import com.qiqi.agent.core.loop.ApprovalDecision
import com.qiqi.agent.core.loop.ApprovalGate
import com.qiqi.agent.core.loop.CallAssessment
import com.qiqi.agent.core.loop.SessionApprovalGate
import com.qiqi.agent.core.loop.Budget
import com.qiqi.agent.core.loop.LoopEvent
import com.qiqi.agent.core.model.ContentPart
import com.qiqi.agent.core.model.Message
import com.qiqi.agent.core.model.ModelException
import com.qiqi.agent.core.model.ModelParams
import com.qiqi.agent.core.tool.ToolRegistry
import com.qiqi.agent.R
import com.qiqi.agent.data.CapabilityProbe
import com.qiqi.agent.data.BackgroundProbe
import com.qiqi.agent.data.BackgroundStatus
import com.qiqi.agent.data.AppearanceSettings
import com.qiqi.agent.data.GeneralSettings
import com.qiqi.agent.data.GeneralStore
import com.qiqi.agent.data.Group
import com.qiqi.agent.data.Favorite
import com.qiqi.agent.data.AppearanceStore
import com.qiqi.agent.data.ComposerAttachments
import com.qiqi.agent.data.ConversationRef
import com.qiqi.agent.data.ConversationReferences
import com.qiqi.agent.data.EnvRules
import com.qiqi.agent.data.EnvStore
import com.qiqi.agent.data.EnvVar
import com.qiqi.agent.data.PendingAttachment
import com.qiqi.agent.data.SessionStore
import com.qiqi.agent.data.SessionTitle
import com.qiqi.agent.data.StatsCalculator
import com.qiqi.agent.data.StoredSession
import com.qiqi.agent.data.UsageStats
import com.qiqi.agent.data.WorkspaceExport
import com.qiqi.agent.data.ZipPreview
import com.qiqi.agent.data.toDomain
import com.qiqi.agent.data.toStored
import com.qiqi.agent.data.ProviderStore
import com.qiqi.agent.device.AppLauncher
import com.qiqi.agent.device.DeviceCapabilities
import com.qiqi.agent.device.DeviceController
import com.qiqi.agent.device.DeviceTools
import com.qiqi.agent.device.CalendarTools
import com.qiqi.agent.browser.BrowserEngine
import com.qiqi.agent.browser.BrowserPage
import com.qiqi.agent.browser.BrowserSettings
import com.qiqi.agent.browser.BrowserSettingsStore
import com.qiqi.agent.browser.BrowserTools
import com.qiqi.agent.browser.WebSearchTools
import com.qiqi.agent.data.McpStore
import com.qiqi.agent.sandbox.SandboxInstaller
import com.qiqi.agent.sandbox.SandboxLayout
import com.qiqi.agent.sandbox.SandboxRunner
import com.qiqi.agent.task.ScheduleTools
import com.qiqi.agent.task.CloudNoticeRelay
import com.qiqi.agent.task.ScheduledTask
import com.qiqi.agent.task.TaskEvent
import com.qiqi.agent.task.TaskTrigger
import com.qiqi.agent.task.TaskRunner
import com.qiqi.agent.task.TaskScheduler
import com.qiqi.agent.task.TaskStore
import com.qiqi.agent.dream.DreamRunner
import com.qiqi.agent.dream.DreamScheduler
import com.qiqi.agent.im.ImService
import com.qiqi.agent.im.ImStore
import com.qiqi.agent.sandbox.SandboxState
import com.qiqi.agent.sandbox.SandboxTools
import com.qiqi.agent.mcp.McpManager
import com.qiqi.agent.mcp.McpServerConfig
import com.qiqi.agent.memory.MemoryStore
import com.qiqi.agent.memory.MemoryTools
import com.qiqi.agent.skill.GitHubRef
import com.qiqi.agent.skill.Skill
import com.qiqi.agent.skill.SkillStore
import com.qiqi.agent.skill.SkillTools
import com.qiqi.agent.skills.SkillFetcher
import com.qiqi.agent.provider.ActiveSelection
import com.qiqi.agent.provider.ModelClientFactory
import com.qiqi.agent.provider.ProbeResult
import com.qiqi.agent.provider.ProviderCatalogState
import com.qiqi.agent.provider.ProviderProfile
import com.qiqi.agent.provider.ProviderProbe
import com.qiqi.agent.tools.BuiltinTools
import com.qiqi.agent.ui.theme.AppearanceHolder
import com.qiqi.agent.voice.EdgeSpeaker
import com.qiqi.agent.voice.SpeakTool
import com.qiqi.agent.voice.Speaker
import com.qiqi.agent.voice.SpeechApiProtocol
import com.qiqi.agent.voice.SpeechEngine
import com.qiqi.agent.voice.SpeechProviderProfile
import com.qiqi.agent.voice.VoiceAsr
import com.qiqi.agent.voice.VoiceCallPhase
import com.qiqi.agent.voice.VoiceCatalogClient
import com.qiqi.agent.voice.VoiceEngine
import com.qiqi.agent.voice.VoiceModelOption
import com.qiqi.agent.voice.VoiceOption
import com.qiqi.agent.voice.VoiceProviderProfile
import com.qiqi.agent.voice.VoiceSettings
import com.qiqi.agent.voice.VoiceStore
import com.qiqi.agent.voice.VoiceSynth
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.util.UUID

/** 界面上的消息。与领域模型分开，避免 UI 直接依赖协议细节。 */
data class UiMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: Role,
    val text: String = "",
    val toolName: String? = null,
    val isError: Boolean = false,
    /** 工具返回的图片（data URL），用于在气泡里展示截图。 */
    val image: String? = null,
    /** 用户发的图片（data URL），显示在用户气泡上方。 */
    val images: List<String> = emptyList(),
    /** 这条消息由定时任务产生时，值是任务名。 */
    val taskName: String? = null,
    /** 模型的思考过程。与正文分开展示，不参与朗读。 */
    val reasoning: String = "",
    /** 思考耗时（毫秒）。第一段正文出现时结算，用于「思考完成（耗时 x 秒）」。 */
    val reasoningMs: Long = 0,
    /** 这一轮的 token 用量，显示在操作栏右侧。 */
    val tokens: Int = 0,
    /** 本轮请求的输入 token（上下文大小），面板里显示为「输入」。 */
    val promptTokens: Int = 0,
    /** 本轮生成的输出 token 数，「速度」按它除以耗时算。 */
    val completionTokens: Int = 0,
    /** 本轮模型生成耗时（毫秒），多个模型调用时累加。 */
    val durationMs: Long = 0,
    /** 产生这条消息的时间，用于时间分隔。 */
    val at: Long = System.currentTimeMillis(),
    /** 工具调用的参数原文，用于展开时显示命令。 */
    val toolArguments: String = "",
    /** 工具调用的 callId，重开会话后按它把名称、参数和结果重新对上。 */
    val callId: String? = null,
    /** 模型对这一句话的说明（「打开携程」），状态行与折叠摘要优先显示它。 */
    val step: String = "",
    /** 群聊里这条助手消息是哪个 Bot 说的。 */
    val author: String? = null,
    /** 这条用户消息引用的原文（「说话人：内容」），仅用于展示。 */
    val quote: String? = null,
    val inputText: String? = null,
    val conversationRefs: List<ConversationRef> = emptyList(),
    /** 用户这条消息携带的非图片附件（文件/音频），点击可打开或播放。 */
    val attachments: List<ChatAttachment> = emptyList(),
) {
    /** 收起时显示的一行摘要：取参数里最有信息量的一个字段。 */
    val argumentSummary: String
        get() = summarizeArguments(toolArguments)

    /** 展开时显示的完整参数。 */
    val argumentDetail: String
        get() = toolArguments.take(1200)

    /** 状态行与折叠摘要显示的文字：模型给的 step 优先，其次参数摘要，最后工具名。 */
    val displayLabel: String
        get() = step.takeIf { it.isMeaningful() }
            ?: argumentSummary.ifBlank { toolName ?: "工具" }

    enum class Role { USER, ASSISTANT, TOOL, SYSTEM }
}

/**
 * 模型有时把 step 写成「.」或「…」，那不算一句话：没有字母、数字或汉字的一律丢掉，
 * 免得工具组标题只剩一个孤零零的标点。
 */
private fun String.isMeaningful(): Boolean =
    isNotBlank() && any { it.isLetterOrDigit() || it.code in 0x4E00..0x9FFF }

/**
 * 从工具参数里挑一句能看懂的话。
 *
 * 参数是 JSON，直接平铺出来全是引号和括号；按已知字段名取最像「意图」的值，
 * 例如命令、路径、提示词，都没有时才退回原文。
 */
private fun summarizeArguments(raw: String): String {
    if (raw.isBlank()) return ""
    val json = runCatching {
        kotlinx.serialization.json.Json.parseToJsonElement(raw).jsonObject
    }.getOrNull() ?: return raw.take(60)

    val preferred = listOf(
        "command", "cmd", "script", "query", "text", "prompt",
        "path", "url", "name", "app", "package",
    )
    preferred.forEach { key ->
        val value = (json[key] as? kotlinx.serialization.json.JsonPrimitive)?.content
        if (!value.isNullOrBlank()) return value.replace(Regex("\\s+"), " ").take(60)
    }
    return raw.take(60)
}

/** 输入栏引用的一条消息。 */
data class QuoteRef(
    val messageId: String,
    val speaker: String,
    val text: String,
)

/** 引用对话候选列表里的一行：标题 + 最近一句预览。 */
data class QuoteConversation(
    val sessionId: String,
    val title: String,
    val preview: String,
    val updatedAt: Long,
)

/** 一条搜索结果：命中的会话与内容片段。 */
data class SearchResult(
    val sessionId: String,
    val sessionTitle: String,
    val snippet: String,
    val messageIndex: Int = -1,
) {
    val key: String get() = "$sessionId-$messageIndex"
}

data class PendingApproval(
    val callId: String,
    val toolName: String,
    val arguments: String,
    val risk: com.qiqi.agent.core.model.ToolRisk,
    /** 命中敏感条件的原因，显示在审批卡上。 */
    val reason: String? = null,
    /** false 时隐藏「都允许」，只留允许一次与拒绝。 */
    val memorizable: Boolean = true,
)

/** 屏幕已交给用户，等待其亲自完成密码/验证码/支付等步骤。 */
data class PendingHandOver(
    val callId: String,
    val toolName: String,
    val arguments: String,
)

/**
 * 本轮上下文会超过模型窗口。发送前先把买卖摆给用户看清楚：
 * 现在是约 [used] token，窗口 [window]，超了就会被上游截掉。
 */
data class ContextGuardInfo(
    val used: Int,
    val window: Int,
    val message: String,
) {
    /** 窗口里还装得下多少；已经超了就是负数。 */
    val room: Int get() = window - used
}

/** 内置阅读器的状态。 */
data class FileViewerState(
    val path: String,
    val name: String,
    val kind: Kind,
    val text: String = "",
    val sizeBytes: Long = 0,
    val error: String? = null,
    val zipEntries: List<com.qiqi.agent.data.ZipPreview.Entry> = emptyList(),
) {
    enum class Kind { TEXT, HTML, IMAGE, BINARY, ZIP }

    /** 纯文本总是能改；HTML 在源码读出来之后也能改。图片与二进制不能。 */
    val editable: Boolean
        get() = error == null && (kind == Kind.TEXT || (kind == Kind.HTML && text.isNotEmpty()))
}

private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
private val ZIP_EXTENSIONS = setOf("zip")
private val HTML_EXTENSIONS = setOf("html", "htm")

/** 文本预览上限 2MB。 */
private const val MAX_TEXT_PREVIEW = 2_000_000L

/** 记忆引擎页的一层：抬头 + 条目。 */
data class EngineGroup(
    val key: String,
    val label: String,
    val items: List<com.qiqi.agent.memory.MemoryItem>,
)

/** 终端里的一行：命令、输出、错误各用一种颜色。 */
data class TerminalLine(
    val text: String,
    val kind: Kind = Kind.OUTPUT,
) {
    enum class Kind { COMMAND, OUTPUT, ERROR, INFO }
}

/** 群聊编辑页的临时状态。 */
data class GroupDraft(
    /** 编辑已有群聊时是它的 id；新建为 null。 */
    val groupId: String? = null,
    val title: String = "",
    val memberIds: List<String> = emptyList(),
    val mode: GroupReplyMode = GroupReplyMode.ALL,
)

/** 供应商编辑界面的临时状态。 */
data class ProviderDraft(
    val id: String? = null,
    val name: String = "",
    val protocolId: String = "openai",
    val baseUrl: String = "",
    val apiKey: String = "",
    /** 备用 Key，一行一个。 */
    val extraKeys: String = "",
    val apiPath: String = com.qiqi.agent.provider.ProviderProfile.DEFAULT_API_PATH,
    val headers: Map<String, String> = emptyMap(),
    val modelProfiles: List<com.qiqi.agent.provider.ModelProfile> = emptyList(),
    val selectedModel: String = "",
    val enabled: Boolean = true,
    /** 走 /responses 接口。 */
    val responsesApi: Boolean = false,
    /** 回传历史思考过程。 */
    val resendReasoning: Boolean = false,
    /** 允许查询账户余额。 */
    val queryBalance: Boolean = false,
    val fetching: Boolean = false,
    val testing: Boolean = false,
    val fetchMessage: String? = null,
    val fetchOk: Boolean = false,
    val testMessage: String? = null,
    val testOk: Boolean = false,
    /** 已拉取、还没加入配置的模型，供「可用模型」抽屉使用。 */
    val availableModels: List<String> = emptyList(),
    val availableModelDetails: List<com.qiqi.agent.provider.ModelMetadata> = emptyList(),
    val availableOpen: Boolean = false,
) {
    val isNew: Boolean get() = id == null

    fun configuration(): ProviderDraft = copy(
        fetching = false, testing = false, fetchMessage = null, fetchOk = false,
        testMessage = null, testOk = false, availableModels = emptyList(),
        availableModelDetails = emptyList(), availableOpen = false,
    )

    fun withModel(model: com.qiqi.agent.provider.ModelProfile, originalName: String?): ProviderDraft = copy(
        modelProfiles = if (modelProfiles.any { it.id == model.id }) {
            modelProfiles.map { if (it.id == model.id) model else it }
        } else modelProfiles + model,
        selectedModel = if (selectedModel == originalName) model.name else selectedModel.ifBlank { model.name },
    )
}

/** 形象工作室里一张候选图的状态。 */
sealed interface FaceSlot {
    data object Empty : FaceSlot

    data object Loading : FaceSlot

    data class Ready(val bitmap: androidx.compose.ui.graphics.ImageBitmap) : FaceSlot

    data class Failed(val message: String) : FaceSlot
}

/** 任务编辑器里正在填的表单。页面被 pop 重建时靠它把输入找回来。 */
data class TaskEditorDraft(
    val id: String? = null,
    val name: String = "",
    val prompt: String = "",
    val enabled: Boolean = true,
    val trigger: TaskTrigger = TaskTrigger.DAILY,
    val event: TaskEvent = TaskEvent.BOOT,
    val timeZone: String = "",
    val hour: String = "8",
    val minute: String = "00",
    val interval: String = "60",
    val delay: String = "3",
    val newSession: Boolean = false,
    val sessionId: String? = null,
    val notice: String = "",
    val noticeTitle: String = "",
    val cloudRelay: Boolean = true,
    val scroll: Int = 0,
)

data class ChatUiState(
    val sessions: List<StoredSession> = emptyList(),
    val currentSessionId: String? = null,
    /** 会话还没从磁盘恢复完。此时不要画空状态，否则启动会闪一帧「你好」。 */
    val restoringSession: Boolean = true,
    val messages: List<UiMessage> = emptyList(),
    val input: String = "",
    /** 待发送附件。发送后清空，文件本身留在工作区。 */
    val attachments: List<PendingAttachment> = emptyList(),
    /** 正在引用的对话；发送时附在正文前并显示在气泡里。 */
    val quote: QuoteRef? = null,
    /** 输入栏里被 @ 引用的对话（「引用对话」菜单项），发送时以 <referenced_conversations> 带给模型。 */
    val referencedConversations: List<ConversationRef> = emptyList(),
    /** 引用对话候选列表。 */
    val quoteConversations: List<QuoteConversation> = emptyList(),
    /** 引用对话候选列表是否打开（输入框末尾的 @ 触发）。 */
    val quotePickerOpen: Boolean = false,
    val quotePickerBusy: Boolean = false,
    /** 计划模式：只做只读调研，不给写类工具。 */
    val planMode: Boolean = false,
    /** 本会话目标，非空时写进系统提示。 */
    val goal: String? = null,
    /** 正在等用户选照片 / 选文件 / 拍照。由 Activity 拉起选择器后清掉。 */
    val photoPicking: Boolean = false,
    val filePicking: Boolean = false,
    val cameraPicking: Boolean = false,
    val isRunning: Boolean = false,
    val preparingSend: Boolean = false,
    /** 已暂停。暂停时保留当前内容，等待用户继续或发新消息。 */
    val paused: Boolean = false,
    val pendingApproval: PendingApproval? = null,
    val pendingHandOver: PendingHandOver? = null,
    val error: String? = null,
    val providers: ProviderCatalogState = ProviderCatalogState(),
    val draft: ProviderDraft? = null,
    val providerBaseline: ProviderDraft? = null,
    val capabilities: DeviceCapabilities = DeviceCapabilities(),
    /** 后台运行的三项基础权限。 */
    val background: BackgroundStatus = BackgroundStatus(),
    /** 悬浮窗权限。没开时审批会退回 App 内对话框（会打断任务）。 */
    val canFloat: Boolean = false,
    /** MCP 服务器配置。 */
    val mcpServers: List<McpServerConfig> = emptyList(),
    /** 正在等待 OAuth 授权的服务器配置。 */
    val mcpOAuthWaiting: McpServerConfig? = null,
    val mcpOAuthMessage: String? = null,
    /** 每个服务器的连接状态文案。 */
    val mcpStatus: Map<String, String> = emptyMap(),
    /** 正在验证/连接的 MCP 应用 id。 */
    val mcpBusy: String? = null,
    /** MCP 应用详情页的提示文案（连接结果、失败原因）。 */
    val mcpDetailMessage: Map<String, String> = emptyMap(),
    /** 是否允许模型操控屏幕。用户可单独关掉。 */
    val deviceControlEnabled: Boolean = true,
    /** 页面栈，最后一个是当前页。返回即 pop。 */
    val stack: List<Screen> = listOf(Screen.Chat),
    val sessionMenuOpen: Boolean = false,
    /** 点了主对话的删除：弹框告知要先去设置里换主对话。 */
    val mainSessionDeleteBlocked: Boolean = false,
    /** 上下文窗口面板。 */
    val contextSheetOpen: Boolean = false,
    /** 上下文占用估算，打开面板或跑完一轮时刷新。 */
    val contextUsage: ContextUsage? = null,
    /** 临时对话：只在内存里，退出后不进历史。 */
    val tempChat: Boolean = false,
    /** 早前对话压缩成的摘要，只影响发给模型的历史。 */
    val contextSummary: String? = null,
    /** 已压进摘要的消息条数（不含系统提示）。 */
    val summaryUpTo: Int = 0,
    val summaryWatermarkVersion: Int = 0,
    val compressing: Boolean = false,
    /** 非空时说明本轮上下文会超过模型窗口，等用户决定。 */
    val contextGuard: ContextGuardInfo? = null,
    /** 群聊编辑页的草稿；非空时盖住整页。 */
    val groupDraft: GroupDraft? = null,
    /** 当前所有者如果是群聊，这里是它的 id；此时 activeBotId 为 null。 */
    val activeGroupId: String? = null,
    /** 所有群聊。 */
    val groups: List<Group> = emptyList(),
    val searchQuery: String = "",
    val searchResults: List<SearchResult> = emptyList(),
    /** 收藏的消息，只存正文快照。 */
    val favorites: List<Favorite> = emptyList(),
    /** 会话内查找：输入框与命中下标。 */
    val findOpen: Boolean = false,
    val findQuery: String = "",
    /** 跳到这条消息时高亮一下，避免用户不知道跳到了哪里。 */
    val highlightMessageId: String? = null,
    /** 记忆引擎页：当前可见各层与条目。 */
    val engineGroups: List<EngineGroup> = emptyList(),
    /** 记忆引擎页的筛选词。 */
    val engineQuery: String = "",
    /** 备份页：勾选项、进度与结果。 */
    val backupChat: Boolean = true,
    val backupFiles: Boolean = true,
    /** 非空表示正在等 SAF 选择器："export" / "import"。 */
    val backupPicking: String? = null,
    val backupRunning: Boolean = false,
    val backupMessage: String? = null,
    /** 云端同步页：服务器地址、账号、云端元信息与状态。 */
    val cloudBaseUrl: String = "",
    val cloudAccount: com.qiqi.agent.data.CloudAccount? = null,
    val cloudMeta: com.qiqi.agent.data.CloudSyncMeta? = null,
    val cloudBusy: Boolean = false,
    val cloudMessage: String? = null,
    /** 云端 IM：Telegram 由服务器长轮询托管，手机不用开着。 */
    val cloudImOn: Boolean = false,
    val cloudImMessage: String? = null,
    /** 首次启动的账号页：未跳过且未登录时为 true。 */
    val showWelcome: Boolean = false,
    /** 账号页的错误提示。 */
    val welcomeMessage: String? = null,
    /** 验证码是否已发出，用于在界面上提示。 */
    val codeSent: Boolean = false,
    /** 七站的额度与状态，登录后才有。 */
    val qizhanQuota: Long = 0,
    val qizhanUsedQuota: Long = 0,
    val qizhanMessage: String? = null,
    /** 记忆图谱的节点与连线。 */
    val memoryGraph: com.qiqi.agent.memory.MemoryGraphData? = null,
    /** 图谱上被点中的节点 id。 */
    val graphSelectedId: String? = null,
    /** 终端回显。 */
    val terminalLines: List<TerminalLine> = emptyList(),
    val terminalInput: String = "",
    val terminalRunning: Boolean = false,
    /** 沙箱安装状态。 */
    val sandbox: SandboxState = SandboxState(),
    val sandboxInstalling: Boolean = false,
    val sandboxMessage: String? = null,
    val nodeInstalling: Boolean = false,
    val nodeMessage: String? = null,
    /** 自检报告，独立于安装提示，否则会被 describe() 覆盖。 */
    val sandboxDiagnosis: List<String> = emptyList(),
    val sandboxDiagnosing: Boolean = false,
    /** 定时任务列表。 */
    val tasks: List<ScheduledTask> = emptyList(),
    /** Bot 详情页当前页签。放在这里而不是 Composable 里：进子页再返回时页面会重建。 */
    val botProfilePane: Int = 0,
    /** 页签属于哪个 Bot。换了 Bot 要重置，否则 A 的页签会串到 B。 */
    val botProfilePaneOwner: String? = null,
    /** 形象页正在编辑的描述与风格，同样按 Bot 隔离。 */
    val botLookPrompt: String = "",
    val botLookStyle: String = "",
    /** 「自定义风格」选项时用户填写的风格描述。 */
    val botLookCustomStyle: String = "",
    val botLookOwner: String? = null,

    /** 聊天列表滚动位置：页面被重建时靠它回到原处。 */
    val chatScrollIndex: Int = 0,
    val chatScrollOffset: Int = 0,
    val chatScrollSessionId: String? = null,

    /** 各轮过程（工具/思考）的折叠状态，键是轮的 turnKey。 */
    val collapsedTurns: Map<String, Boolean> = emptyMap(),

    /** 上一轮结束后短暂的笑 / 惊表情，过了就回到待命。 */
    val faceAfterglow: FaceMood? = null,

    /** 形象工作室选择的图像供应商与模型。 */
    val faceProviderId: String? = null,
    val faceModel: String? = null,
    /** 形象工作室：四张候选图各自的状态（空 / 画中 / 画好了 / 失败）。 */
    val faceSlots: List<FaceSlot> = List(4) { FaceSlot.Empty },
    /** 正在画四张。 */
    val faceDrawing: Boolean = false,
    /** 各状态图的进度：已画好几张 / 共几张。 */
    val faceMoodDone: Int = 0,
    val faceMoodTotal: Int = 0,
    /** 形象相关的一次性提示，例如「没配图像模型」。 */
    val faceMessage: String? = null,

    /** 形象工作室自选视频的选择与预览。 */
    val faceClipPicking: Boolean = false,
    val faceClipBotId: String? = null,
    val faceClipMood: FaceMood? = null,
    val faceClipStage: com.qiqi.agent.data.BotFaces.ClipStage? = null,
    val faceClipMessage: String? = null,
    val faceMotionBusy: Boolean = false,
    val faceMotionProgress: String? = null,

    /** 各设置页当前页签。页面 pop 后 Composable 会重建，只能存这里。 */
    val backupTab: Int = 0,
    val mcpTab: Int = 0,
    val providerEditTab: Int = 0,
    val providerModelTab: Int = 0,
    val providerModelListIndex: Int = 0,
    val providerModelListOffset: Int = 0,
    val providerModelQuery: String = "",

    /** 输入到一半的表单，跨页面保留。 */
    val imTokenDraft: String = "",
    val imSecretDraft: String = "",
    val cloudEmailDraft: String = "",
    val cloudPasswordDraft: String = "",
    val cloudCodeDraft: String = "",
    val skillPasteDraft: String = "",
    val skillPasteOpen: Boolean = false,
    val skillGithubOpen: Boolean = false,
    val skillGithubDraft: String = "",
    val memoryAddText: String = "",
    val memoryEditText: String = "",
    val taskEditorDraft: TaskEditorDraft? = null,
    val browserUrlDraft: String = "",
    val envKeyDraft: String = "",
    val envValueDraft: String = "",
    /** 语音播报设置。 */
    val voice: VoiceSettings = VoiceSettings(),
    val voiceCatalogBusy: String? = null,
    val voiceCatalogMessage: String? = null,
    val voiceRecognitionActive: Boolean = false,
    val voiceRecognitionRequestId: Int = 0,
    val voiceRecognitionPartial: String = "",
    val voiceAsrRecording: Boolean = false,
    val voiceAsrBusy: Boolean = false,
    val voiceInputMessage: String? = null,
    val voiceCallActive: Boolean = false,
    val voiceCallPhase: VoiceCallPhase = VoiceCallPhase.IDLE,
    val voiceCallError: String? = null,
    /** 正在朗读的消息 id，用于把按钮变成停止。 */
    val speakingMessageId: String? = null,
    /** 已安装技能。 */
    val skills: List<Skill> = emptyList(),
    /** 正在查看的技能。 */
    val skillDetail: Skill? = null,
    /** 技能页的提示文案（安装结果等）。 */
    val skillMessage: String? = null,
    /** 正在编辑的模型。非空时盖住供应商编辑页。 */
    val modelDraft: com.qiqi.agent.provider.ModelProfile? = null,
    val modelOriginal: com.qiqi.agent.provider.ModelProfile? = null,
    val modelDetecting: Boolean = false,
    val modelDetectMessage: String? = null,
    val modelExtraBodyDraft: String = "",
    /** 正在等用户选技能文件。由 Activity 拉起 SAF 后清掉。 */
    val skillPicking: Boolean = false,
    /** 一次性提示，例如「已复制」。 */
    val toast: String? = null,
    /** 正在弹操作面板的消息 id。由页面顶层渲染，不放在消息行里。 */
    val menuMessageId: String? = null,
    /** 正在弹「用量」面板的消息 id。 */
    val usageMessageId: String? = null,
    /** 长按用户消息弹出的菜单。 */
    val userMenuMessageId: String? = null,
    /** 正在对这条消息做文字选择（长按菜单里点「选择文字」进入）。 */
    val selectingTextId: String? = null,
    /** 工作区当前目录（相对工作区根，空表示根）。 */
    val workspacePath: String = "",
    val workspaceEntries: List<WorkspaceEntry> = emptyList(),
    /** 正在预览的文件。 */
    /** 内置阅读器的当前文件；非空时盖住整页。 */
    val fileViewer: FileViewerState? = null,
    /** 已沉淀的人格画像。 */
    val soul: com.qiqi.agent.persona.Soul = com.qiqi.agent.persona.Soul(),
    val soulDistilling: Boolean = false,
    val soulMessage: String? = null,
    /** 搜索服务配置。 */
    val search: com.qiqi.agent.browser.SearchConfig = com.qiqi.agent.browser.SearchConfig(),
    val searchMessage: String? = null,
    val searchTesting: Boolean = false,
    /** 记忆全文与最近一次操作的提示。 */
    val memoryContent: String = "",
    /** 统计看板的数据，打开页面时现算。 */
    val stats: UsageStats = UsageStats(),
    /** 自定义环境变量。 */
    val envVars: List<EnvVar> = emptyList(),
    /** 外观设置。与主题单例保持同步。 */
    val appearance: AppearanceSettings = AppearanceHolder.current,
    /** 通用设置：上下文长度、预算与交互开关。 */
    val general: GeneralSettings = GeneralSettings(),
    /** 立即复盘的运行状态与结果提示。 */
    val dreamRunning: Boolean = false,
    val dreamMessage: String? = null,
    /** IM 接入配置。 */
    val im: com.qiqi.agent.im.ImState = com.qiqi.agent.im.ImState(),
    /** 已存过密钥的渠道 id。密钥本身不读进内存，页面只需要知道“有没有”。 */
    val imSecretChannels: Set<String> = emptySet(),
    /** QQ 扫码绑定：是否还在等结果、给页面的提示。 */
    val qqScanWaiting: Boolean = false,
    val qqScanMessage: String = "",
    /** 微信扫码绑定：二维码内容（渲染成图）、状态提示、是否在等配对码。 */
    val wechatQrContent: String = "",
    val wechatScanMessage: String = "",
    val wechatScanning: Boolean = false,
    val wechatNeedCode: Boolean = false,
    val wechatCodeInput: String = "",
    /** 浏览器设置：搜索引擎与用户代理。 */
    val browser: BrowserSettings = BrowserSettings(),
    /** 正在清站点数据。 */
    val browserClearing: Boolean = false,
    /** 上一次清站点数据的结果。 */
    val browserClearResult: String? = null,
    /** 浏览器面板当前显示的页面。 */
    val browserPage: BrowserPage = BrowserPage(),
    /** 浏览器书签与浏览记录。 */
    val bookmarks: List<com.qiqi.agent.browser.Bookmark> = emptyList(),
    val history: List<com.qiqi.agent.browser.HistoryEntry> = emptyList(),
    /** 按用途分工的模型。 */
    val roles: com.qiqi.agent.data.ModelRoles = com.qiqi.agent.data.ModelRoles(),
    /** 所有 Bot。 */
    val bots: List<com.qiqi.agent.data.Bot> = emptyList(),
    /** 当前使用的 Bot，null 表示用七七自己的身份。 */
    val activeBotId: String? = null,
    /** Bots 列表的搜索词。 */
    val botQuery: String = "",
    /** 正在编辑的 Bot。 */
    val botDraft: com.qiqi.agent.data.Bot? = null,
    /** 正在拉起系统选图器选头像。 */
    val avatarPicking: Boolean = false,
    /** 头像图片读不出来时的提示。 */
    val botAvatarError: String? = null,
    /** 顶栏点开的 Bot 切换面板。 */
    val botSwitcherOpen: Boolean = false,
    /** Bot 设置页里正在看的记忆全文。 */
    val botMemoryContent: String = "",
    /** Bot 设置页里正在看的 Soul。 */
    val botSoul: com.qiqi.agent.persona.Soul = com.qiqi.agent.persona.Soul(),
    /** 正在为某个 Bot 跑一次进化。 */
    val botEvolving: Boolean = false,
    /** 进化的结果提示。 */
    val botEvolveMessage: String? = null,
    /** 进化页里展示的记忆字数，打开页面时现读。 */
    val botEvolveMemoryChars: Int = 0,
    /** 当前可用的工具数量，关于页展示用。 */
    val toolCount: Int = 0,
    /** 技能相关的耗时操作（下载、导出）正在进行。 */
    val skillBusy: Boolean = false,
    /** 工作区正在打包导出。 */
    val workspaceExporting: Boolean = false,
    /** 上一次工作区导出的结果。 */
    val workspaceMessage: String? = null,
    /** 是否正在等用户选背景图。 */
    val backgroundPicking: Boolean = false,
    val memoryMessage: String? = null,
    /** 设置页顶部的应用身份：名字、头像与签名。 */
    val profile: com.qiqi.agent.data.AppProfile = com.qiqi.agent.data.AppProfile(),
    /** 正在等用户选应用头像图。 */
    val profileAvatarPicking: Boolean = false,
    val profileAvatarError: String? = null,
    /** 非空时弹出编辑名字与签名的对话框。 */
    val profileEditing: Boolean = false,
) {
    val effectiveProvider: ProviderProfile? get() = providers.effectiveProvider
    val effectiveModel: String? get() = providers.effectiveModel

    /** 形象当前表情：等审批 → 等你回复，在跑 → 干活中，其余看上一轮的余晖。 */
    val faceMood: FaceMood
        get() = when {
            pendingApproval != null || pendingHandOver != null -> FaceMood.WAITING
            isRunning -> FaceMood.WORKING
            else -> faceAfterglow ?: FaceMood.IDLE
        }

    /** 没有任何可用供应商时，首屏要引导用户去配置。 */
    val needsSetup: Boolean get() = providers.profiles.none { it.isUsable }

    /** 当前页面。 */
    val current: Screen get() = stack.lastOrNull() ?: Screen.Chat

    /** 是否还有上一页可退。栈底是聊天页，再退就交给系统处理。 */
    val canGoBack: Boolean get() = stack.size > 1

    /** 顶栏显示的会话标题。 */
    val currentTitle: String
        get() = sessions.firstOrNull { it.id == currentSessionId }?.title ?: "新对话"

    /** 输入框里显示的模型名，格式与 BotHub 一致：供应商/模型。 */
    val modelLabel: String
        get() {
            val provider = effectiveProvider ?: return "未配置模型"
            val model = effectiveModel ?: return provider.name
            return "${provider.name}/$model"
        }

    /** 设置页「默认模型」一行的副标题：当前快速模型。 */
    val fastModelLabel: String
        get() = roleModelLabel(com.qiqi.agent.data.ModelRole.FAST, roles, providers)

    /** 当前 Bot。切到群聊时为 null。 */
    val activeBot: com.qiqi.agent.data.Bot?
        get() = activeBotId?.let { id -> bots.firstOrNull { it.id == id } }

    /** 群聊会话：当前群下的会话。 */
    val botSessions: List<StoredSession>
        get() = sessions.filter { session ->
            val group = activeGroupId
            if (group != null) session.groupId == group else session.botId == activeBotId
        }

    /** 当前会话的群。单聊为 null。 */
    val currentSession: StoredSession?
        get() = sessions.firstOrNull { it.id == currentSessionId }

    /** 当前打开的群；没开群聊为 null。 */
    val activeGroup: Group?
        get() = activeGroupId?.let { id -> groups.firstOrNull { it.id == id } }

    /** 当前会话所属的群。 */
    val currentGroup: Group?
        get() = currentSession?.groupId?.let { id -> groups.firstOrNull { it.id == id } }

    /** 当前会话的群成员 Bot。 */
    val groupMembers: List<com.qiqi.agent.data.Bot>
        get() {
            val ids = currentGroup?.memberIds ?: return emptyList()
            return ids.mapNotNull { id -> bots.firstOrNull { it.id == id } }
        }

    val isGroupChat: Boolean get() = currentGroup != null

    /** 顶栏标题：群聊用群名，单聊用 Bot 名。 */
    val chatTitle: String
        get() {
            val group = currentGroup
            if (group != null) return group.name.ifBlank { "群聊" }
            return activeBot?.name?.ifBlank { "未命名" } ?: appName
        }

    /** 设置页「Bots」一行的副标题。 */
    val activeBotLabel: String
        get() = activeBot?.let { "${it.avatar} ${it.name}" } ?: "未选择，使用七七默认人格"

    /** 工具是否真正可用：既要在设置里开着，也要系统权限到位。 */
    val canControlDevice: Boolean
        get() = deviceControlEnabled && capabilities.canControlScreen

    /** 界面上的应用名字：用户改过就用它，没改过还是「七七」。 */
    val appName: String get() = profile.displayName
}

private fun parseModelExtraBody(text: String): Map<String, String> = buildMap {
    text.lineSequence().forEach { line ->
        val index = line.indexOf('=')
        if (index <= 0) return@forEach
        val key = line.substring(0, index).trim()
        if (key.isNotEmpty()) put(key, line.substring(index + 1).trim())
    }
}

private fun isModelExtraBodyValid(text: String): Boolean = text.lineSequence().all { line ->
    line.isBlank() || line.indexOf('=') > 0 && line.substring(0, line.indexOf('=')).isNotBlank()
}

/** 默认 Bot 的一次性标记，存在 SharedPreferences 里。 */
private const val KEY_DEFAULT_BOT = "default_bot_added"

class ChatViewModel(app: Application) : AndroidViewModel(app) {

    private val sessionStore = SessionStore(app)
    private val groupStore = com.qiqi.agent.data.GroupStore(app)
    private val favoritesStore = com.qiqi.agent.data.FavoritesStore(app)
    private val backupManager = com.qiqi.agent.data.BackupManager(app)
    private val cloudSync = com.qiqi.agent.data.CloudSyncClient(app)
    /** 账号页只出现一次：跳过或登录后写盘，之后不再拦。 */
    private val welcomePrefs = app.getSharedPreferences("qiqi_welcome", android.content.Context.MODE_PRIVATE)
    /** 分层记忆：对话 / Bot / 群 / 全局各一个文件，默认开启。 */
    private val memoryEngine = com.qiqi.agent.memory.MemoryEngine(
        File(app.filesDir, "memory-engine"),
    )
    private val historyIndex = com.qiqi.agent.history.HistoryIndex(app)
    private val providerStore = ProviderStore(app)
    private val probe = ProviderProbe()
    private val workspace = File(app.filesDir, "workspace").apply { mkdirs() }

    /** 设备能力在每次用到时重新探测：用户可能刚在系统设置里开了无障碍。 */
    /** 悬浮审批卡片。需要 SYSTEM_ALERT_WINDOW 权限，没有时回退到 App 内对话框。 */
    private val floatingApproval = FloatingApproval(app)

    private val skillsRoot = File(app.filesDir, "skills")
    private val skillStore = SkillStore(skillsRoot)
    private val skillFetcher = SkillFetcher()
    private val memoryStore = MemoryStore(File(app.filesDir, "MEMORY.md"))
    private val mcpManager = McpManager()
    private val mcpStore = McpStore(app)
    private val oauthClient = com.qiqi.agent.mcp.OAuthClient(app)
    private val browserSettingsStore = BrowserSettingsStore(app)
    private val bookmarkStore = com.qiqi.agent.browser.BookmarkStore(app)
    private val historyStore = com.qiqi.agent.browser.HistoryStore(app)
    private val browserEngine = BrowserEngine(
        context = app,
        preferences = { browserSettingsStore.load() },
        onVisited = ::recordVisit,
    )
    // proot 与 loader 用 NDK 以 bionic 编译，放在 nativeLibraryDir：
    // Android 10 起只有这个目录允许 execve。
    private val nativeDir = File(app.applicationInfo.nativeLibraryDir)
    private val sandboxLayout = SandboxLayout(
        base = File(app.filesDir, "sandbox"),
        prootPath = File(nativeDir, "libproot.so"),
        loaderPath = File(nativeDir, "libproot-loader.so"),
    )
    private val envStore = EnvStore(app)
    private val appearanceStore = AppearanceStore(app)
    private val generalStore = GeneralStore(app)
    private val imStore = com.qiqi.agent.im.ImStore(app)
    private val profileStore = com.qiqi.agent.data.AppProfileStore(app)
    private val rolesStore = com.qiqi.agent.data.ModelRolesStore(app)
    private val botStore = com.qiqi.agent.data.BotStore(app)

    /** 默认 Bot 只补一次：用户删掉后不该再冒出来。 */
    private val botPrefs = app.getSharedPreferences("qiqi_bots", android.content.Context.MODE_PRIVATE)

    private val sandboxRunner = SandboxRunner(sandboxLayout) {
        EnvRules.toMap(envStore.load())
    }
    private val sandboxInstaller = SandboxInstaller(sandboxLayout)

    private val taskStore = TaskStore(app)
    private val taskRunner = TaskRunner(app)

    private val soulStore = com.qiqi.agent.persona.SoulStore(File(app.filesDir, "SOUL.md"))
    private val searchStore = com.qiqi.agent.browser.SearchStore(app)
    private val voiceStore = VoiceStore(app)
    private val voiceCatalogClient = VoiceCatalogClient()
    private val speaker = Speaker(app)
    private val voiceSynth = VoiceSynth(app)
    private val appControlTools by lazy {
        AppControlTools(
            context = getApplication(),
            providerStore = providerStore,
            botStore = botStore,
            groupStore = groupStore,
            generalStore = generalStore,
            sessionStore = sessionStore,
            appearanceStore = appearanceStore,
            searchStore = searchStore,
            voiceStore = voiceStore,
            skillStore = skillStore,
            currentBotId = { _state.value.activeBotId },
            onChanged = { applyAppSettingsToolChanges() },
        )
    }
    private val edgeSpeaker = EdgeSpeaker(app)
    private val openAiSpeaker = com.qiqi.agent.voice.OpenAiSpeaker(app)

    private val deviceController = DeviceController(
        capabilitiesProvider = { CapabilityProbe.detect(getApplication()) },
        launcher = AppLauncher(getApplication()),
    )

    private val savedFaceSelection = FaceImageGen.savedSelection(app)
    private val _state = MutableStateFlow(
        ChatUiState(
            providers = providerStore.load(),
            voice = voiceStore.load(),
            faceProviderId = savedFaceSelection.first,
            faceModel = savedFaceSelection.second,
        ),
    )
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private val history = mutableListOf<Message>()
    private val runQueue = ChatRunQueue(viewModelScope)
    private var runJob: Job? = null
    private var sendPreparation: Job? = null
    private var contextUsageJob: Job? = null
    private var conversationVersion = 0L
    private var approvalChannel: Channel<ApprovalDecision>? = null
    /** 「本会话允许」在当前对话的多次回复间共享；切会话后清空。 */
    private val sessionAllowedTools = mutableSetOf<String>()
    private var sessionAllowedOwner: String? = null
    private var handOverChannel: Channel<Boolean>? = null

    /** 当前运行的循环，用于暂停与插话。 */
    private var currentLoop: AgentLoop? = null

    /** 「仍然发送」点过一次后放过这一次检查，发完就复位。 */
    private var skipContextGuard = false

    /** 自动记忆的节流：每两轮抽一次，避免每句都多花一次调用。 */
    private var autoCaptureTurns = 0

    init {
        refreshCapabilities()
        com.qiqi.agent.data.SkillSeeds.seed(getApplication())
        val savedBots = seedDefaultBot()
        _state.update {
            it.copy(
                mcpServers = mcpStore.load(),
                sandbox = sandboxLayout.state(),
                general = generalStore.load(),
                roles = rolesStore.load(),
                profile = profileStore.load(),
                bots = savedBots.bots,
                activeBotId = savedBots.activeId,
                browser = browserSettingsStore.load(),
                im = imStore.load(),
                favorites = favoritesStore.load(),
                toolCount = countTools(),
                search = searchStore.load(),
                cloudAccount = cloudSync.account(),
                showWelcome = !welcomePrefs.getBoolean(KEY_WELCOME_DONE, false) &&
                    cloudSync.account() == null,
            )
        }
        // 同步恢复上次停留的会话：必须在第一帧之前完成，否则会先闪一帧空白。
        restoreLastSessionNow()
        // 已登录就静默同步一次七站，保证启动后额度与令牌是最新的
        if (cloudSync.account() != null) syncQizhanProvider()
        DreamScheduler.sync(getApplication(), generalStore.load().dreamEnabled)
        // IM 接入靠前台服务常驻，进程被杀后不会自己回来；每次启动按开关重新拉起。
        // 包在 runCatching 里：后台被系统拉起时不允许启动前台服务，不能因此崩掉
        if (imStore.load().accounts.any { it.enabled }) {
            runCatching { ImService.start(getApplication()) }
        }
        viewModelScope.launch {
            val tasks = taskStore.list()
            _state.update { it.copy(tasks = tasks) }
            // 只补齐系统里缺失的调度，不重置已存在的周期任务。
            TaskScheduler.restore(getApplication(), tasks)
        }
        viewModelScope.launch {
            // 从老版本升上来时索引还是空的（也可能被系统清过库），补建一遍
            historyIndex.ensureIndexed {
                sessionStore.listSessions().mapNotNull { sessionStore.load(it.id) }
            }
        }
        viewModelScope.launch {
            // 面板与工具共用同一个 WebView，页面状态由引擎单向推过来
            browserEngine.page.collect { page ->
                _state.update { it.copy(browserPage = page) }
            }
        }
        viewModelScope.launch {
            val saved = bookmarkStore.list()
            val visited = historyStore.list()
            _state.update { it.copy(bookmarks = saved, history = visited) }
        }
        viewModelScope.launch {
            refreshSkills()
        }
        viewModelScope.launch {
            // 旧版本的群聊成员存在会话上，先搬到独立的群记录里再用
            com.qiqi.agent.data.GroupMigration.run(getApplication(), sessionStore, groupStore)
            _state.update { it.copy(groups = groupStore.load()) }
            // 每个 Bot 都要有一条「主对话」：老数据挑最早那条，新的补一条
            ensureMainSessions()
            // 记忆引擎首次可用时，把已有的 MEMORY.md 搬进来，不然引擎是空的
            importLegacyMemory()
            val sessions = sessionStore.listSessions()
            _state.update { it.copy(sessions = sessions) }
            // 会话内容已经在 restoreLastSessionNow() 里同步恢复过了，
            // 这里只补列表；如果当时没恢复到（首次启动、上次的会话被删），再补一次。
            if (_state.value.currentSessionId == null && _state.value.messages.isEmpty()) {
                val mine = sessions.filter { it.botId == _state.value.activeBotId }
                if (mine.isEmpty()) newSession() else loadSession(mine.first().id)
            } else {
                _state.update { it.copy(restoringSession = false) }
            }
        }
        // 凌晨的复盘在后台线程写完会话，前台进程不会被通知；回到前台时补一次列表
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: androidx.lifecycle.LifecycleOwner) {
                    com.qiqi.agent.life.AppState.foreground = true
                    // 七七自己在前台时不显示桌宠，切到别的应用再出现
                    com.qiqi.agent.life.PetVisibilityRelay.setVisible(false)
                    viewModelScope.launch {
                        _state.update { it.copy(sessions = sessionStore.listSessions()) }
                    }
                }

                override fun onStop(owner: androidx.lifecycle.LifecycleOwner) {
                    com.qiqi.agent.life.AppState.foreground = false
                    com.qiqi.agent.life.PetVisibilityRelay.setVisible(true)
                }
            },
        )
        // 生命：按当前配置对齐常驻服务（关掉的不起，开了的补起）
        runCatching { com.qiqi.agent.life.LifeService.sync(getApplication()) }
    }

    /**
     * 内置的默认 Bot。
     *
     * 头像随包放在 drawable 里，首次落盘成普通 Bot 头像，之后用户换成自己的图也走同一条路。
     */
    private fun seedDefaultBot(): com.qiqi.agent.data.BotFile {
        if (botPrefs.getBoolean(KEY_DEFAULT_BOT, false)) return botStore.load()
        val avatar = com.qiqi.agent.data.BotAvatars.saveDrawable(
            getApplication(),
            com.qiqi.agent.data.BotDefaults.ID,
            R.drawable.qiqi_default,
        )
        val file = botStore.ensureDefault(com.qiqi.agent.data.BotDefaults.create(avatar))
        botPrefs.edit().putBoolean(KEY_DEFAULT_BOT, true).apply()
        return file
    }

    /** 七七回到前台：隐藏桌宠，并把被桌宠/后台写过的当前会话刷新一下。 */
    fun onAppForeground() {
        com.qiqi.agent.life.AppState.foreground = true
        com.qiqi.agent.life.PetVisibilityRelay.setVisible(false)
        syncPetService()
        reloadCurrentSessionIfChanged()
    }

    /** 七七退到后台：立刻把桌宠挂出来（不等 ProcessLifecycleOwner 的 700ms 延迟）。 */
    fun onAppBackground() {
        com.qiqi.agent.life.AppState.foreground = false
        com.qiqi.agent.life.PetVisibilityRelay.setVisible(true)
        syncPetService()
    }

    /** 按当前总闸和 Bot 开关对齐桌宠服务（启动/停止）。 */
    fun syncPetService() {
        val app = getApplication<Application>()
        val state = _state.value
        val bot = state.activeBot
        val can = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.M ||
            android.provider.Settings.canDrawOverlays(app)
        val on = state.general.desktopPet && bot != null && bot.petEnabled && can
        runCatching {
            if (on && bot != null) com.qiqi.agent.life.PetService.start(app, bot.id)
            else com.qiqi.agent.life.PetService.stop(app)
        }
    }

    /** 应用内管理工具改完存储后，把界面状态、主对话和桌宠服务一起对齐。 */
    private suspend fun applyAppSettingsToolChanges() {
        val providers = withContext(Dispatchers.IO) { providerStore.load() }
        val botFile = withContext(Dispatchers.IO) { botStore.load() }
        val groups = withContext(Dispatchers.IO) { groupStore.load() }
        val general = withContext(Dispatchers.IO) { generalStore.load() }
        val appearance = withContext(Dispatchers.IO) { appearanceStore.load() }
        val search = withContext(Dispatchers.IO) { searchStore.load() }
        val voice = withContext(Dispatchers.IO) { voiceStore.load() }
        val skills = withContext(Dispatchers.IO) { skillStore.list() }
        withContext(Dispatchers.Main.immediate) {
            AppearanceHolder.update(appearance)
            _state.update {
                it.copy(
                    providers = providers,
                    bots = botFile.bots,
                    activeBotId = botFile.activeId ?: it.activeBotId,
                    groups = groups,
                    general = general,
                    appearance = appearance,
                    search = search,
                    voice = voice,
                    skills = skills,
                )
            }
            syncPetService()
        }
        ensureMainSessions()
    }

    /** 后台期间桌宠可能往当前会话写了新消息：回到前台时同步过来（只在没在跑的时候）。 */
    private fun reloadCurrentSessionIfChanged() {
        val id = _state.value.currentSessionId ?: return
        viewModelScope.launch {
            if (_state.value.isRunning || _state.value.preparingSend) return@launch
            val session = runCatching { sessionStore.load(id) }.getOrNull() ?: return@launch
            val visible = session.messages.filterNot { it.role == "system" }
            if (visible.size == history.size) return@launch
            history.clear()
            history += visible.map { it.toDomain() }
            _state.update { it.copy(messages = toUiMessages(session)) }
        }
    }

    /** 从系统重新读取无障碍授权与屏幕尺寸。回到前台时调用。 */
    fun refreshCapabilities() {
        val context = getApplication<Application>()
        val caps = CapabilityProbe.detect(context)
        _state.update {
            it.copy(
                capabilities = caps,
                canFloat = floatingApproval.canShow(),
                background = BackgroundProbe.detect(context),
            )
        }
    }

    fun openPhoneControl() = push(Screen.PhoneControl)

    fun openBackgroundRun() = push(Screen.BackgroundRun)

    /** 打开 IM 接入总览。 */
    fun openIm() {
        _state.update { it.copy(im = imStore.load(), imSecretChannels = secretChannels()) }
        push(Screen.Im)
    }

    /** 打开某个渠道的配置页。 */
    fun openImChannel(imChannel: com.qiqi.agent.im.ImChannel) {
        _state.update { it.copy(im = imStore.load(), imSecretChannels = secretChannels()) }
        push(Screen.ImChannel(imChannel.id))
    }

    /** 状态由前台服务写回磁盘，页面只负责重新读一次。 */
    fun refreshIm() {
        // 只重读元数据：密钥在 EncryptedSharedPreferences 里，每两秒解一次太重
        _state.update { it.copy(im = imStore.load()) }
    }

    private fun secretChannels(): Set<String> = com.qiqi.agent.im.ImChannel.entries
        .filter { channel ->
            imStore.secret(channel.id, ImService.FIELD_TOKEN) != null ||
                imStore.secret(channel.id, ImService.FIELD_SECRET) != null
        }
        .map { it.id }
        .toSet()

    /**
     * 保存渠道配置并重启连接。
     *
     * 密钥非 null 才写入；为 null 表示用户没改，保留原值。
     * 任何变更都重启服务，避免旧连接用着旧 token 继续跑。
     */
    fun saveImAccount(
        account: com.qiqi.agent.im.ImAccount,
        token: String?,
        secret: String?,
    ) {
        token?.let { imStore.putSecret(account.channelId, ImService.FIELD_TOKEN, it) }
        secret?.let { imStore.putSecret(account.channelId, ImService.FIELD_SECRET, it) }
        val next = imStore.upsert(
            account.copy(status = "保存中…", updatedAt = System.currentTimeMillis()),
        )
        _state.update { it.copy(im = next, imSecretChannels = secretChannels()) }
        restartImService()
    }

    /** 断开某个渠道：清密钥、关开关、停服务。 */
    fun disconnectImChannel(channelId: String) {
        imStore.clearSecrets(channelId)
        val current = imStore.load().account(channelId)
        val next = if (current == null) {
            imStore.load()
        } else {
            imStore.upsert(
                current.copy(enabled = false, status = "未配置", updatedAt = System.currentTimeMillis()),
            )
        }
        _state.update { it.copy(im = next, imSecretChannels = secretChannels()) }
        runCatching { ImService.stop(getApplication()) }
    }

    private fun restartImService() {
        val anyEnabled = imStore.load().accounts.any { it.enabled }
        runCatching {
            if (anyEnabled) ImService.start(getApplication()) else ImService.stop(getApplication())
        }
    }

    // ---------------- 云端 IM（服务器代挂 Telegram 长轮询） ----------------

    /**
     * 开启云端 IM：把 Telegram token 交给服务器，并把当前主模型配置一并上传，
     * 让服务器收到消息后直接调模型回复——手机锁屏/退后台也能回。
     */
    fun enableCloudIm() {
        if (cloudSync.account() == null) {
            _state.update { it.copy(cloudImMessage = "先在「云端同步」里登录") }
            return
        }
        val token = imStore.secret(com.qiqi.agent.im.ImChannel.TELEGRAM.id, ImService.FIELD_TOKEN)
        if (token.isNullOrBlank()) {
            _state.update { it.copy(cloudImMessage = "先在 Telegram 渠道里填 Bot Token") }
            return
        }
        val provider = _state.value.effectiveProvider
        val model = _state.value.effectiveModel
        if (provider == null || model.isNullOrBlank()) {
            _state.update { it.copy(cloudImMessage = "先配置一个可用的模型") }
            return
        }
        _state.update { it.copy(cloudBusy = true, cloudImMessage = null) }
        viewModelScope.launch {
            val result = cloudSync.registerTelegram(token)
                .mapCatching {
                    cloudSync.uploadAgentConfig(
                        baseUrl = provider.baseUrl,
                        apiKey = provider.apiKey,
                        model = model,
                        systemPrompt = "你是七七，用户在 IM 里和你聊天，请用简短自然的中文回复。",
                    ).getOrThrow()
                }
            result.fold(
                onSuccess = {
                    _state.update {
                        it.copy(cloudBusy = false, cloudImOn = true, cloudImMessage = "云端已接管 Telegram")
                    }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(cloudBusy = false, cloudImMessage = "开启失败：${error.message}")
                    }
                },
            )
        }
    }

    fun disableCloudIm() {
        _state.update { it.copy(cloudBusy = true, cloudImMessage = null) }
        viewModelScope.launch {
            val result = cloudSync.unregisterTelegram()
            result.fold(
                onSuccess = {
                    _state.update {
                        it.copy(cloudBusy = false, cloudImOn = false, cloudImMessage = "已关闭云端托管")
                    }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(cloudBusy = false, cloudImMessage = "关闭失败：${error.message}")
                    }
                },
            )
        }
    }

    // ---------------- QQ 扫码绑定 ----------------

    private var qqScanJob: Job? = null
    private var qqScanUrl: String? = null

    /** 领任务 → 交给浏览器 → 轮询结果。成功后自动写入凭据并连接。 */
    fun startQqScan() {
        qqScanJob?.cancel()
        push(Screen.QqScan)
        _state.update {
            it.copy(qqScanWaiting = true, qqScanMessage = "正在创建绑定任务…")
        }
        qqScanJob = viewModelScope.launch {
            val login = com.qiqi.agent.im.QqQrLogin()
            val task = runCatching { login.createTask() }
                .getOrElse { error ->
                    _state.update {
                        it.copy(
                            qqScanWaiting = false,
                            qqScanMessage = "创建绑定任务失败：${error.message ?: "网络异常"}，可点下方按钮重试。",
                        )
                    }
                    return@launch
                }
            val url = com.qiqi.agent.im.QqQrLogin.connectUrl(task.taskId)
            qqScanUrl = url
            openUrl(url)
            _state.update {
                it.copy(
                    qqScanWaiting = true,
                    qqScanMessage = "已为你打开 QQ 绑定链接，请使用手机 QQ 扫码并选择要绑定的机器人。" +
                        "完成后回到此页等待绑定",
                )
            }

            val deadline = System.currentTimeMillis() + com.qiqi.agent.im.QqQrLogin.TASK_TIMEOUT_MS
            var lastError: String? = null
            while (currentCoroutineContext().isActive && System.currentTimeMillis() < deadline) {
                delay(2_000)
                val result = runCatching { login.poll(task.taskId) }
                    .getOrElse { error ->
                        // 轮询失败（断网等）不终止流程，下一轮继续试
                        lastError = error.message
                        null
                    } ?: continue
                lastError = null
                when (result.status) {
                    com.qiqi.agent.im.QqQrLogin.STATUS_COMPLETED -> {
                        val secret = com.qiqi.agent.im.QqQrLogin.decryptSecret(
                            result.encryptedSecret,
                            task.key,
                        )
                        if (result.appId.isBlank() || secret.isNullOrBlank()) {
                            _state.update {
                                it.copy(
                                    qqScanWaiting = false,
                                    qqScanMessage = "QQ 返回的凭据不完整，请重新扫码。",
                                )
                            }
                            return@launch
                        }
                        finishQqScan(result.appId, secret)
                        return@launch
                    }
                    com.qiqi.agent.im.QqQrLogin.STATUS_EXPIRED -> {
                        _state.update {
                            it.copy(
                                qqScanWaiting = false,
                                qqScanMessage = "二维码已过期，点下方按钮重新生成。",
                            )
                        }
                        return@launch
                    }
                }
            }
            _state.update {
                it.copy(
                    qqScanWaiting = false,
                    qqScanMessage = lastError?.let { "等待超时（$it），可重新打开链接。" }
                        ?: "等待超时，可重新打开扫码链接。",
                )
            }
        }
    }

    /** 重新打开浏览器；任务还在就复用同一个链接。 */
    fun reopenQqScan() {
        val url = qqScanUrl
        if (url != null) {
            openUrl(url)
        } else {
            startQqScan()
        }
    }

    fun cancelQqScan() {
        qqScanJob?.cancel()
        qqScanJob = null
        qqScanUrl = null
        _state.update { it.copy(qqScanWaiting = false, qqScanMessage = "") }
        back()
    }

    /** 扫码成功：直接存 AppID/Secret 并开开关，不用再手填。 */
    private fun finishQqScan(appId: String, secret: String) {
        qqScanJob = null
        qqScanUrl = null
        imStore.putSecret(com.qiqi.agent.im.ImChannel.QQ.id, ImService.FIELD_SECRET, secret)
        val current = imStore.load().account(com.qiqi.agent.im.ImChannel.QQ.id)
        val next = imStore.upsert(
            (current ?: com.qiqi.agent.im.ImAccount(
                channelId = com.qiqi.agent.im.ImChannel.QQ.id,
            )).copy(
                accountId = appId,
                enabled = true,
                status = "已扫码绑定，正在连接…",
                updatedAt = System.currentTimeMillis(),
            ),
        )
        _state.update {
            it.copy(
                im = next,
                imSecretChannels = secretChannels(),
                qqScanWaiting = false,
                qqScanMessage = "绑定成功，AppID $appId。",
            )
        }
        restartImService()
        // 回到渠道页，用户能看到已填好的 AppID 与「已启用」
        back()
    }
    /** 用浏览器打开链接：浏览器会再拉起 QQ。 */
    private fun openUrl(url: String) {
        val intent = android.content.Intent(
            android.content.Intent.ACTION_VIEW,
            android.net.Uri.parse(url),
        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { getApplication<Application>().startActivity(intent) }
    }

    /** 跳转悬浮窗权限设置。 */
    fun openOverlaySettings() {
        val intent = android.content.Intent(
            android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            android.net.Uri.parse("package:" + getApplication<Application>().packageName),
        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { getApplication<Application>().startActivity(intent) }
    }

    fun openAccessibilitySettings() {
        CapabilityProbe.openAccessibilitySettings(getApplication())
    }

    /** 进入新页面。已在栈顶则不重复入栈。 */
    private fun push(screen: Screen) = _state.update {
        if (it.current == screen) it else it.copy(stack = it.stack + screen)
    }

    /**
     * 一次状态更新里同时清掉页面的数据并退栈。
     *
     * 分成「清数据」和「back()」两步时，中间那帧页面的空数据分支会自己再退一次，
     * 表现为返回直接跳两层（文件阅读器→聊天、Bot 基础设置→Bot 列表）。
     */
    private fun popScreen(change: (ChatUiState) -> ChatUiState) {
        _state.update { state ->
            val popped = if (state.stack.size <= 1) state.stack else state.stack.dropLast(1)
            change(state).copy(stack = popped)
        }
    }

    /** 返回上一页。栈底是会话列表，不可再退。 */
    fun back() {
        // 系统返回键也走这里：离开扫码页必须把长轮询一起停掉
        if (_state.value.stack.lastOrNull() == Screen.WeChatScan) cancelWeChatScan()
        _state.update {
            if (it.stack.size <= 1) it else it.copy(stack = it.stack.dropLast(1))
        }
    }

    /** 离开扫码页时把轮询一并停掉，否则它会一直跑到超时。 */
    fun backFromQqScan() {
        qqScanJob?.cancel()
        qqScanJob = null
        qqScanUrl = null
        _state.update { it.copy(qqScanWaiting = false) }
        back()
    }

    // ---------------- 微信扫码绑定 ----------------

    private var wechatScanJob: Job? = null

    /** 配对码由页面写进来，轮询循环取走一次就清空。 */
    @Volatile
    private var wechatPendingCode: String? = null

    /**
     * 微信走腾讯官方 iLink Bot：申请二维码 → 长轮询扫码状态 → 拿到 bot_token 就存库并起连接。
     * 不需要在电脑上跑任何网关，手机本地就能完成。
     */
    fun startWeChatScan() {
        wechatScanJob?.cancel()
        wechatPendingCode = null
        push(Screen.WeChatScan)
        _state.update {
            it.copy(
                wechatQrContent = "",
                wechatScanning = true,
                wechatNeedCode = false,
                wechatCodeInput = "",
                wechatScanMessage = "正在向微信申请二维码…",
            )
        }
        wechatScanJob = viewModelScope.launch {
            val channelId = com.qiqi.agent.im.ImChannel.WECHAT.id
            val localTokens = listOfNotNull(imStore.secret(channelId, ImService.FIELD_TOKEN))
            val login = com.qiqi.agent.im.WeChatClient()
            val first = runCatching { login.requestQrCode(localTokens) }.getOrNull()
            if (first == null) {
                _state.update {
                    it.copy(
                        wechatScanning = false,
                        wechatScanMessage = "申请二维码失败，点下方按钮重试。",
                    )
                }
                return@launch
            }
            var current: com.qiqi.agent.im.WeChatQrCode = first
            _state.update {
                it.copy(
                    wechatQrContent = current.content,
                    wechatScanning = true,
                    wechatScanMessage = "请用微信扫一扫，扫完还要在手机上确认",
                )
            }

            var host = ""
            var refreshes = 0
            while (currentCoroutineContext().isActive) {
                val code = wechatPendingCode
                wechatPendingCode = null
                // 这是长轮询：返回 null 多是本地超时，等价于「还没扫码」
                val status = runCatching { login.pollQrCode(current.qrcode, code, host) }.getOrNull()
                    ?: continue
                when (status.status) {
                    "wait" -> Unit
                    "scaned" -> _state.update {
                        it.copy(wechatScanMessage = "已扫码，请在手机上点确认")
                    }
                    "need_verifycode" -> _state.update {
                        it.copy(
                            wechatNeedCode = true,
                            wechatScanMessage = "手机上显示了配对码，请在下方输入",
                        )
                    }
                    "verify_code_blocked" -> {
                        _state.update {
                            it.copy(
                                wechatScanning = false,
                                wechatNeedCode = false,
                                wechatScanMessage = "配对码错了太多次，这张二维码已被作废，请重新生成。",
                            )
                        }
                        return@launch
                    }
                    "scaned_but_redirect" -> {
                        if (status.redirectHost.isNotBlank()) host = status.redirectHost
                    }
                    "binded_redirect" -> {
                        _state.update {
                            it.copy(
                                wechatScanning = false,
                                wechatScanMessage = "这个微信号已经绑过了，回渠道页打开开关就能用。",
                            )
                        }
                        return@launch
                    }
                    "expired" -> {
                        refreshes++
                        if (refreshes > MAX_WECHAT_QR_REFRESH) {
                            _state.update {
                                it.copy(
                                    wechatScanning = false,
                                    wechatScanMessage = "二维码反复过期，先检查网络再重新生成。",
                                )
                            }
                            return@launch
                        }
                        val fresh = runCatching { login.requestQrCode(localTokens) }.getOrNull()
                        if (fresh == null) {
                            _state.update {
                                it.copy(
                                    wechatScanning = false,
                                    wechatScanMessage = "二维码过期，重新申请失败，点下方按钮重试。",
                                )
                            }
                            return@launch
                        }
                        current = fresh
                        _state.update {
                            it.copy(
                                wechatQrContent = fresh.content,
                                wechatNeedCode = false,
                                wechatScanMessage = "二维码过期，已重新生成",
                            )
                        }
                    }
                    "confirmed" -> {
                        val credentials = status.credentials
                        if (credentials == null) {
                            _state.update {
                                it.copy(
                                    wechatScanning = false,
                                    wechatScanMessage = "微信返回的凭据不完整，请重新扫码。",
                                )
                            }
                            return@launch
                        }
                        finishWeChatScan(credentials)
                        return@launch
                    }
                }
            }
        }
    }

    /** 配对码输入框。 */
    fun updateWeChatCode(value: String) = _state.update {
        it.copy(wechatCodeInput = value.filter(Char::isDigit).take(8))
    }

    /** 提交配对码：交给轮询循环，下一轮带上 verify_code 再问一次。 */
    fun submitWeChatCode() {
        val code = _state.value.wechatCodeInput.trim()
        if (code.isEmpty()) return
        wechatPendingCode = code
        _state.update {
            it.copy(
                wechatNeedCode = false,
                wechatCodeInput = "",
                wechatScanMessage = "正在验证配对码…",
            )
        }
    }

    /** 重新生成二维码：直接重走一遍申请流程。 */
    fun regenerateWeChatQr() = startWeChatScan()

    fun cancelWeChatScan() {
        wechatScanJob?.cancel()
        wechatScanJob = null
        wechatPendingCode = null
        _state.update {
            it.copy(
                wechatScanning = false,
                wechatNeedCode = false,
                wechatCodeInput = "",
                wechatScanMessage = "",
            )
        }
    }

    /** 离开扫码页：取消轮询再返回，否则协程会挂到长轮询超时。 */
    fun backFromWeChatScan() {
        cancelWeChatScan()
        back()
    }

    /** 扫码成功：存凭证、开开关、重启服务，然后回渠道页。 */
    private fun finishWeChatScan(credentials: com.qiqi.agent.im.WeChatCredentials) {
        wechatScanJob = null
        val channelId = com.qiqi.agent.im.ImChannel.WECHAT.id
        imStore.putSecret(channelId, ImService.FIELD_TOKEN, credentials.token)
        imStore.putRuntime(channelId, ImService.RUNTIME_BOT_ID, credentials.botId)
        imStore.putRuntime(channelId, ImService.RUNTIME_USER_ID, credentials.userId)
        imStore.putRuntime(channelId, ImService.RUNTIME_BASE_URL, credentials.baseUrl)
        // 换了 token 就是新会话，旧游标留着会从头漏消息
        imStore.putRuntime(channelId, ImService.RUNTIME_CURSOR, null)
        val current = imStore.load().account(channelId)
        val next = imStore.upsert(
            (current ?: com.qiqi.agent.im.ImAccount(channelId = channelId)).copy(
                accountId = credentials.userId.ifBlank { credentials.botId },
                enabled = true,
                status = "已扫码绑定，正在连接…",
                updatedAt = System.currentTimeMillis(),
            ),
        )
        _state.update {
            it.copy(
                im = next,
                imSecretChannels = secretChannels(),
                wechatScanning = false,
                wechatNeedCode = false,
                wechatScanMessage = "绑定成功",
            )
        }
        restartImService()
        back()
    }

    private companion object {
        /** 二维码过期后最多自动换几张，超过就让用户自己决定。 */
        const val MAX_WECHAT_QR_REFRESH = 3

        /** 账号页只出现一次。 */
        const val KEY_WELCOME_DONE = "done"
        const val KEY_LAST_SESSION = "last_session"
    }

    fun openSessions() = _state.update { it.copy(stack = listOf(Screen.Chat)) }

    fun installSandbox() {
        if (_state.value.sandboxInstalling) return
        _state.update { it.copy(sandboxInstalling = true, sandboxMessage = "准备中…") }

        viewModelScope.launch {
            val result = sandboxInstaller.install { stage, fraction ->
                _state.update {
                    it.copy(sandboxMessage = "$stage ${(fraction * 100).toInt()}%")
                }
            }
            _state.update {
                it.copy(
                    sandboxInstalling = false,
                    sandbox = sandboxLayout.state(),
                general = generalStore.load(),
                browser = browserSettingsStore.load(),
                toolCount = countTools(),
                    sandboxMessage = result.message,
                )
            }
        }
    }

    /** 给沙箱装 Node，装完立刻跑一次 `node -v` 验证真的能用。 */
    fun installSandboxNode() {
        if (_state.value.nodeInstalling) return
        _state.update { it.copy(nodeInstalling = true, nodeMessage = "准备中…") }
        viewModelScope.launch {
            val result = sandboxInstaller.installNode { stage, fraction ->
                _state.update { it.copy(nodeMessage = "$stage ${(fraction * 100).toInt()}%") }
            }
            if (!result.ok) {
                _state.update { it.copy(nodeInstalling = false, nodeMessage = result.message) }
                return@launch
            }
            val probe = sandboxRunner.run("node -v && npm -v", timeoutSeconds = 60)
            val version = probe.stdout.trim().lineSequence().firstOrNull().orEmpty()
            if (probe.ok && version.isNotBlank()) {
                // 记下版本，并把状态刷成「已安装」：重开设置页不能再显示未安装
                sandboxLayout.writeNodeVersion(version)
            }
            _state.update {
                it.copy(
                    nodeInstalling = false,
                    sandbox = sandboxLayout.state(),
                    nodeMessage = if (probe.ok && version.isNotBlank()) {
                        "已装好：node $version"
                    } else {
                        val detail = probe.stderr.ifBlank { probe.stdout }.trim().take(120)
                        "已写入文件，但运行失败：${detail.ifBlank { result.message }}"
                    },
                )
            }
        }
    }

    /** 运行沙箱自检，把逐层结果写进沙箱提示里。 */
    fun diagnoseSandbox() {
        if (_state.value.sandboxDiagnosing) return
        _state.update { it.copy(sandboxDiagnosing = true, sandboxDiagnosis = emptyList()) }
        viewModelScope.launch {
            val report = sandboxRunner.diagnose()
            _state.update { it.copy(sandboxDiagnosing = false, sandboxDiagnosis = report) }
        }
    }

    fun openSearch() = push(Screen.Search)

    fun closeSearch() {
        _state.update { it.copy(searchQuery = "", searchResults = emptyList()) }
        back()
    }

    /** 搜索会话标题与消息正文。空查询直接清空结果。 */
    fun search(query: String) {
        _state.update { it.copy(searchQuery = query) }
        if (query.isBlank()) {
            _state.update { it.copy(searchResults = emptyList()) }
            return
        }
        viewModelScope.launch {
            val q = query.trim()
            val results = mutableListOf<SearchResult>()
            _state.value.sessions.forEach { session ->
                if (session.title.contains(q, ignoreCase = true)) {
                    results += SearchResult(session.id, session.title, "对话标题", -1)
                }
                // 正文需要读文件，索引里没有消息
                sessionStore.load(session.id)?.messages?.forEachIndexed { index, message ->
                    val text = message.parts.joinToString("") { it.text.orEmpty() }
                    if (text.contains(q, ignoreCase = true)) {
                        val start = (text.indexOf(q, ignoreCase = true) - 20).coerceAtLeast(0)
                        val snippet = text.substring(start, (start + 70).coerceAtMost(text.length))
                        results += SearchResult(session.id, session.title, snippet.trim(), index)
                    }
                }
            }
            _state.update { it.copy(searchResults = results.take(80)) }
        }
    }

    fun openSettings() {
        _state.update { it.copy(sessionMenuOpen = false) }
        push(Screen.Settings)
    }

    fun openAccountCenter() {
        push(Screen.AccountCenter)
        refreshCloudMeta()
    }

    fun openProfileInfo() = push(Screen.ProfileInfo)

    fun openPetSettings() = push(Screen.Pet)

    fun openSessionMenu() = _state.update { it.copy(sessionMenuOpen = true) }

    fun closeSessionMenu() = _state.update { it.copy(sessionMenuOpen = false) }

    /** 顶栏圆环：没有会话时是临时对话开关，有会话时看上下文用量。 */
    fun tapContextRing() {
        if (_state.value.currentSessionId == null) {
            _state.update { it.copy(tempChat = !it.tempChat) }
        } else {
            openContextSheet()
        }
    }

    fun openContextSheet() {
        _state.update { it.copy(contextSheetOpen = true) }
        refreshContextUsage()
    }

    fun closeContextSheet() = _state.update { it.copy(contextSheetOpen = false) }

    /** 预览面板里「仍然发送」：放过这次检查，直接发。 */
    fun forceSendAnyway() {
        skipContextGuard = true
        _state.update { it.copy(contextGuard = null) }
        send()
    }

    /** 「压缩后再发」：先压上下文，压缩成功后自动重发。 */
    fun compressThenSend() {
        if (_state.value.compressing) return
        val messages = history.filterNot { it is Message.System }
        val split = ContextCompress.split(messages, startIndex = _state.value.summaryUpTo)
        if (split == null || fastModel() == null) {
            _state.update {
                it.copy(contextGuard = null, toast = "没法压缩（对话还短或没配快速模型），只能直接发或取消")
            }
            return
        }
        _state.update { it.copy(contextGuard = null, compressing = true) }
        viewModelScope.launch {
            val summary = summarize(_state.value.contextSummary, split.summarized)
            if (summary == null) {
                _state.update { it.copy(compressing = false, toast = "压缩失败，稍后再试") }
                return@launch
            }
            _state.update {
                it.copy(
                    compressing = false,
                    contextSummary = summary,
                    summaryUpTo = split.upTo,
                    summaryWatermarkVersion = ContextCompress.SUMMARY_WATERMARK_VERSION,
                )
            }
            refreshContextUsage()
            send()
        }
    }

    fun dismissContextGuard() = _state.update { it.copy(contextGuard = null) }

    fun compressContext() {
        val state = _state.value
        if (state.compressing) return
        if (state.isRunning) {
            _state.update { it.copy(contextSheetOpen = false, toast = "先等这一轮跑完再压缩") }
            return
        }
        val messages = history.filterNot { it is Message.System }
        val split = ContextCompress.split(messages, startIndex = state.summaryUpTo)
        if (split == null) {
            _state.update { it.copy(contextSheetOpen = false, toast = "对话还短，暂时不用压缩") }
            return
        }
        if (fastModel() == null) {
            _state.update {
                it.copy(contextSheetOpen = false, toast = "没有可用的快速模型，先在设置里指定一个")
            }
            return
        }

        _state.update { it.copy(compressing = true, contextSheetOpen = false) }
        viewModelScope.launch {
            val summary = summarize(state.contextSummary, split.summarized)
            if (summary == null) {
                _state.update { it.copy(compressing = false, toast = "压缩失败，稍后再试") }
                return@launch
            }
            _state.update {
                it.copy(
                    compressing = false,
                    contextSummary = summary,
                    summaryUpTo = split.upTo,
                    summaryWatermarkVersion = ContextCompress.SUMMARY_WATERMARK_VERSION,
                    toast = "已把 ${split.summarized.size} 条消息压成摘要",
                )
            }
            // 占用要用新的摘要重算，必须在上面那次更新之后
            refreshContextUsage()
            _state.value.currentSessionId?.let { persist(it) }
        }
    }

    private suspend fun summarize(previous: String?, messages: List<Message>): String? {
        val (provider, model) = fastModel() ?: return null
        val prompt = ContextCompress.summaryPrompt(previous, ContextCompress.transcript(messages))
        return withContext(Dispatchers.IO) {
            runCatching {
                val client = ModelClientFactory.create(provider, model)
                val reply = client.complete(
                    messages = listOf(Message.User(prompt)),
                    tools = emptyList(),
                    params = ModelClientFactory.paramsFor(provider, model),
                    sink = null,
                )
                reply.parts.filterIsInstance<ContentPart.Text>()
                    .joinToString("") { it.text }
                    .trim()
            }.getOrNull()?.takeIf { it.isNotBlank() }
        }
    }

    /** 菜单里还没接上的入口：关掉菜单并说明，别让按钮点下去没反应。 */
    fun notWired(what: String) {
        _state.update { it.copy(sessionMenuOpen = false, toast = "${what}还没接上") }
    }

    /** 改会话名。主对话的名字是规则上固定的，这里直接拦掉。 */
    fun renameSession(id: String, title: String) {
        val clean = title.trim().take(40)
        if (clean.isEmpty()) return
        if (_state.value.bots.any { it.mainSessionId == id }) {
            _state.update { it.copy(toast = "主对话的名字不能改") }
            return
        }
        viewModelScope.launch {
            val sessions = sessionStore.rename(id, clean)
            _state.update { it.copy(sessions = sessions) }
        }
    }

    fun togglePinSession(id: String) {
        // 主对话永远置顶，取消置顶没有意义
        if (_state.value.bots.any { it.mainSessionId == id }) return
        viewModelScope.launch {
            val session = _state.value.sessions.firstOrNull { it.id == id } ?: return@launch
            val updated = sessionStore.setPinned(id, !session.pinned)
            _state.update { it.copy(sessions = updated) }
        }
    }

    fun clearCurrentHistory() {
        val state = _state.value
        val sessionId = state.currentSessionId ?: return
        if (state.isGroupChat) return
        if (state.isRunning) {
            _state.update { it.copy(toast = "请等当前回复结束后再清空") }
            return
        }
        viewModelScope.launch {
            val result = runCatching {
                val current = sessionStore.load(sessionId) ?: error("主对话不存在")
                val saved = sessionStore.save(
                    current.copy(
                        messages = emptyList(),
                        contextSummary = null,
                        summaryUpTo = 0,
                        summaryWatermarkVersion = 0,
                    ),
                )
                historyIndex.indexSession(saved)

                val pathPattern = Regex("（附件：[^\\n]*? → (.+?)）")
                val pathsIn = { session: StoredSession ->
                    session.messages.flatMap { message ->
                        pathPattern.findAll(message.parts.mapNotNull { it.text }.joinToString(System.lineSeparator()))
                            .map { it.groupValues[1] }
                            .toList()
                    }.toSet()
                }
                val currentPaths = pathsIn(current)
                val retainedPaths = buildSet {
                    sessionStore.listSessions().forEach { other ->
                        if (other.id != sessionId) {
                            sessionStore.load(other.id)?.let { addAll(pathsIn(it)) }
                        }
                    }
                }
                val attachmentRoot = ComposerAttachments.dir(getApplication()).canonicalFile
                currentPaths.filterNot { it in retainedPaths }.forEach { path ->
                    val file = runCatching { java.io.File(path).canonicalFile }.getOrNull()
                    if (file?.parentFile == attachmentRoot) file.delete()
                }
                history.clear()
            }
            _state.update {
                if (result.isFailure) {
                    it.copy(toast = "清空聊天记录失败")
                } else {
                    it.copy(
                        messages = emptyList(),
                        input = "",
                        attachments = emptyList(),
                        quote = null,
                        referencedConversations = emptyList(),
                        quotePickerOpen = false,
                        contextSummary = null,
                        summaryUpTo = 0,
                        summaryWatermarkVersion = 0,
                        sessions = sessionStore.listSessions(),
                        toast = "聊天记录已清空",
                    )
                }
            }
        }
    }

    fun openMcp() = push(Screen.Mcp)

    fun openMcpApp(appId: String) = push(Screen.McpApp(appId))

    fun closeMcp() = back()

    fun openTasks() {
        viewModelScope.launch {
            // 任务也可能由对话里的 schedule_task 创建，进页面前从磁盘重新读一遍
            refreshTasks()
            push(Screen.Tasks)
        }
    }

    fun openVoice() = push(Screen.Voice)

    fun openSpeech() = push(Screen.Speech)

    // ---------- 消息操作 ----------

    /** 复制到剪贴板。 */
    fun copyMessage(text: String) {
        val clipboard = getApplication<Application>()
            .getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("七七", text))
        _state.update { it.copy(toast = "已复制") }
    }

    /** 分享：交给系统分享面板，不自己指定目标。 */
    fun shareMessage(text: String) {
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, text)
        }
        val chooser = android.content.Intent.createChooser(intent, "分享回复")
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { getApplication<Application>().startActivity(chooser) }
    }

    /**
     * 重新生成：删掉最后一条助手回复与它带来的工具消息，用上一条用户输入重跑。
     *
     * 只处理尾部：中间的回复重跑没有意义，它后面还有用户已经看过的内容。
     */
    fun regenerate() {
        if (_state.value.isRunning) return
        val messages = _state.value.messages
        val lastUserIndex = messages.indexOfLast { it.role == UiMessage.Role.USER }
        if (lastUserIndex < 0) return

        val userMessage = messages[lastUserIndex]
        val userText = userMessage.inputText ?: userMessage.text
        // 截到这条用户消息为止（含），之后的全部重来
        while (history.isNotEmpty() && history.last() !is Message.User) history.removeAt(history.lastIndex)
        if (history.isNotEmpty()) history.removeAt(history.lastIndex)

        val trimmed = messages.take(lastUserIndex + 1)
        _state.update { it.copy(messages = trimmed, error = null) }
        _state.update {
            it.copy(input = userText, referencedConversations = userMessage.conversationRefs)
        }
        send()
    }

    /** 删除单条消息（用户或助手都行）：界面、上下文历史、落盘三处一起删。 */
    fun deleteMessage(id: String) {
        val state = _state.value
        val index = state.messages.indexOfFirst { it.id == id }
        if (index < 0) return
        _state.update {
            it.copy(
                messages = it.messages.filterNot { m -> m.id == id },
                menuMessageId = null,
                userMenuMessageId = null,
                selectingTextId = if (it.selectingTextId == id) null else it.selectingTextId,
                contextSummary = if (index < it.summaryUpTo) null else it.contextSummary,
                summaryUpTo = if (index < it.summaryUpTo) 0 else it.summaryUpTo,
                summaryWatermarkVersion = if (index < it.summaryUpTo) 0 else it.summaryWatermarkVersion,
            )
        }
        // 历史里 system 不占界面位置，按可见序列找到真实下标；不能用对象相等，
        // 两条内容完全相同的消息也必须只删用户点中的那一条。
        val historyIndex = history.withIndex()
            .filterNot { it.value is Message.System }
            .getOrNull(index)
            ?.index
        if (historyIndex != null) history.removeAt(historyIndex)
        state.currentSessionId?.let { sessionId ->
            viewModelScope.launch { persist(sessionId) }
        }
    }

    /** 进入/退出某条消息的文字选择模式。 */
    fun startTextSelection(id: String) {
        _state.update { it.copy(selectingTextId = id, userMenuMessageId = null, menuMessageId = null) }
    }

    fun stopTextSelection() {
        _state.update { it.copy(selectingTextId = null) }
    }

    fun openMessageMenu(id: String) = _state.update { it.copy(menuMessageId = id) }

    fun closeMessageMenu() = _state.update { it.copy(menuMessageId = null) }

    fun openUsage(id: String) = _state.update { it.copy(usageMessageId = id) }

    fun closeUsage() = _state.update { it.copy(usageMessageId = null) }

    /** 长按用户消息弹出的菜单。与助手消息的操作面板分开存状态。 */
    fun openUserMessageMenu(id: String) = _state.update { it.copy(userMenuMessageId = id) }

    fun closeUserMessageMenu() = _state.update { it.copy(userMenuMessageId = null) }

    /**
     * 重发：从这条用户消息截断重来。
     *
     * 界面上截到这条（含）为止，历史里把对应的 User 消息之后的内容删掉，
     * 然后原样重跑一轮。
     */
    fun resendMessage(id: String) {
        if (_state.value.isRunning) {
            _state.update { it.copy(userMenuMessageId = null, toast = "先等这一轮跑完再重发") }
            return
        }
        closeUserMessageMenu()
        val messages = _state.value.messages
        val index = messages.indexOfFirst { it.id == id }
        if (index < 0) return
        val message = messages[index]

        // 按用户消息在可见列表中的序号定位核心历史，不能总删历史末尾：重发较早一条时，
        // 后面那几轮也必须一并截断。
        val userOrdinal = messages.take(index + 1).count { it.role == UiMessage.Role.USER } - 1
        val historyIndex = history.withIndex()
            .filter { it.value is Message.User }
            .getOrNull(userOrdinal)
            ?.index
        if (historyIndex != null) {
            while (history.size > historyIndex) history.removeAt(history.lastIndex)
        }

        // 重发从被点的那条开始重来：那条及其之后的消息一并清掉，再放回一条新的用户消息。
        // 原来保留旧的那条会在列表里堆成一串相同的用户消息。
        val images = message.images
        val resent = message.copy(id = UUID.randomUUID().toString(), at = System.currentTimeMillis())
        _state.update {
            it.copy(
                messages = messages.take(index) + resent,
                contextSummary = if (index < it.summaryUpTo) null else it.contextSummary,
                summaryUpTo = if (index < it.summaryUpTo) 0 else it.summaryUpTo,
                summaryWatermarkVersion = if (index < it.summaryUpTo) 0 else it.summaryWatermarkVersion,
                error = null,
                referencedConversations = message.conversationRefs,
                attachments = emptyList(),
                isRunning = true,
            )
        }
        val modelParts = buildList {
            ConversationReferences.context(message.conversationRefs)?.let { add(ContentPart.Text(it)) }
            message.quote?.takeUnless { it.startsWith("对话「") }?.let {
                add(ContentPart.Text("（引用$it）"))
            }
            (message.inputText ?: message.text).takeIf { it.isNotBlank() }?.let { add(ContentPart.Text(it)) }
            images.forEach { add(ContentPart.Image(it)) }
        }
        history += Message.User(modelParts)
        // 界面上的这条已经在列表里了，直接跑下一轮；输入框保持原样，不重填正文
        val group = _state.value.activeGroup
        if (group != null) {
            val id = _state.value.currentSessionId
            launchTurn {
                runGroupTurn(id, group, ConversationReferences.removeMentions(message.inputText ?: message.text))
            }
            return
        }
        val target = chatTarget() ?: return
        val (provider, model, bot) = target
        launchTurn { runAgent(_state.value.currentSessionId, provider, model, bot) }
    }

    /** 修改用户消息：填回输入框并截掉这条之后的对话，用户改完再发等于重发。 */
    fun editMessage(id: String) {
        if (_state.value.isRunning) {
            _state.update { it.copy(userMenuMessageId = null, toast = "先等这一轮跑完再修改") }
            return
        }
        closeUserMessageMenu()
        val messages = _state.value.messages
        val index = messages.indexOfFirst { it.id == id }
        if (index < 0) return
        val message = messages[index]

        // 与重发同一套定位：按用户消息序号截到那一条之前，后面的轮次一并丢掉
        val userOrdinal = messages.take(index + 1).count { it.role == UiMessage.Role.USER } - 1
        val historyIndex = history.withIndex()
            .filter { it.value is Message.User }
            .getOrNull(userOrdinal)
            ?.index
        if (historyIndex != null) {
            while (history.size > historyIndex) history.removeAt(history.lastIndex)
        }

        _state.update {
            it.copy(
                messages = messages.take(index),
                contextSummary = if (index < it.summaryUpTo) null else it.contextSummary,
                summaryUpTo = if (index < it.summaryUpTo) 0 else it.summaryUpTo,
                summaryWatermarkVersion = if (index < it.summaryUpTo) 0 else it.summaryWatermarkVersion,
                input = message.inputText ?: message.text,
                referencedConversations = message.conversationRefs,
                error = null,
            )
        }
    }

    /** 收藏入口还没接持久化，先给个明确反馈。 */
    fun favoriteMessage(id: String) {
        closeUserMessageMenu()
        val message = _state.value.messages.firstOrNull { it.id == id } ?: return
        if (message.text.isBlank()) {
            _state.update { it.copy(toast = "这条没有正文，没法收藏") }
            return
        }
        val session = _state.value.currentSession
        val favorites = favoritesStore.add(
            Favorite(
                id = UUID.randomUUID().toString(),
                text = message.text,
                sessionId = session?.id,
                sessionTitle = session?.title,
                authorName = message.author
                    ?.let { botId -> _state.value.bots.firstOrNull { it.id == botId }?.name },
            ),
        )
        _state.update { it.copy(favorites = favorites, toast = "已收藏") }
    }

    fun removeFavorite(id: String) {
        _state.update { it.copy(favorites = favoritesStore.remove(id)) }
    }

    fun removeFavoriteByText(text: String) {
        val target = _state.value.favorites.firstOrNull { it.text == text } ?: return
        removeFavorite(target.id)
    }

    fun openFavorites() = push(Screen.Favorites)

    // ---------- 备份与恢复 ----------

    fun openBackup() = push(Screen.Backup)

    // ---------- 云端同步 ----------

    // ---------- 首次启动的账号页 ----------

    /** 「先不登录」：只标记不再拦，账号仍可在设置里补登。 */
    fun skipWelcome() {
        welcomePrefs.edit().putBoolean(KEY_WELCOME_DONE, true).apply()
        _state.update { it.copy(showWelcome = false, welcomeMessage = null) }
    }

    /** 请求验证码：验证码由七站发出，七七这边只是转发。 */
    fun sendCloudCode(email: String) {
        if (email.isBlank()) {
            _state.update { it.copy(welcomeMessage = "先填邮箱", cloudMessage = "先填邮箱") }
            return
        }
        _state.update { it.copy(cloudBusy = true, welcomeMessage = null) }
        viewModelScope.launch {
            val result = cloudSync.sendCode(email)
            result.fold(
                onSuccess = {
                    _state.update {
                        it.copy(
                            cloudBusy = false,
                            welcomeMessage = "验证码已发到 $email",
                            codeSent = true,
                        )
                    }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(cloudBusy = false, welcomeMessage = error.message ?: "发送失败")
                    }
                },
            )
        }
    }

    /** 绑定已有七站账号：不发验证码，用七站的用户名密码登录。 */
    fun welcomeLinkQizhan(email: String, password: String, qzUser: String, qzPass: String) {
        _state.update { it.copy(cloudBusy = true, welcomeMessage = null) }
        viewModelScope.launch {
            val result = cloudSync.linkQizhan(email, password, qzUser, qzPass)
            result.fold(
                onSuccess = { account ->
                    welcomePrefs.edit().putBoolean(KEY_WELCOME_DONE, true).apply()
                    _state.update {
                        it.copy(
                            cloudBusy = false,
                            cloudAccount = account,
                            showWelcome = false,
                            welcomeMessage = null,
                        )
                    }
                    refreshCloudMeta()
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(cloudBusy = false, welcomeMessage = error.message ?: "绑定失败")
                    }
                },
            )
        }
    }

    /** 账号页的登录/注册：成功后直接进主界面。 */
    fun welcomeAuth(register: Boolean, email: String, password: String, code: String = "") {
        _state.update { it.copy(cloudBusy = true, welcomeMessage = null) }
        viewModelScope.launch {
            val result = if (register) cloudSync.register(email, password, code)
            else cloudSync.login(email, password)
            result.fold(
                onSuccess = { account ->
                    welcomePrefs.edit().putBoolean(KEY_WELCOME_DONE, true).apply()
                    _state.update {
                        it.copy(
                            cloudBusy = false,
                            cloudAccount = account,
                            showWelcome = false,
                            welcomeMessage = null,
                        )
                    }
                    refreshCloudMeta()
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(cloudBusy = false, welcomeMessage = error.message ?: "登录失败")
                    }
                },
            )
        }
    }

    fun openCloudSync() {
        _state.update {
            it.copy(
                stack = it.stack + Screen.CloudSync,
                cloudBaseUrl = cloudSync.baseUrl,
                cloudAccount = cloudSync.account(),
                cloudMessage = null,
            )
        }
        refreshCloudMeta()
    }

    fun setCloudBaseUrl(url: String) {
        cloudSync.baseUrl = url
        _state.update { it.copy(cloudBaseUrl = url) }
    }

    private fun refreshCloudMeta() {
        if (cloudSync.account() == null) return
        viewModelScope.launch {
            val meta = cloudSync.meta().getOrNull()
            val me = cloudSync.me().getOrNull()
            _state.update {
                it.copy(cloudMeta = meta, cloudAccount = me ?: it.cloudAccount)
            }
            syncQizhanProvider()
        }
    }

    /**
     * 登录后把七站注入供应商列表。
     *
     * 首次调用服务端会在七站建号并签发令牌，之后只返回同一份。
     * 失败不影响其他功能，只记一句提示——七站只是多一个可用供应商，不是必需品。
     */
    fun syncQizhanProvider() {
        if (cloudSync.account() == null) return
        viewModelScope.launch {
            val result = cloudSync.qizhanCredentials()
            result.fold(
                onSuccess = { cred ->
                    val next = com.qiqi.agent.data.QizhanProvider.inject(
                        state = providerStore.load(),
                        baseUrl = cred.baseUrl,
                        apiKey = cred.apiKey,
                        model = cred.model,
                    )
                    providerStore.save(next)
                    _state.update {
                        it.copy(
                            providers = next,
                            qizhanQuota = cred.quota,
                            qizhanUsedQuota = cred.usedQuota,
                        )
                    }
                },
                onFailure = { error ->
                    _state.update { it.copy(qizhanMessage = error.message) }
                },
            )
        }
    }

    private fun cloudAuth(register: Boolean, email: String, password: String, code: String = "") {
        _state.update { it.copy(cloudBusy = true, cloudMessage = null) }
        viewModelScope.launch {
            val result = if (register) cloudSync.register(email, password, code)
            else cloudSync.login(email, password)
            result.fold(
                onSuccess = { account ->
                    _state.update {
                        it.copy(cloudBusy = false, cloudAccount = account, cloudMessage = "已登录")
                    }
                    refreshCloudMeta()
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(cloudBusy = false, cloudMessage = error.message ?: "登录失败")
                    }
                },
            )
        }
    }

    fun cloudRegister(email: String, password: String, code: String) =
        cloudAuth(true, email, password, code)

    fun cloudLogin(email: String, password: String) = cloudAuth(false, email, password)

    fun cloudLogout() {
        cloudSync.clear()
        // 令牌已失效，把七站从列表里摘掉，否则会一直带着旧 Key 发请求
        val next = com.qiqi.agent.data.QizhanProvider.remove(providerStore.load())
        providerStore.save(next)
        _state.update {
            it.copy(
                cloudAccount = null,
                cloudMeta = null,
                cloudMessage = "已退出登录",
                providers = next,
                qizhanQuota = 0,
                qizhanUsedQuota = 0,
            )
        }
    }

    fun cloudPush() {
        if (cloudSync.account() == null) {
            _state.update { it.copy(cloudMessage = "请先登录账号再使用云备份") }
            return
        }
        val options = com.qiqi.agent.data.BackupOptions(chat = true, files = true)
        _state.update { it.copy(cloudBusy = true, cloudMessage = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val zip = cloudSync.exportZip(backupManager, options)
                    cloudSync.push(zip).getOrThrow()
                }
            }
            result.fold(
                onSuccess = { version ->
                    _state.update {
                        it.copy(cloudBusy = false, cloudMessage = "已上传（云端版本 v$version）")
                    }
                    refreshCloudMeta()
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(cloudBusy = false, cloudMessage = "上传失败：${error.message}")
                    }
                },
            )
        }
    }

    fun cloudPull() {
        if (cloudSync.account() == null) {
            _state.update { it.copy(cloudMessage = "请先登录账号再使用云备份") }
            return
        }
        _state.update { it.copy(cloudBusy = true, cloudMessage = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val zip = cloudSync.pull().getOrThrow()
                    cloudSync.importZip(backupManager, zip)
                }
            }
            result.fold(
                onSuccess = {
                    val bots = botStore.load()
                    _state.update {
                        it.copy(
                            cloudBusy = false,
                            cloudMessage = "已从云端恢复",
                            profile = profileStore.load(),
                            bots = bots.bots,
                            activeBotId = bots.activeId ?: it.activeBotId,
                            sessions = sessionStore.listSessions(),
                            groups = groupStore.load(),
                            favorites = favoritesStore.load(),
                        )
                    }
                    refreshSkills()
                    newSession()
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(cloudBusy = false, cloudMessage = "恢复失败：${error.message}")
                    }
                },
            )
        }
    }

    fun setBackupChat(enabled: Boolean) = _state.update { it.copy(backupChat = enabled) }

    fun setBackupFiles(enabled: Boolean) = _state.update { it.copy(backupFiles = enabled) }

    fun startBackupExport() {
        if (!_state.value.backupChat && !_state.value.backupFiles) {
            _state.update { it.copy(backupMessage = "至少选一项要备份的内容") }
            return
        }
        _state.update { it.copy(backupPicking = "export", backupMessage = null) }
    }

    fun startBackupImport() {
        _state.update { it.copy(backupPicking = "import", backupMessage = null) }
    }

    fun cancelBackupPicking() = _state.update { it.copy(backupPicking = null) }

    /** SAF 选好位置后写包；失败只影响这一次导出。 */
    fun writeBackup(uri: android.net.Uri) {
        val state = _state.value
        val options = com.qiqi.agent.data.BackupOptions(
            chat = state.backupChat,
            files = state.backupFiles,
        )
        _state.update { it.copy(backupPicking = null, backupRunning = true, backupMessage = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = getApplication<Application>().contentResolver.openOutputStream(uri)
                        ?: error("打不开目标文件")
                    stream.use { backupManager.export(it, options) }
                }
            }
            result.fold(
                onSuccess = { done ->
                    _state.update {
                        it.copy(
                            backupRunning = false,
                            backupMessage = "已导出 ${done.files} 个文件（${formatSize(done.bytes)}）",
                        )
                    }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(backupRunning = false, backupMessage = "导出失败：${error.message}")
                    }
                },
            )
        }
    }

    /** 读包并覆盖同名文件；完成后把内存里的状态重新读一遍，否则要重启才看得到。 */
    fun readBackup(uri: android.net.Uri) {
        _state.update { it.copy(backupPicking = null, backupRunning = true, backupMessage = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = getApplication<Application>().contentResolver.openInputStream(uri)
                        ?: error("打不开备份文件")
                    stream.use { backupManager.import(it) }
                }
            }
            result.fold(
                onSuccess = { done ->
                    val bots = botStore.load()
                    _state.update {
                        it.copy(
                            backupRunning = false,
                            // 身份与头像都从磁盘重读，否则界面还显示恢复前的那份
                            profile = profileStore.load(),
                            bots = bots.bots,
                            activeBotId = bots.activeId ?: it.activeBotId,
                            sessions = sessionStore.listSessions(),
                            groups = groupStore.load(),
                            favorites = favoritesStore.load(),
                            backupMessage = "已恢复 ${done.files} 个文件（${formatSize(done.bytes)}）",
                        )
                    }
                    refreshSkills()
                    runCatching {
                        historyIndex.ensureIndexed {
                            sessionStore.listSessions().mapNotNull { sessionStore.load(it.id) }
                        }
                    }
                    newSession()
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(backupRunning = false, backupMessage = "恢复失败：${error.message}")
                    }
                },
            )
        }
    }

    private fun formatSize(bytes: Long): String = when {
        bytes >= 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
        bytes >= 1024 -> "${bytes / 1024} KB"
        else -> "$bytes B"
    }

    fun openMemoryEngine() {
        refreshEngineGroups()
        push(Screen.MemoryEngine)
    }

    /** 重新读一遍各层条目；新增、删除、搜索词变化后都要刷。 */
    private fun refreshEngineGroups() {
        val query = _state.value.engineQuery.trim()
        val groups = memoryScopes().map { scope ->
            val all = memoryEngine.items(scope).sortedByDescending { it.updatedAt }
            EngineGroup(
                key = scope.key,
                label = when (scope) {
                    is com.qiqi.agent.memory.MemoryScope.Conversation -> "本对话"
                    is com.qiqi.agent.memory.MemoryScope.Group -> "这个群"
                    is com.qiqi.agent.memory.MemoryScope.Bot -> "这个 Bot"
                    com.qiqi.agent.memory.MemoryScope.Global -> "全局"
                },
                items = if (query.isEmpty()) all else all.filter {
                    com.qiqi.agent.memory.MemoryEngine.matchScore(it.text, query) > 0.0
                },
            )
        }
        _state.update { it.copy(engineGroups = groups) }
    }

    fun setEngineQuery(text: String) {
        _state.update { it.copy(engineQuery = text) }
        refreshEngineGroups()
    }

    /** 手动往某一层加一条；和模型写的一样走去重与敏感词检查。 */
    fun addEngineMemory(scopeKey: String, text: String) {
        val scope = com.qiqi.agent.memory.MemoryScope.of(scopeKey) ?: return
        val clean = text.trim()
        if (clean.isEmpty()) return
        runCatching {
            memoryEngine.remember(scope = scope, text = clean, source = "manual")
        }.onFailure {
            _state.update { s -> s.copy(toast = it.message ?: "写入失败") }
            return
        }
        _state.update { it.copy(toast = "已记住") }
        refreshEngineGroups()
    }

    fun editEngineMemory(scopeKey: String, id: String, text: String) {
        val scope = com.qiqi.agent.memory.MemoryScope.of(scopeKey) ?: return
        if (memoryEngine.update(scope, id, text)) {
            refreshEngineGroups()
            _state.update { it.copy(toast = "已更新") }
        } else {
            _state.update { it.copy(toast = "改不了：内容为空或含敏感信息") }
        }
    }

    fun openMemoryGraph() {
        val items = memoryScopes().flatMap { scope ->
            memoryEngine.items(scope).map { scope to it }
        }
        val graph = com.qiqi.agent.memory.MemoryGraphLayout.build(items) { item ->
            memoryEngine.retention(item)
        }
        _state.update { it.copy(memoryGraph = graph, graphSelectedId = null) }
        push(Screen.MemoryGraph)
    }

    /**
     * 把当前图谱导成单文件 HTML 落到工作区。
     *
     * 用工作区而不是直接弹分享：用户在「工作区」里能看到、能点开、也能自己再转出去，
     * 不需要为这一件事再加一个 SAF 选择器。
     */
    fun exportMemoryMap() {
        val graph = _state.value.memoryGraph ?: return
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US)
            .format(java.util.Date())
        val file = File(workspace, "memory-map-$stamp.html")
        val html = runCatching {
            com.qiqi.agent.memory.MemoryMapExport.html(
                graph = graph,
                title = "七七的记忆",
                generatedAt = System.currentTimeMillis(),
            )
        }.getOrElse { error ->
            _state.update { it.copy(toast = "导出失败：${error.message}") }
            return
        }
        val ok = runCatching { file.writeText(html) }.isSuccess
        _state.update {
            it.copy(
                toast = if (ok) "已导出到工作区：${file.name}" else "写入失败，检查存储空间",
            )
        }
    }

    fun selectGraphNode(id: String?) {
        _state.update { it.copy(graphSelectedId = id) }
    }

    fun forgetEngineMemory(scopeKey: String, id: String) {
        val scope = com.qiqi.agent.memory.MemoryScope.of(scopeKey) ?: return
        memoryEngine.forget(scope, id)
        refreshEngineGroups()
    }

    fun pinEngineMemory(scopeKey: String, id: String, pinned: Boolean) {
        val scope = com.qiqi.agent.memory.MemoryScope.of(scopeKey) ?: return
        memoryEngine.pin(scope, id, pinned)
        refreshEngineGroups()
    }

    // ---------- 沙箱终端 ----------

    fun openTerminal() = push(Screen.Terminal)

    /** 会话菜单里的「后台进程列表」：开终端顺手把 ps 跑出来。 */
    fun openProcessList() {
        push(Screen.Terminal)
        runTerminal("ps -ef | head -60")
    }

    fun setTerminalInput(text: String) {
        _state.update { it.copy(terminalInput = text) }
    }

    fun clearTerminal() {
        _state.update { it.copy(terminalLines = emptyList()) }
    }

    fun runTerminalCommand() {
        val command = _state.value.terminalInput.trim()
        if (command.isEmpty()) return
        _state.update { it.copy(terminalInput = "") }
        runTerminal(command)
    }

    /**
     * 在沙箱里跑一条命令并把输出贴到回显区。
     *
     * 这不是交互式 shell：一条命令一个进程，没有 cd、没有管道续行。
     * 工作目录固定在 /root，需要换目录时在同一条命令里 `cd x && ...`。
     */
    private fun runTerminal(command: String) {
        if (_state.value.terminalRunning) return
        val typed = TerminalLine("$ $command", TerminalLine.Kind.COMMAND)
        _state.update {
            it.copy(
                terminalRunning = true,
                terminalLines = (it.terminalLines + typed).takeLast(200),
            )
        }
        viewModelScope.launch {
            val result = runCatching { sandboxRunner.run(command, timeoutSeconds = 60) }
                .getOrElse { error ->
                    _state.update { s ->
                        s.copy(
                            terminalRunning = false,
                            terminalLines = (
                                s.terminalLines + TerminalLine(
                                    error.message ?: "执行失败",
                                    TerminalLine.Kind.ERROR,
                                )
                                ).takeLast(200),
                        )
                    }
                    return@launch
                }
            val body = buildString {
                if (result.stdout.isNotBlank()) append(result.stdout.trimEnd())
                if (result.stderr.isNotBlank()) {
                    if (isNotEmpty()) append("\n")
                    append(result.stderr.trimEnd())
                }
                if (isEmpty()) {
                    append(if (result.timedOut) "(超时，已终止)" else "(无输出，退出码 ${result.exitCode})")
                }
            }
            _state.update { s ->
                s.copy(
                    terminalRunning = false,
                    terminalLines = (
                        s.terminalLines + TerminalLine(
                            body,
                            if (result.ok) TerminalLine.Kind.OUTPUT else TerminalLine.Kind.ERROR,
                        )
                        ).takeLast(200),
                )
            }
        }
    }

    // ---------- 会话内查找 ----------

    fun openFind() {
        _state.update {
            it.copy(sessionMenuOpen = false, findOpen = true, findQuery = "")
        }
    }

    fun closeFind() {
        _state.update { it.copy(findOpen = false, findQuery = "") }
    }

    fun setFindQuery(text: String) {
        _state.update { it.copy(findQuery = text) }
    }

    /** 命中当前会话里哪些消息；只做「包含」匹配，不分词。 */
    fun findMatches(): List<UiMessage> {
        val query = _state.value.findQuery.trim()
        if (query.isEmpty()) return emptyList()
        return _state.value.messages.filter { it.text.contains(query, ignoreCase = true) }
    }

    /** 跳到某条消息：先关查找，再让列表滚过去并高亮。 */
    fun jumpToMessage(id: String) {
        _state.update { it.copy(findOpen = false, findQuery = "", highlightMessageId = id) }
    }

    fun clearHighlight() {
        if (_state.value.highlightMessageId != null) {
            _state.update { it.copy(highlightMessageId = null) }
        }
    }

    /**
     * 从这条消息拉一个分支：把「到这条为止」的历史复制成一个新会话并切过去。
     *
     * 原会话一条都不动——分支的意义就是「从这里换个说法再走一遍」，
     * 改原会话会把用户想留着的那条线也改掉。
     */
    fun editMessageInNewConversation(id: String) {
        closeUserMessageMenu()
        val state = _state.value
        if (state.isRunning) return
        val index = state.messages.indexOfFirst { it.id == id }
        if (index < 0) return
        val source = state.currentSession ?: run {
            _state.update { it.copy(toast = "原消息已不存在，无法从这里开新对话") }
            return
        }
        val message = state.messages[index]
        val cut = state.messages.take(index)
        viewModelScope.launch {
            val stored = history.filterNot { it is Message.System }
                .take(cut.size)
                .map { it.toStored() }
            val merged = stored.mapIndexed { i, item ->
                val view = cut.getOrNull(i) ?: return@mapIndexed item
                item.copy(
                    tokens = view.tokens,
                    at = view.at,
                    toolArguments = view.toolArguments,
                    reasoning = view.reasoning,
                    reasoningMs = view.reasoningMs,
                    quote = view.quote,
                    displayText = view.text.takeIf { view.conversationRefs.isNotEmpty() },
                    inputText = view.inputText,
                    conversationRefs = view.conversationRefs,
                )
            }
            val created = sessionStore.create(
                title = (source.title.ifBlank { "对话" } + " · 新对话").take(40),
                botId = source.botId,
                groupId = source.groupId,
            )
            val saved = sessionStore.save(created.copy(messages = merged))
            historyIndex.indexSession(saved)
            _state.update { it.copy(sessions = sessionStore.listSessions()) }
            loadSession(created.id)
            _state.update {
                it.copy(
                    input = message.inputText ?: message.text,
                    referencedConversations = message.conversationRefs,
                    toast = "已在新对话中打开草稿",
                )
            }
        }
    }

    fun branchMessage(id: String) {
        closeUserMessageMenu()
        val index = _state.value.messages.indexOfFirst { it.id == id }
        if (index < 0) return
        val source = _state.value.currentSession
        val cut = _state.value.messages.take(index + 1)

        viewModelScope.launch {
            // 领域历史与界面消息一一对应（系统提示不落盘，不进这两个列表）
            val stored = history.filterNot { it is Message.System }
                .take(cut.size)
                .map { it.toStored() }
            val merged = stored.mapIndexed { i, message ->
                val view = cut.getOrNull(i) ?: return@mapIndexed message
                message.copy(
                    tokens = view.tokens,
                    at = view.at,
                    toolArguments = view.toolArguments,
                    reasoning = view.reasoning,
                    reasoningMs = view.reasoningMs,
                    quote = view.quote,
                    displayText = view.text.takeIf { view.conversationRefs.isNotEmpty() },
                    inputText = view.inputText,
                    conversationRefs = view.conversationRefs,
                )
            }
            val title = (source?.title?.takeIf { it.isNotBlank() } ?: "对话") + " · 分支"
            val created = sessionStore.create(
                title = title.take(40),
                // 临时对话没有会话可抄，就归到当前 Bot 名下，否则它谁都不属于
                botId = source?.botId ?: if (source == null) _state.value.activeBotId else null,
                groupId = source?.groupId,
            )
            val saved = sessionStore.save(created.copy(messages = merged))
            historyIndex.indexSession(saved)
            _state.update { it.copy(sessions = sessionStore.listSessions()) }
            loadSession(created.id)
            _state.update { it.copy(toast = "已从这条消息拉出新分支") }
        }
    }

    // ---------- 工作区 ----------

    fun openWorkspace() {
        push(Screen.Workspace)
        loadWorkspace("")
    }

    /** 列出工作区某个目录下的条目。路径为空表示根。 */
    private fun loadWorkspace(path: String) {
        viewModelScope.launch {
            val entries = withContext(Dispatchers.IO) { listWorkspace(path) }
            _state.update { it.copy(workspacePath = path, workspaceEntries = entries) }
        }
    }

    private fun listWorkspace(path: String): List<WorkspaceEntry> {
        val dir = if (path.isEmpty()) workspace else File(workspace, path)
        val files = dir.listFiles() ?: return emptyList()
        return files
            .filterNot { it.name.startsWith(".") }
            .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            .map { file ->
                WorkspaceEntry(
                    name = file.name,
                    path = if (path.isEmpty()) file.name else "$path/${file.name}",
                    isDirectory = file.isDirectory,
                    sizeBytes = if (file.isFile) file.length() else 0,
                    modifiedAt = file.lastModified(),
                )
            }
    }

    /** 回到上一层目录。根目录时什么都不做（页面上那时按钮是返回）。 */
    fun workspaceUp() {
        val current = _state.value.workspacePath
        if (current.isEmpty()) return
        loadWorkspace(current.substringBeforeLast('/', ""))
    }

    fun openWorkspaceEntry(entry: WorkspaceEntry) {
        if (entry.isDirectory) {
            loadWorkspace(entry.path)
            return
        }
        // 文件一律进内置阅读器：不再弹「用其它应用打开」的系统选择框
        openFileViewer(File(workspace, entry.path).absolutePath)
    }

    // ---------- 内置阅读器 ----------

    /**
     * 打开一个文件。
     *
     * 按扩展名分四类：图片直接画、HTML 用 WebView 渲染、纯文本按等宽字显示、其它当二进制。
     * 文本上限 2MB——再大就不是「阅读」而是搬砖了，直接提示换别的工具。
     */
    private val fileViewerBackStack = ArrayDeque<FileViewerState>()

    fun openFileViewer(path: String) {
        if (AudioDetector.isAudioPath(path)) {
            openAudioPlayer(AudioClip(label = File(path).name, source = path))
            return
        }
        viewModelScope.launch {
            val state = withContext(Dispatchers.IO) { buildFileViewerState(path) }
            fileViewerBackStack.clear()
            _state.update { it.copy(fileViewer = state) }
            push(Screen.FileViewer)
        }
    }

    /** 从 ZIP 浏览列表点开一个条目：安全解到缓存目录后进阅读器/播放器。 */
    fun openZipEntry(entryName: String) {
        val viewer = _state.value.fileViewer ?: return
        if (viewer.kind != FileViewerState.Kind.ZIP) return
        viewModelScope.launch {
            val extracted = withContext(Dispatchers.IO) {
                val outDir = File(
                    getApplication<android.app.Application>().cacheDir,
                    "zip-preview/${viewer.path.hashCode()}/${entryName.hashCode()}",
                )
                ZipPreview.extractPreview(File(viewer.path), entryName, outDir)
            }
            val file = extracted.getOrElse { error ->
                _state.update { it.copy(toast = "解压失败：${error.message ?: "未知错误"}") }
                return@launch
            }
            if (AudioDetector.isAudioPath(file.absolutePath)) {
                openAudioPlayer(AudioClip(label = file.name, source = file.absolutePath))
                return@launch
            }
            val state = withContext(Dispatchers.IO) { buildFileViewerState(file.absolutePath) }
            fileViewerBackStack.addLast(viewer)
            _state.update { it.copy(fileViewer = state) }
        }
    }

    private fun buildFileViewerState(path: String): FileViewerState {
        val file = File(path)
        if (!file.isFile) {
            return FileViewerState(
                path = path,
                name = file.name,
                kind = FileViewerState.Kind.BINARY,
                error = "文件不存在或已被删除",
            )
        }
        val name = file.name
        val ext = name.substringAfterLast('.', "").lowercase(java.util.Locale.US)
        val size = file.length()
        return when {
            ext in IMAGE_EXTENSIONS -> FileViewerState(
                path = path,
                name = name,
                kind = FileViewerState.Kind.IMAGE,
                sizeBytes = size,
            )

            ext in HTML_EXTENSIONS -> FileViewerState(
                path = path,
                name = name,
                kind = FileViewerState.Kind.HTML,
                // 源码也读出来，菜单里的「编辑」才能用；太大就不读，只渲染
                text = if (size <= MAX_TEXT_PREVIEW) {
                    runCatching { file.readText() }.getOrDefault("")
                } else {
                    ""
                },
                sizeBytes = size,
            )

            ext in ZIP_EXTENSIONS -> {
                val listed = ZipPreview.list(file)
                FileViewerState(
                    path = path,
                    name = name,
                    kind = FileViewerState.Kind.ZIP,
                    sizeBytes = size,
                    zipEntries = listed.getOrDefault(emptyList()),
                    error = listed.exceptionOrNull()?.let { "压缩包打不开：${it.message ?: "格式错误"}" },
                )
            }

            size > MAX_TEXT_PREVIEW -> FileViewerState(
                path = path,
                name = name,
                kind = FileViewerState.Kind.BINARY,
                sizeBytes = size,
                error = "文件太大（${formatSize(size)}），这里只预览 2MB 以内的文本。",
            )

            else -> {
                val bytes = runCatching { file.readBytes() }.getOrElse { error ->
                    return FileViewerState(
                        path = path,
                        name = name,
                        kind = FileViewerState.Kind.BINARY,
                        sizeBytes = size,
                        error = "读取失败：${error.message}",
                    )
                }
                val binary = bytes.take(4096).any { it == 0.toByte() }
                FileViewerState(
                    path = path,
                    name = name,
                    kind = if (binary) FileViewerState.Kind.BINARY else FileViewerState.Kind.TEXT,
                    text = if (binary) "" else String(bytes, Charsets.UTF_8),
                    sizeBytes = size,
                    error = if (binary) "这是二进制文件（${formatSize(size)}），不能按文本显示。" else null,
                )
            }
        }
    }

    fun closeFileViewer() {
        val previous = fileViewerBackStack.removeLastOrNull()
        if (previous != null) {
            _state.update { it.copy(fileViewer = previous) }
            return
        }
        popScreen { it.copy(fileViewer = null) }
    }

    /** 保存编辑后的文本。写完立刻刷新阅读器，避免界面还显示旧的。 */
    fun saveFileViewerText(text: String) {
        val viewer = _state.value.fileViewer ?: return
        val ok = runCatching { File(viewer.path).writeText(text) }.isSuccess
        if (!ok) {
            _state.update { it.copy(toast = "保存失败，检查存储空间") }
            return
        }
        _state.update {
            it.copy(
                fileViewer = viewer.copy(text = text, sizeBytes = File(viewer.path).length()),
                toast = "已保存",
            )
        }
    }

    fun openFileExternally(path: String) {
        val file = File(path)
        if (!file.isFile) {
            _state.update { it.copy(toast = "文件不存在") }
            return
        }
        openAttachment(getApplication(), file)
    }

    // ---------- 记忆 ----------

    fun openMemory() {
        _state.update { it.copy(memoryContent = memoryStore.read().content, memoryMessage = null) }
        push(Screen.Memory)
    }

    /** 打开统计看板。数字在打开时现算，保证与会话列表一致。 */
    fun openStats() {
        _state.update {
            it.copy(stats = StatsCalculator.compute(it.sessions))
        }
        push(Screen.Stats)
    }

    /** 打开环境变量配置。 */
    fun openEnv() {
        _state.update { it.copy(envVars = envStore.load()) }
        push(Screen.Env)
    }

    /** 保存环境变量。写入后下一条命令就会带上，不需要重启。 */
    fun saveEnvVars(vars: List<EnvVar>) {
        envStore.save(vars)
        _state.update { it.copy(envVars = vars) }
    }

    /**
     * 统计当前可声明的工具数量。
     *
     * 与真正构建注册表的地方用同一组模块，只是不含设备工具与 MCP——
     * 两者都依赖运行时状态，关于页只报常驻工具的规模。
     */
    private fun countTools(): Int =
        BuiltinTools.registry(workspace) { EnvRules.toMap(envStore.load()) }
            .mergeWith(SkillTools.registry(skillStore))
            .mergeWith(MemoryTools.registry(memoryStore))
            .mergeWith(BrowserTools.registry(browserEngine))
            .mergeWith(WebSearchTools.registry { searchStore.load() })
            .mergeWith(SandboxTools.registry(sandboxRunner))
            .mergeWith(SpeakTool.registry(voiceSynth) { _state.value.voice })
            .mergeWith(appControlTools.registry())
            .specs.size

    /** 打开关于与反馈。诊断信息现算，避免存一份会过期的副本。 */
    fun openAbout() {
        push(Screen.About)
    }

    /** 拼出可直接复制的诊断文本。 */
    fun diagnosticInfo(): DiagnosticInfo {
        val s = _state.value
        val pkg = getApplication<Application>().packageManager
            .getPackageInfo(getApplication<Application>().packageName, 0)
        val runtime = android.os.Build.VERSION.RELEASE
        return DiagnosticInfo(
            versionName = pkg.versionName ?: "?",
            versionCode = if (android.os.Build.VERSION.SDK_INT >= 28) {
                pkg.longVersionCode.toString()
            } else {
                @Suppress("DEPRECATION")
                pkg.versionCode.toString()
            },
            androidVersion = runtime,
            device = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}",
            abi = android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "?",
            accessibility = s.capabilities.canControlScreen,
            overlay = s.canFloat,
            sandboxReady = s.sandbox.ready,
            sandboxDetail = if (s.sandbox.ready) s.sandbox.describe() else "未安装",
            providerCount = s.providers.profiles.count { it.isUsable },
            toolCount = s.toolCount,
        )
    }

    /** 复制诊断信息。 */
    fun copyDiagnostic() {
        val clipboard = getApplication<Application>()
            .getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(
            android.content.ClipData.newPlainText("七七诊断信息", diagnosticInfo().summary()),
        )
        _state.update { it.copy(toast = "诊断信息已复制") }
    }

    /** 分享诊断信息。 */
    fun shareDiagnostic() {
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, diagnosticInfo().summary())
        }
        val chooser = android.content.Intent.createChooser(intent, "分享诊断信息")
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { getApplication<Application>().startActivity(chooser) }
    }

    /**
     * 把工作区、技能、记忆与人格打成 zip 并分享。
     *
     * 目录结构对齐备份用途：workspace/ 是模型读写的文件，skills/ 与两个 md
     * 是用户自己的配置。沙箱 rootfs 不在其中，它太大且可重新下载。
     */
    fun exportWorkspace() {
        if (_state.value.workspaceExporting) return
        _state.update { it.copy(workspaceExporting = true, workspaceMessage = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(exportDir(), "workspace-${timeStamp()}.zip")
                    val sources = listOf(
                        WorkspaceExport.Source("workspace", workspace),
                        WorkspaceExport.Source("skills", skillsRoot),
                        WorkspaceExport.Source(
                            "MEMORY.md",
                            File(getApplication<Application>().filesDir, "MEMORY.md"),
                        ),
                        WorkspaceExport.Source(
                            "SOUL.md",
                            File(getApplication<Application>().filesDir, "SOUL.md"),
                        ),
                    )
                    file to WorkspaceExport.zip(sources, file)
                }
            }
            result.onSuccess { (file, count) ->
                shareFile(file, "application/zip", "导出工作区")
                _state.update {
                    it.copy(
                        workspaceExporting = false,
                        workspaceMessage = if (count == 0) {
                            "没有可导出的内容"
                        } else {
                            "已导出 $count 个文件到 ${file.name}"
                        },
                    )
                }
            }.onFailure { error ->
                _state.update {
                    it.copy(
                        workspaceExporting = false,
                        workspaceMessage = "导出失败：${error.message}",
                    )
                }
            }
        }
    }

    /** 技能下载用的临时目录。 */
    private fun exportCache(): File =
        File(getApplication<Application>().cacheDir, "skill-download").apply { mkdirs() }

    /**
     * 导出文件的落地目录。
     *
     * 放外部私有目录，用户在文件管理器里能找到，也不用申请存储权限；
     * 拿不到外部目录时退回内部 files。
     */
    fun exportDir(): File {
        val app = getApplication<Application>()
        val base = app.getExternalFilesDir(null) ?: app.filesDir
        return File(base, "exports").apply { mkdirs() }
    }

    private fun timeStamp(): String =
        java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())

    /** 分享一个文件。调用方负责先确保文件存在。 */
    private fun shareFile(file: File, mime: String, title: String) {
        val app = getApplication<Application>()
        val uri = runCatching {
            androidx.core.content.FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
        }.getOrElse {
            _state.update { state -> state.copy(skillMessage = "分享失败：${it.message}") }
            return
        }
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = mime
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = android.content.Intent.createChooser(intent, title)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { app.startActivity(chooser) }
    }

    /** 打开通用设置。 */
    fun openGeneral() {
        _state.update { it.copy(general = generalStore.load()) }
        push(Screen.General)
    }

    /** 保存通用设置。下一次请求就会用新的上下文长度与预算。 */
    fun updateGeneral(settings: GeneralSettings) {
        generalStore.save(settings)
        _state.update { it.copy(general = settings, deviceControlEnabled = settings.deviceControl) }
        DreamScheduler.sync(getApplication(), settings.dreamEnabled)
        // 陪伴三个总闸：生命与桌宠要跟着起停；病娇只是让工具不再挂上
        runCatching { com.qiqi.agent.life.LifeService.sync(getApplication()) }
        if (!settings.desktopPet) {
            runCatching { com.qiqi.agent.life.PetService.stop(getApplication()) }
        }
    }

    /** 后台跑一次最近 24 小时的复盘；结果写进固定会话并发通知。 */
    fun runDreamNow() {
        if (_state.value.dreamRunning) return
        _state.update { it.copy(dreamRunning = true, dreamMessage = null) }
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    DreamRunner(getApplication()).run(manual = true)
                }
            }
            val sessions = withContext(Dispatchers.IO) { sessionStore.listSessions() }
            _state.update {
                it.copy(
                    sessions = sessions,
                    dreamRunning = false,
                    dreamMessage = result.fold(
                        onSuccess = { text -> "复盘完成，$text" },
                        onFailure = { error -> "复盘失败：${error.message}" },
                    ),
                )
            }
        }
    }

    /** 打开浏览器设置。 */
    fun openBrowserSettings() {
        _state.update { it.copy(browser = browserSettingsStore.load(), browserClearResult = null) }
        push(Screen.BrowserSettings)
    }

    /** 保存浏览器设置。用户代理的改动会让浏览器下次打开时重建 WebView。 */
    fun updateBrowser(settings: BrowserSettings) {
        browserSettingsStore.save(settings)
        _state.update { it.copy(browser = settings) }
        browserEngine.refreshUserAgent()
    }

    /** 打开内置浏览器面板。 */
    fun openBrowser() {
        _state.update { it.copy(sessionMenuOpen = false, browserClearResult = null) }
        push(Screen.Browser)
    }

    /**
     * 地址栏回车：完整地址直接开，像域名的补 https，其余当搜索词。
     *
     * 与 browser_open 的判断保持一致，用户和模型看到的规则才一样。
     */
    fun browserNavigate(input: String) {
        val text = input.trim()
        if (text.isEmpty()) return
        val url = when {
            text.startsWith("http://") || text.startsWith("https://") -> text
            text.contains(' ') || !text.contains('.') -> browserEngine.searchUrl(text)
            else -> "https://$text"
        }
        viewModelScope.launch { browserEngine.open(url) }
    }

    fun browserReload() = browserEngine.reload()

    fun browserStop() = browserEngine.stopLoading()

    fun browserGoBack() {
        viewModelScope.launch { browserEngine.goBack() }
    }

    fun attachBrowser(host: android.view.ViewGroup) = browserEngine.attach(host)

    fun detachBrowser() = browserEngine.detach()

    fun browserNewTab() {
        viewModelScope.launch {
            browserEngine.newTab()
            popToBrowser()
        }
    }

    fun browserSelectTab(id: String) {
        browserEngine.selectTab(id)
        popToBrowser()
    }

    fun browserCloseTab(id: String) = browserEngine.closeTab(id)

    fun openBrowserTabs() = push(Screen.BrowserTabs)

    fun openBrowserBookmarks() = push(Screen.BrowserBookmarks)

    fun openBrowserHistory() = push(Screen.BrowserHistory)

    /** 把当前页面存成书签。标题留空就用网址。 */
    fun browserAddBookmark(title: String) {
        val page = _state.value.browserPage
        if (page.url.isBlank()) return
        viewModelScope.launch {
            val updated = bookmarkStore.add(
                com.qiqi.agent.browser.Bookmark(
                    url = page.url,
                    title = title.ifBlank { page.url },
                    createdAt = System.currentTimeMillis(),
                ),
            )
            _state.update { it.copy(bookmarks = updated) }
        }
    }

    fun browserDeleteBookmark(url: String) {
        viewModelScope.launch {
            _state.update { it.copy(bookmarks = bookmarkStore.remove(url)) }
        }
    }

    fun browserDeleteHistory(url: String) {
        viewModelScope.launch {
            _state.update { it.copy(history = historyStore.remove(url)) }
        }
    }

    fun browserClearHistory() {
        viewModelScope.launch {
            historyStore.clear()
            _state.update { it.copy(history = emptyList()) }
        }
    }

    /** 从书签或历史里点一条：回到面板并打开它。 */
    fun browserOpenEntry(url: String) {
        popToBrowser()
        viewModelScope.launch { browserEngine.open(url) }
    }

    /** 页面加载完记一笔历史。引擎在主线程回调，写盘放到 IO。 */
    private fun recordVisit(url: String, title: String) {
        viewModelScope.launch {
            val updated = historyStore.record(url, title)
            _state.update { it.copy(history = updated) }
        }
    }

    /** 从标签页、书签、历史页回到面板，不重建面板那一层。 */
    private fun popToBrowser() {
        _state.update { state ->
            val index = state.stack.indexOfLast { it == Screen.Browser }
            if (index >= 0) {
                state.copy(stack = state.stack.take(index + 1))
            } else {
                state.copy(stack = state.stack + Screen.Browser)
            }
        }
    }

    /** 清掉浏览器留下的 Cookie、本地存储与缓存。 */
    fun clearBrowserSiteData() {
        if (_state.value.browserClearing) return
        _state.update { it.copy(browserClearing = true, browserClearResult = null) }
        viewModelScope.launch {
            val result = browserEngine.clearSiteData()
            _state.update {
                it.copy(
                    browserClearing = false,
                    browserClearResult = result.fold(
                        onSuccess = { "已清除" },
                        onFailure = { e -> "清除失败：${e.message ?: "未知错误"}" },
                    ),
                )
            }
        }
    }

    /** 打开外观设置。 */
    fun openAppearance() {
        _state.update { it.copy(appearance = AppearanceHolder.current) }
        push(Screen.Appearance)
    }

    /**
     * 改外观。同时写进主题单例，让整棵界面树立即重组，
     * 而不是等下次进设置页才生效。
     */
    fun updateAppearance(settings: AppearanceSettings) {
        AppearanceHolder.update(settings)
        _state.update { it.copy(appearance = settings) }
    }

    /** 打开聊天背景。 */
    fun openChatBackground() {
        _state.update { it.copy(appearance = AppearanceHolder.current) }
        push(Screen.ChatBackground)
    }

    /** 把选中的图片复制到私有目录并记为背景。 */
    fun setChatBackground(uri: android.net.Uri) {
        val saved = runCatching {
            val dir = appearanceStore.backgroundDir()
            // 旧图先删，避免换图后旧文件一直堆着
            dir.listFiles()?.forEach { it.delete() }
            val target = java.io.File(dir, "background.jpg")
            getApplication<android.app.Application>().contentResolver
                .openInputStream(uri)?.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                } ?: return@runCatching null
            target.absolutePath
        }.getOrNull()

        if (saved != null) {
            updateAppearance(AppearanceHolder.current.copy(backgroundImage = saved))
        }
    }

    /** 清除聊天背景。 */
    fun clearChatBackground() {
        appearanceStore.backgroundDir().listFiles()?.forEach { it.delete() }
        updateAppearance(
            AppearanceHolder.current.copy(backgroundImage = "", backgroundDim = 0f, backgroundBlur = 0f),
        )
    }

    /** 请求选图。由 Activity 监听到标志后拉起系统选择器。 */
    fun pickChatBackground() {
        _state.update { it.copy(backgroundPicking = true) }
    }

    fun cancelBackgroundPicking() {
        _state.update { it.copy(backgroundPicking = false) }
    }

    /** 刷新记忆内容。 */
    fun refreshMemory() {
        _state.update { it.copy(memoryContent = memoryStore.read().content) }
    }

    /**
     * 保存整份记忆。
     *
     * 走 MemoryStore 的 revision 校验：用户在编辑期间模型可能刚写过，
     * 直接覆盖会把模型记的东西抹掉。冲突时提示重新读取。
     */
    fun saveMemory(content: String) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val current = memoryStore.read()
                    memoryStore.write(content, current.revision).getOrThrow()
                }
            }
            val message = result.fold(
                onSuccess = { "已保存" },
                onFailure = { "保存失败：${it.message}" },
            )
            _state.update {
                it.copy(memoryContent = memoryStore.read().content, memoryMessage = message)
            }
        }
    }

    /** 删掉一条记忆。基于当前全文重写，保留其它内容与格式。 */
    fun deleteMemoryEntry(entry: MemoryEntry) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                val current = memoryStore.read()
                val next = MemoryParser.removeEntry(current.content, entry)
                memoryStore.write(next, current.revision)
                next
            }
            _state.update { it.copy(memoryContent = updated, memoryMessage = "已删除一条") }
        }
    }

    // ---------- 搜索服务 ----------

    fun openSearchService() {
        _state.update { it.copy(search = searchStore.load(), searchMessage = null) }
        push(Screen.SearchService)
    }

    /** 改整份搜索配置（切换当前供应商、改条数）。 */
    fun updateSearch(config: com.qiqi.agent.browser.SearchConfig) {
        searchStore.save(config)
        _state.update { it.copy(search = config, searchMessage = null) }
    }

    private fun mutateSearch(change: (com.qiqi.agent.browser.SearchConfig) -> com.qiqi.agent.browser.SearchConfig) {
        val next = change(_state.value.search)
        searchStore.save(next)
        _state.update { it.copy(search = next, searchMessage = null) }
    }

    /** 改某一家搜索服务的字段（名称、地址、Key…）。 */
    fun updateSearchProviderField(
        id: String,
        change: (com.qiqi.agent.browser.SearchProviderProfile) -> com.qiqi.agent.browser.SearchProviderProfile,
    ) = mutateSearch { config ->
        if (config.providers.none { it.id == id }) config
        else config.copy(providers = config.providers.map { if (it.id == id) change(it) else it })
    }

    fun addSearchProvider(profile: com.qiqi.agent.browser.SearchProviderProfile) = mutateSearch { config ->
        config.copy(
            providers = config.providers + profile,
            activeProviderId = profile.id,
        )
    }

    fun removeSearchProvider(id: String) = mutateSearch { config ->
        if (config.providers.size <= 1) config
        else {
            val remaining = config.providers.filterNot { it.id == id }
            config.copy(
                providers = remaining,
                activeProviderId = if (config.activeProviderId == id) remaining.first().id
                else config.activeProviderId,
            )
        }
    }

    fun selectSearchProvider(id: String) = mutateSearch { config ->
        if (config.providers.none { it.id == id }) config
        else config.copy(activeProviderId = id)
    }

    /** 用当前配置真搜一次，让用户确认能通。 */
    fun testSearch() {
        if (_state.value.searchTesting) return
        val config = _state.value.search
        if (!config.isUsable) {
            _state.update { it.copy(searchMessage = "还缺配置：${config.activeProvider.name} 需要填写地址") }
            return
        }
        _state.update { it.copy(searchTesting = true, searchMessage = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val tool = com.qiqi.agent.browser.WebSearchTool(configProvider = { config })
                    tool.execute("""{"query":"今天日期","limit":3}""")
                }
            }
            val message = result.fold(
                onSuccess = { r ->
                    if (r.isError) r.content.take(200)
                    else "搜索可用，返回了结果。"
                },
                onFailure = { "搜索失败：${it.message}" },
            )
            _state.update { it.copy(searchTesting = false, searchMessage = message) }
        }
    }

    // ---------- Soul ----------

    fun openSoul() {
        _state.update { it.copy(soul = soulStore.load()) }
        push(Screen.Soul)
    }

    fun clearSoul() {
        soulStore.clear()
        _state.update { it.copy(soul = com.qiqi.agent.persona.Soul()) }
    }

    /**
     * 从最近对话里沉淀人格。
     *
     * 用一个单独的模型调用来做总结，不占用主对话的上下文；
     * 失败时保持原样，不要把半成品写进 Soul。
     */
    fun distillSoul() {
        val (provider, model) = fastModel() ?: return
        if (_state.value.soulDistilling) return

        _state.update { it.copy(soulDistilling = true, soulMessage = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val recent = history.filter {
                        it is Message.User || it is Message.Assistant
                    }.takeLast(40)
                    val transcript = recent.joinToString("\n") { message ->
                        when (message) {
                            is Message.User -> "用户：" + message.parts
                                .filterIsInstance<ContentPart.Text>().joinToString("") { it.text }
                            is Message.Assistant -> "七七：" + message.parts
                                .filterIsInstance<ContentPart.Text>().joinToString("") { it.text }
                            else -> ""
                        }
                    }.take(6000)

                    if (transcript.isBlank()) throw IllegalStateException("还没有足够的对话")

                    val soul = distillFrom(
                        provider = provider,
                        model = model,
                        transcript = transcript,
                        current = _state.value.soul,
                        turns = recent.size,
                    )
                    soulStore.save(soul)
                    soul
                }
            }
            result.fold(
                onSuccess = { soul ->
                    _state.update { it.copy(soul = soul, soulDistilling = false, soulMessage = "已更新") }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(soulDistilling = false, soulMessage = "更新失败：${error.message}")
                    }
                },
            )
        }
    }

    /** 一次提炼：给一段对话文本，返回新的 Soul。失败时抛异常，由调用方决定怎么报。 */
    private suspend fun distillFrom(
        provider: ProviderProfile,
        model: String,
        transcript: String,
        current: com.qiqi.agent.persona.Soul,
        turns: Int,
    ): com.qiqi.agent.persona.Soul {
        val client = ModelClientFactory.create(provider, model)
        val response = client.complete(
            messages = listOf(Message.User(com.qiqi.agent.persona.Evolution.soulPrompt(transcript))),
            tools = emptyList(),
            params = ModelClientFactory.paramsFor(provider, model),
            sink = null,
        )
        val text = response.parts.filterIsInstance<ContentPart.Text>()
            .joinToString("") { it.text }
        return com.qiqi.agent.persona.Evolution.parseSoulReply(text, current.basedOnTurns + turns)
    }

    // ---------- 音频 ----------

    /** 播放或暂停。播放器是全局单例，不随消息滚出屏幕而停止。 */
    fun toggleAudio(clip: AudioClip) {
        AudioPlayer.toggle(getApplication(), clip)
    }

    fun seekAudio(fraction: Float) = AudioPlayer.seekTo(fraction)

    /** 读语音条的文字稿。语音是合成出来的，原文就存在音频旁边。 */
    fun voiceTranscript(clip: AudioClip): String? {
        val path = AudioPlayer.resolve(getApplication(), clip.source) ?: return null
        return voiceSynth.transcript(java.io.File(path))
    }

    /** 进入播放页。若这条还没在播，先切过去。 */
    fun openAudioPlayer(clip: AudioClip) {
        if (AudioPlayer.state.value.clip?.source != clip.source) {
            AudioPlayer.play(getApplication(), clip)
        }
        push(Screen.AudioPlayer)
    }

    fun dismissToast() = _state.update { it.copy(toast = null) }

    fun showToast(message: String) = _state.update { it.copy(toast = message) }

    // ---------- 技能 ----------

    fun openSkills() {
        refreshSkills()
        push(Screen.Skills)
    }

    private fun refreshSkills() {
        _state.update { it.copy(skills = skillStore.list()) }
    }

    /** 从 zip 安装。zip 由 SAF 选好并拷到缓存目录，这里只负责解包。 */
    fun installSkillZip(zip: java.io.File) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { skillStore.installZip(zip) }
            withContext(Dispatchers.IO) { zip.delete() }
            val message = result.fold(
                onSuccess = { ids ->
                    if (ids.isEmpty()) "压缩包里没有可安装的技能"
                    else "已安装 ${ids.size} 个技能：${ids.joinToString("、")}"
                },
                onFailure = { "安装失败：${it.message}" },
            )
            refreshSkills()
            _state.update { it.copy(skillMessage = message) }
        }
    }

    fun installSkillText(content: String) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { skillStore.installText(content) }
            val message = result.fold(
                onSuccess = { id -> "已安装技能「$id」" },
                onFailure = { "安装失败：${it.message}" },
            )
            refreshSkills()
            _state.update { it.copy(skillMessage = message) }
        }
    }

    fun toggleSkill(id: String, enabled: Boolean) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { skillStore.setEnabled(id, enabled) }
            refreshSkills()
        }
    }

    fun uninstallSkill(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { skillStore.uninstall(id) }
            refreshSkills()
            _state.update { it.copy(skillMessage = "已删除技能「$id」", skillDetail = null) }
        }
    }

    fun openSkillDetail(skill: Skill) = _state.update { it.copy(skillDetail = skill) }

    fun closeSkillDetail() = _state.update { it.copy(skillDetail = null) }

    /** 请求拉起文件选择器。实际的 SAF 调用在 Activity 里，ViewModel 拿不到 Activity。 */
    fun pickSkillFile() = _state.update { it.copy(skillPicking = true) }

    fun cancelSkillPicking() = _state.update { it.copy(skillPicking = false) }

    /** 处理选中的文件：zip 走解包，其余当作 SKILL.md 文本。 */
    fun importSkillFile(uri: android.net.Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val name = queryDisplayName(uri) ?: "skill"
                    val bytes = getApplication<Application>().contentResolver
                        .openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("读不到文件内容")

                    if (name.endsWith(".zip", ignoreCase = true) || isZip(bytes)) {
                        val zip = java.io.File(getApplication<Application>().cacheDir, "skill-import.zip")
                        zip.writeBytes(bytes)
                        val installed = skillStore.installZip(zip).getOrThrow()
                        zip.delete()
                        if (installed.isEmpty()) "压缩包里没有可安装的技能"
                        else "已安装 ${installed.size} 个技能：${installed.joinToString("、")}"
                    } else {
                        val id = skillStore.installText(
                            String(bytes, Charsets.UTF_8),
                            fallbackName = name.substringBeforeLast('.'),
                        ).getOrThrow()
                        "已安装技能「$id」"
                    }
                }
            }
            refreshSkills()
            _state.update { it.copy(skillMessage = result.getOrElse { "安装失败：${it.message}" }) }
        }
    }

    /** 从 GitHub 仓库或仓库子目录安装技能。 */
    fun importSkillFromGitHub(url: String) {
        if (_state.value.skillBusy) return
        val ref = GitHubRef.parse(url)
        if (ref == null) {
            _state.update {
                it.copy(skillMessage = "地址格式不对，应形如 https://github.com/用户/仓库")
            }
            return
        }
        _state.update { it.copy(skillBusy = true, skillMessage = null) }
        viewModelScope.launch {
            val message = withContext(Dispatchers.IO) {
                runCatching {
                    val (zip, branch) = skillFetcher.download(ref, exportCache()).getOrThrow()
                    try {
                        val ids = skillStore.installZip(zip, SkillFetcher.pathPrefix(ref, branch))
                            .getOrThrow()
                        ids.forEach { skillStore.setSource(it, url.trim()) }
                        "已安装 ${ids.size} 个技能：${ids.joinToString("、")}"
                    } finally {
                        zip.delete()
                    }
                }.getOrElse { "安装失败：${it.message}" }
            }
            refreshSkills()
            _state.update { it.copy(skillBusy = false, skillMessage = message) }
        }
    }

    /**
     * 检查从 GitHub 装的技能有没有新版本。
     *
     * 只比对 SKILL.md 正文：脚本等附件变了但说明没变时不覆盖，
     * 避免把用户改过的技能目录整个换掉。
     */
    fun checkSkillUpdates() {
        if (_state.value.skillBusy) return
        val sources = skillStore.sources()
        if (sources.isEmpty()) {
            _state.update { it.copy(skillMessage = "没有记录了来源的技能，无法检查更新") }
            return
        }
        _state.update { it.copy(skillBusy = true, skillMessage = null) }
        viewModelScope.launch {
            val message = withContext(Dispatchers.IO) {
                val updated = mutableListOf<String>()
                val unchanged = mutableListOf<String>()
                val failed = mutableListOf<String>()

                sources.forEach { (id, url) ->
                    val ref = GitHubRef.parse(url)
                    if (ref == null) {
                        failed += id
                        return@forEach
                    }
                    runCatching {
                        val (zip, branch) = skillFetcher.download(ref, exportCache()).getOrThrow()
                        try {
                            val prefix = SkillFetcher.pathPrefix(ref, branch)
                            val remote = skillStore.inspectZip(zip, prefix).getOrThrow()[id]
                                ?: throw IllegalStateException("新包里已经没有这个技能")
                            val local = File(File(skillsRoot, id), "SKILL.md")
                                .takeIf { it.isFile }?.readText()
                            if (remote == local) {
                                unchanged += id
                            } else {
                                skillStore.installZip(zip, prefix).getOrThrow()
                                skillStore.setSource(id, url)
                                updated += id
                            }
                        } finally {
                            zip.delete()
                        }
                    }.onFailure { failed += id }
                }

                buildString {
                    if (updated.isNotEmpty()) appendLine("已更新：${updated.joinToString("、")}")
                    if (unchanged.isNotEmpty()) appendLine("已是最新：${unchanged.joinToString("、")}")
                    if (failed.isNotEmpty()) appendLine("检查失败：${failed.joinToString("、")}")
                }.trim().ifEmpty { "没有可检查的技能" }
            }
            refreshSkills()
            _state.update { it.copy(skillBusy = false, skillMessage = message) }
        }
    }

    /** 把全部技能打成一个 zip 放到导出目录，并拉起分享。 */
    fun exportSkills() {
        if (_state.value.skillBusy) return
        _state.update { it.copy(skillBusy = true, skillMessage = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(exportDir(), "skills-${timeStamp()}.zip")
                    val ids = skillStore.exportZip(file).getOrThrow()
                    file to ids.size
                }
            }
            result.onSuccess { (file, count) ->
                shareFile(file, "application/zip", "导出技能")
                _state.update { it.copy(skillBusy = false, skillMessage = "已导出 $count 个技能到 ${file.name}") }
            }.onFailure { error ->
                _state.update {
                    it.copy(skillBusy = false, skillMessage = "导出失败：${error.message}")
                }
            }
        }
    }

    private fun isZip(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()

    /** SAF 的 Uri 不带文件名，从 OpenableColumns 里取。 */
    private fun queryDisplayName(uri: android.net.Uri): String? {
        val projection = arrayOf(android.provider.OpenableColumns.DISPLAY_NAME)
        return runCatching {
            getApplication<Application>().contentResolver
                .query(uri, projection, null, null, null)?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use null
                    val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (index < 0) null else cursor.getString(index)
                }
        }.getOrNull()
    }

    /** 用当前语速音调念一句，让用户调完就能听到效果。 */
    fun previewVoice() {
        stopSpeaking()
        speak("七七在这里，语音播报已就绪。") {}
    }

    private suspend fun refreshTasks() {
        _state.update { it.copy(tasks = taskStore.list()) }
    }

    fun restoreTaskSchedules() {
        viewModelScope.launch {
            val tasks = taskStore.list()
            TaskScheduler.restore(getApplication(), tasks)
            val relay = CloudNoticeRelay(getApplication())
            // 先把漏掉的补弹出来，再重新登记接下来的
            relay.catchUp()
            relay.syncAll(tasks)
        }
    }

    fun saveTask(task: ScheduledTask) {
        viewModelScope.launch {
            try {
                taskStore.save(task)
                TaskScheduler.applyAndAwait(getApplication(), task)
                val relay = CloudNoticeRelay(getApplication())
                if (task.enabled && task.cloudRelay) {
                    relay.publish(task, task.nextRunAt())
                } else {
                    relay.withdraw(task.id)
                }
                _state.update { it.copy(tasks = taskStore.list()) }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        tasks = taskStore.list(),
                        toast = "任务已保存，但系统调度失败：${error.message ?: "请检查后台权限"}",
                    )
                }
            }
        }
    }

    fun deleteTask(id: String) {
        viewModelScope.launch {
            try {
                TaskScheduler.cancelAndAwait(getApplication(), id)
                taskStore.delete(id)
                CloudNoticeRelay(getApplication()).withdraw(id)
                _state.update { it.copy(tasks = taskStore.list()) }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.update { it.copy(toast = "删除任务失败：${error.message ?: "系统调度未能取消"}") }
            }
        }
    }

    /** 手动跑一次，不用等触发时间。跑完刷新列表以显示运行结果。 */
    fun runTaskNow(id: String) {
        viewModelScope.launch {
            taskRunner.run(id)
            _state.update { it.copy(tasks = taskStore.list()) }
        }
    }

    // ---------- 语音 ----------

    /** 朗读指定消息；正在念这条时改为停止。 */
    fun toggleSpeak(messageId: String) {
        if (_state.value.speakingMessageId == messageId) {
            stopSpeaking()
            return
        }
        val message = _state.value.messages.firstOrNull { it.id == messageId } ?: return
        val text = message.text
        if (text.isBlank()) return

        stopSpeaking()
        _state.update { it.copy(speakingMessageId = messageId) }
        speak(text) {
            _state.update { s -> if (s.speakingMessageId == messageId) s.copy(speakingMessageId = null) else s }
        }
    }

    /**
     * 按当前引擎念一段。
     *
     * Edge 是联网的，断网、服务端改协议都会失败；开启回退时用系统 TTS 顶上，
     * 至少还能出声，不至于点了没反应。
     */
    private fun speak(text: String, onDone: () -> Unit) {
        val settings = _state.value.voice
        if (settings.engine == VoiceEngine.OPENAI) {
            viewModelScope.launch {
                val ok = openAiSpeaker.speak(text, settings, onDone)
                if (!ok) {
                    val reason = openAiSpeaker.error
                    if (settings.fallbackToSystem) {
                        _state.update { it.copy(error = "在线朗读不可用，已改用系统语音（$reason）") }
                        speaker.speak(text, settings, onDone)
                    } else {
                        _state.update { it.copy(error = "在线朗读失败：$reason") }
                        onDone()
                    }
                }
            }
            return
        }
        if (settings.engine == VoiceEngine.EDGE) {
            viewModelScope.launch {
                val ok = edgeSpeaker.speak(
                    text = text,
                    voice = settings.edgeVoice,
                    rate = settings.rate,
                    pitch = settings.pitch,
                    onDone = onDone,
                )
                if (!ok) {
                    val reason = edgeSpeaker.error
                    if (settings.fallbackToSystem) {
                        _state.update { it.copy(error = "Edge 朗读不可用，已改用系统语音（$reason）") }
                        speaker.speak(text, settings, onDone)
                    } else {
                        _state.update { it.copy(error = "Edge 朗读失败：$reason") }
                        onDone()
                    }
                }
            }
        } else {
            speaker.speak(text, settings, onDone)
        }
    }

    fun stopSpeaking() {
        speaker.stop()
        edgeSpeaker.stop()
        openAiSpeaker.stop()
        _state.update { it.copy(speakingMessageId = null) }
    }

    /**
     * 按最新状态改设置。整份快照替换会把迟到的旧值写回去，
     * 文本框连续输入时表现为丢字符（服务地址少一个字母就解析不了主机）。
     */
    fun mutateVoice(change: (VoiceSettings) -> VoiceSettings) {
        _state.update { state ->
            state.copy(voice = change(state.voice), voiceCatalogMessage = null)
        }
        persistVoice(_state.value.voice)
    }

    fun updateVoiceProviderField(id: String, change: (VoiceProviderProfile) -> VoiceProviderProfile) =
        mutateVoice { settings ->
            if (settings.voiceProviders.none { it.id == id }) settings
            else settings.copy(voiceProviders = settings.voiceProviders.map { if (it.id == id) change(it) else it })
        }

    /** 设置落盘放到后台：每键都要写加密存储，放在主线程会拖住输入。 */
    private fun persistVoice(settings: VoiceSettings) {
        val snapshot = settings
        viewModelScope.launch(Dispatchers.IO) { voiceStore.save(snapshot) }
    }

    fun addSpeechProvider() = addSpeechProfile { settings ->
        SpeechProviderProfile.custom(settings.speechProviders.size + 1)
    }

    fun addTeleAiShortSpeechProvider() = addSpeechProfile { SpeechProviderProfile.teleai() }

    fun addTeleAiXingSpeechProvider() = addSpeechProfile { SpeechProviderProfile.teleaiXingStreaming() }

    fun addXingAudioPreviewProvider() = addSpeechProfile { SpeechProviderProfile.xingAudioPreview() }

    private fun addSpeechProfile(create: (VoiceSettings) -> SpeechProviderProfile) = mutateVoice { settings ->
        val profile = create(settings)
        settings.copy(
            asrEngine = SpeechEngine.OPENAI,
            speechProviders = settings.speechProviders + profile,
            activeSpeechProviderId = profile.id,
        )
    }

    fun removeSpeechProvider(id: String) = mutateVoice { settings ->
        val remaining = settings.speechProviders.filterNot { it.id == id }
        if (remaining.isEmpty()) settings
        else settings.copy(
            speechProviders = remaining,
            activeSpeechProviderId = if (settings.activeSpeechProviderId == id) remaining.first().id
            else settings.activeSpeechProviderId,
        )
    }

    fun updateSpeechProviderField(id: String, change: (SpeechProviderProfile) -> SpeechProviderProfile) =
        mutateVoice { settings ->
            if (settings.speechProviders.none { it.id == id }) settings
            else settings.copy(speechProviders = settings.speechProviders.map { if (it.id == id) change(it) else it })
        }

    fun refreshSpeechModels() {
        val profile = _state.value.voice.activeSpeechProvider
        if (profile.protocol != SpeechApiProtocol.OPENAI || profile.modelsPath.isBlank()) {
            _state.update {
                it.copy(
                    voiceCatalogBusy = null,
                    voiceCatalogMessage = if (profile.models.isNotEmpty()) "已载入该协议的预设模型；服务端没有通用 /models 目录。"
                    else "该协议没有通用 /models 目录，请使用预设或手动填写模型 ID。",
                )
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(voiceCatalogBusy = "speech-models", voiceCatalogMessage = null) }
            val result = voiceCatalogClient.fetchSpeechModels(profile)
            val live = _state.value.voice.speechProviders.firstOrNull { it.id == profile.id }
            val message = when {
                result.value != null -> if (result.value.isEmpty()) "目录返回成功，但没有可显示的模型。模型 ID 仍可手动输入。" else null
                else -> result.error ?: "模型目录读取失败"
            }
            if (live != null && result.value != null) {
                updateSpeechProviderField(profile.id) { it.copy(models = result.value) }
            }
            _state.update { it.copy(voiceCatalogBusy = null, voiceCatalogMessage = message) }
        }
    }

    fun addVoiceProvider() = mutateVoice { settings ->
        val profile = VoiceProviderProfile.custom(settings.voiceProviders.size + 1)
        settings.copy(
            engine = VoiceEngine.OPENAI,
            voiceProviders = settings.voiceProviders + profile,
            activeVoiceProviderId = profile.id,
        )
    }

    fun addBreezeVoiceProvider() = mutateVoice { settings ->
        val profile = VoiceProviderProfile.breeze()
        settings.copy(
            engine = VoiceEngine.OPENAI,
            voiceProviders = settings.voiceProviders + profile,
            activeVoiceProviderId = profile.id,
        )
    }

    fun removeVoiceProvider(id: String) = mutateVoice { settings ->
        val remaining = settings.voiceProviders.filterNot { it.id == id }
        if (remaining.isEmpty()) settings
        else settings.copy(
            voiceProviders = remaining,
            activeVoiceProviderId = if (settings.activeVoiceProviderId == id) remaining.first().id
            else settings.activeVoiceProviderId,
        )
    }

    fun refreshVoiceModels() {
        val profile = _state.value.voice.activeVoiceProvider
        viewModelScope.launch {
            _state.update { it.copy(voiceCatalogBusy = "models", voiceCatalogMessage = null) }
            val result = voiceCatalogClient.fetchModels(profile)
            val current = _state.value.voice
            val live = current.voiceProviders.firstOrNull { it.id == profile.id }
            val message = when {
                result.value != null -> if (result.value.isEmpty()) "目录返回成功，但没有可显示的模型。模型 ID 仍可手动输入。" else null
                else -> result.error ?: "模型目录读取失败"
            }
            if (live != null && result.value != null) {
                updateVoiceProviderField(profile.id) { it.copy(models = result.value) }
            }
            _state.update { it.copy(voiceCatalogBusy = null, voiceCatalogMessage = message) }
        }
    }

    fun refreshVoiceOptions() {
        val profile = _state.value.voice.activeVoiceProvider
        viewModelScope.launch {
            _state.update { it.copy(voiceCatalogBusy = "voices", voiceCatalogMessage = null) }
            val result = voiceCatalogClient.fetchVoices(profile)
            val live = _state.value.voice.voiceProviders.firstOrNull { it.id == profile.id }
            val message = when {
                result.value != null -> if (result.value.isEmpty()) "目录返回成功，但没有可显示的音色。音色 ID 仍可手动输入。" else null
                else -> result.error ?: "音色目录读取失败"
            }
            if (live != null && result.value != null) {
                updateVoiceProviderField(profile.id) { it.copy(voices = result.value) }
            }
            _state.update { it.copy(voiceCatalogBusy = null, voiceCatalogMessage = message) }
        }
    }

    fun startVoiceInput() {
        stopSpeaking()
        _state.update {
            it.copy(
                voiceRecognitionActive = true,
                voiceRecognitionRequestId = it.voiceRecognitionRequestId + 1,
                voiceRecognitionPartial = "",
                voiceInputMessage = null,
                voiceCallActive = false,
                voiceCallPhase = VoiceCallPhase.LISTENING,
                voiceCallError = null,
            )
        }
    }

    fun startVoiceCall() {
        stopSpeaking()
        _state.update {
            it.copy(
                voiceCallActive = true,
                voiceCallPhase = VoiceCallPhase.LISTENING,
                voiceCallError = null,
                voiceRecognitionActive = true,
                voiceRecognitionRequestId = it.voiceRecognitionRequestId + 1,
                voiceRecognitionPartial = "",
                voiceInputMessage = null,
            )
        }
    }

    fun retryVoiceCall() {
        _state.update {
            if (!it.voiceCallActive) it else it.copy(
                voiceCallPhase = VoiceCallPhase.LISTENING,
                voiceCallError = null,
                voiceRecognitionActive = true,
                voiceRecognitionRequestId = it.voiceRecognitionRequestId + 1,
                voiceRecognitionPartial = "",
            )
        }
    }

    fun stopVoiceInput() {
        _state.update {
            it.copy(
                voiceRecognitionActive = false,
                voiceRecognitionPartial = "",
                voiceInputMessage = null,
                voiceAsrRecording = false,
                voiceAsrBusy = false,
                voiceCallActive = false,
                voiceCallPhase = VoiceCallPhase.IDLE,
                voiceCallError = null,
            )
        }
    }

    fun stopVoiceCall() {
        val running = _state.value.isRunning || _state.value.preparingSend
        stopVoiceInput()
        stopSpeaking()
        if (running) cancelRun()
    }

    fun onVoiceRecognitionPartial(text: String) {
        _state.update {
            if (it.voiceRecognitionActive) it.copy(voiceRecognitionPartial = text) else it
        }
    }

    /** 系统识别走 SpeechRecognizer；第三方识别需要权限后才开始录音。 */
    fun onVoicePermissionGranted() {
        if (!_state.value.voiceRecognitionActive) return
        if (_state.value.voice.asrEngine == SpeechEngine.OPENAI) {
            _state.update { it.copy(voiceAsrRecording = true, voiceRecognitionPartial = "") }
        }
    }

    fun stopVoiceRecordingAndSubmit() {
        // 停止录音后由 VoiceRecordingEffect 回调 onVoiceRecordingFinished 上传
        _state.update { if (it.voiceAsrRecording) it.copy(voiceAsrRecording = false) else it }
    }

    fun onVoiceRecordingFinished(file: File) {
        if (!_state.value.voiceRecognitionActive) {
            file.delete()
            return
        }
        _state.update {
            it.copy(
                voiceAsrRecording = false,
                voiceAsrBusy = true,
                voiceRecognitionPartial = "正在识别…",
            )
        }
        viewModelScope.launch {
            val result = VoiceAsr.transcribe(file, _state.value.voice)
            file.delete()
            _state.update { it.copy(voiceAsrBusy = false) }
            if (result.text != null) {
                onVoiceRecognitionResult(result.text)
            } else {
                onVoiceRecognitionError(result.error ?: "语音识别失败")
            }
        }
    }

    fun onVoiceRecordingError(message: String) {
        _state.update { it.copy(voiceAsrRecording = false) }
        onVoiceRecognitionError(message)
    }

    fun onVoiceRecognitionResult(text: String) {
        if (!_state.value.voiceRecognitionActive) return
        val recognized = text.trim()
        val isCall = _state.value.voiceCallActive
        if (recognized.isBlank()) {
            _state.update {
                it.copy(
                    voiceRecognitionActive = false,
                    voiceCallPhase = if (isCall) VoiceCallPhase.ERROR else VoiceCallPhase.IDLE,
                    voiceCallError = if (isCall) "没有识别到内容，再试一次。" else null,
                    voiceInputMessage = if (isCall) null else "没有识别到内容，再试一次。",
                    voiceRecognitionPartial = "",
                )
            }
            return
        }
        updateInput(recognized)
        _state.update {
            it.copy(
                voiceRecognitionActive = false,
                voiceRecognitionPartial = "",
                voiceInputMessage = if (isCall) null else "已填入输入框",
                voiceCallPhase = if (isCall) VoiceCallPhase.THINKING else VoiceCallPhase.IDLE,
                voiceCallError = null,
            )
        }
        if (isCall) send()
    }

    /**
     * 系统没有设置默认语音识别服务（部分机型出厂清空，绑定默认服务必定 ERROR_CLIENT）。
     *
     * 有可用的第三方转写就自动切过去并重新开始；没有就停掉并明确提示去哪配置。
     */
    fun onVoiceSystemUnavailable() {
        val state = _state.value
        if (!state.voiceRecognitionActive) return
        val profile = state.voice.activeSpeechProvider
        val usable = state.voice.speechProviders.any { it.baseUrl.trim().startsWith("http") } &&
            profile.baseUrl.trim().startsWith("http")
        if (usable) {
            mutateVoice { it.copy(asrEngine = SpeechEngine.OPENAI) }
            _state.update {
                it.copy(
                    voiceInputMessage = "系统没有语音识别服务，已自动改用第三方转写：${profile.name.ifBlank { "已配置服务" }}",
                    voiceRecognitionRequestId = it.voiceRecognitionRequestId + 1,
                    voiceRecognitionPartial = "",
                )
            }
        } else {
            _state.update {
                it.copy(
                    voiceRecognitionActive = false,
                    voiceCallActive = false,
                    voiceCallPhase = VoiceCallPhase.IDLE,
                    voiceCallError = if (it.voiceCallActive) "系统没有语音识别服务，请先在「语音识别」里添加第三方转写" else null,
                    voiceInputMessage = "这台设备没有系统语音识别服务，请到「设置 → 语音 → 语音识别」添加第三方转写服务",
                    voiceRecognitionPartial = "",
                )
            }
        }
    }

    fun onVoiceRecognitionError(message: String) {
        if (!_state.value.voiceRecognitionActive) return
        val isCall = _state.value.voiceCallActive
        _state.update {
            it.copy(
                voiceRecognitionActive = false,
                voiceRecognitionPartial = "",
                voiceInputMessage = if (isCall) null else message,
                voiceCallPhase = if (isCall) VoiceCallPhase.ERROR else VoiceCallPhase.IDLE,
                voiceCallError = if (isCall) message else null,
            )
        }
    }

    fun voiceError(): String? = openAiSpeaker.error ?: edgeSpeaker.error ?: speaker.error

    override fun onCleared() {
        speaker.release()
        edgeSpeaker.release()
        openAiSpeaker.release()
        browserEngine.close()
        super.onCleared()
    }

    fun addMcpServer(config: McpServerConfig) {
        // 同 id 不重复添加：市场里点两次「连接」不会变成两条
        if (_state.value.mcpServers.any { it.id == config.id }) return
        val updated = _state.value.mcpServers + config
        mcpStore.save(updated)
        _state.update { it.copy(mcpServers = updated) }
    }

    fun removeMcpServer(id: String) {
        viewModelScope.launch {
            mcpManager.disconnect(id)
            val updated = _state.value.mcpServers.filterNot { it.id == id }
            mcpStore.save(updated)
            _state.update {
                it.copy(
                    mcpServers = updated,
                    mcpStatus = it.mcpStatus - id,
                )
            }
        }
    }

    /**
     * OAuth 回调：浏览器授权完成后，code 与 state 从 MainActivity 传进来。
     * 找到正在等待的服务器，用 code 换 token，然后继续连接。
     */
    fun completeOAuth(code: String, state: String) {
        val waiting = _state.value.mcpOAuthWaiting
        if (waiting == null) {
            _state.update { it.copy(mcpOAuthMessage = "没有正在等待 OAuth 授权的服务器") }
            return
        }
        val config = waiting
        _state.update { it.copy(mcpOAuthWaiting = null, mcpOAuthMessage = "正在换取 token…") }
        viewModelScope.launch {
            val oauthConfig = com.qiqi.agent.mcp.OAuthClient.Config(
                authUrl = config.authUrl,
                tokenUrl = config.tokenUrl,
                clientId = config.clientId,
                clientSecret = config.clientSecret,
                redirectUri = config.redirectUri,
                scope = config.scope,
            )
            try {
                val tokens = oauthClient.exchangeCode(oauthConfig, code)
                val updated = config.copy(
                    accessToken = tokens.accessToken,
                    refreshToken = tokens.refreshToken.orEmpty(),
                    headers = mapOf("Authorization" to "Bearer ${tokens.accessToken}"),
                )
                mcpStore.save(mcpStore.load().map { if (it.id == config.id) updated else it })
                _state.update { it.copy(mcpServers = mcpStore.load()) }
                connectMcpServer(config.id)
            } catch (e: Exception) {
                _state.update { it.copy(mcpOAuthMessage = "授权失败：${e.message}") }
            }
        }
    }

    /** 从应用目录接入：按目录条目的登录方式建配置、连接并发现工具。 */
    fun connectMcpApp(appId: String) {
        val entry = com.qiqi.agent.mcp.McpCatalog.byId(appId) ?: return
        if (_state.value.mcpBusy != null) return
        val existing = _state.value.mcpServers.firstOrNull { it.id == appId }
        if (existing != null && _state.value.mcpStatus[appId]?.startsWith("已连接") == true) return
        _state.update { it.copy(mcpBusy = appId, mcpDetailMessage = it.mcpDetailMessage - appId) }
        viewModelScope.launch {
            try {
                val base = existing ?: McpServerConfig(
                    id = entry.id,
                    name = entry.name,
                    url = entry.url,
                    authType = if (entry.signIn == "oauth") "oauth" else "none",
                )
                var config = base
                if (entry.signIn == "oauth" && config.accessToken.isBlank()) {
                    val discovered = com.qiqi.agent.mcp.McpOAuthDiscovery.discover(
                        entry.url,
                        config.redirectUri,
                    )
                    config = config.copy(
                        authUrl = discovered.authUrl,
                        tokenUrl = discovered.tokenUrl,
                        clientId = discovered.clientId,
                        scope = discovered.scope.ifBlank { config.scope },
                    )
                }
                if (existing == null) {
                    addMcpServer(config)
                } else if (config != existing) {
                    mcpStore.save(mcpStore.load().map { if (it.id == config.id) config else it })
                    _state.update { it.copy(mcpServers = mcpStore.load()) }
                }
                connectMcpServer(config.id)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.update {
                    it.copy(mcpDetailMessage = it.mcpDetailMessage + (appId to "连接失败：${error.message ?: "未知错误"}"))
                }
            } finally {
                _state.update { it.copy(mcpBusy = null) }
            }
        }
    }

    /** 填 Key 的应用：先试连一次，确认可用再保存；连不上就把原因留在详情页。 */
    fun saveMcpAppKey(appId: String, rawKey: String) {
        val entry = com.qiqi.agent.mcp.McpCatalog.byId(appId) ?: return
        val key = rawKey.trim()
        if (key.isEmpty() || _state.value.mcpBusy != null) return
        _state.update { it.copy(mcpBusy = appId, mcpDetailMessage = it.mcpDetailMessage - appId) }
        viewModelScope.launch {
            val config = buildApiKeyConfig(entry, key)
            val connection = mcpManager.connect(config)
            if (connection == null) {
                val reason = mcpManager.error(config.id) ?: "未知错误"
                _state.update {
                    it.copy(
                        mcpBusy = null,
                        mcpDetailMessage = it.mcpDetailMessage + (appId to "Key 验证失败：$reason"),
                    )
                }
                return@launch
            }
            val stored = mcpStore.load().filterNot { it.id == config.id } + config
            mcpStore.save(stored)
            _state.update {
                it.copy(
                    mcpBusy = null,
                    mcpServers = stored,
                    mcpStatus = it.mcpStatus + (config.id to "已连接，发现 ${connection.tools.size} 个工具"),
                    mcpDetailMessage = it.mcpDetailMessage + (appId to "已验证并保存"),
                )
            }
        }
    }

    private fun buildApiKeyConfig(
        entry: com.qiqi.agent.mcp.McpCatalogEntry,
        key: String,
    ): com.qiqi.agent.mcp.McpServerConfig {
        val headers = linkedMapOf<String, String>()
        val url = if (entry.keyIn == "query") {
            val sep = if (entry.url.contains('?')) "&" else "?"
            "${entry.url}$sep${entry.keyName}=${java.net.URLEncoder.encode(key, "UTF-8")}"
        } else {
            headers[entry.keyName] = entry.keyPrefix + key
            entry.url
        }
        return com.qiqi.agent.mcp.McpServerConfig(
            id = entry.id,
            name = entry.name,
            url = url,
            headers = headers,
            authType = "none",
        )
    }

    /** 连接并发现工具。状态写回界面，失败也照常展示原因。 */
    fun connectMcpServer(id: String) {
        val config = _state.value.mcpServers.firstOrNull { it.id == id } ?: return

        // OAuth：还没授权过就先打开浏览器；授权完成后 completeOAuth 接手
        if (config.authType == "oauth" && config.accessToken.isBlank()) {
            _state.update {
                it.copy(
                    mcpOAuthWaiting = config,
                    mcpOAuthMessage = "请在浏览器里完成授权",
                    mcpStatus = it.mcpStatus + (id to "等待 OAuth 授权…"),
                )
            }
            oauthClient.authorize(
                com.qiqi.agent.mcp.OAuthClient.Config(
                    authUrl = config.authUrl,
                    tokenUrl = config.tokenUrl,
                    clientId = config.clientId,
                    clientSecret = config.clientSecret,
                    redirectUri = config.redirectUri,
                    scope = config.scope,
                ),
            )
            return
        }

        _state.update {
            it.copy(
                mcpStatus = it.mcpStatus + (id to "连接中…"),
                mcpBusy = id,
                mcpDetailMessage = it.mcpDetailMessage - id,
            )
        }

        viewModelScope.launch {
            val connection = mcpManager.connect(config)
            val message = if (connection != null) {
                "已连接，发现 ${connection.tools.size} 个工具"
            } else {
                "连接失败：${mcpManager.error(id) ?: "未知错误"}"
            }
            _state.update {
                it.copy(
                    mcpStatus = it.mcpStatus + (id to message),
                    mcpBusy = null,
                    mcpDetailMessage = it.mcpDetailMessage + (id to message),
                )
            }
        }
    }

    // ---------- 会话 ----------

    fun updateInput(text: String) {
        _state.update {
            it.copy(input = text, referencedConversations = ConversationReferences.active(text, it.referencedConversations))
        }
        if (_state.value.groupMembers.isEmpty() && ConversationReferences.query(text) != null) {
            openQuotePicker()
        } else if (_state.value.quotePickerOpen) {
            closeQuotePicker()
        }
    }

    /** 输入栏「+」→ 应用：把 MCP 服务器名写进输入框，让模型这一轮优先用它。 */
    fun useApp(server: McpServerConfig) = _state.update {
        val line = "请使用应用「${server.name}」"
        val text = it.input.trimEnd()
        it.copy(input = if (text.isEmpty()) line else "$text\n$line")
    }

    fun useSkill(skill: Skill) = _state.update {
        val line = "请使用技能「${skill.name}」"
        val text = it.input.trimEnd()
        it.copy(input = if (text.isEmpty()) line else "$text\n$line")
    }

    // ---------- 引用对话 ----------

    private var quotePickerJob: Job? = null

    fun beginConversationMention() {
        val text = _state.value.input.trimEnd()
        val next = when {
            ConversationReferences.query(text) != null -> text
            text.isEmpty() -> "@"
            else -> "$text @"
        }
        updateInput(next)
        openQuotePicker()
    }

    fun openQuotePicker() {
        if (_state.value.quotePickerOpen) return
        val currentId = _state.value.currentSessionId
        quotePickerJob?.cancel()
        _state.update { it.copy(quotePickerOpen = true, quotePickerBusy = true, quoteConversations = emptyList()) }
        quotePickerJob = viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                sessionStore.listSessions()
                    .filter { it.id != currentId }
                    .map { summary ->
                        val loaded = sessionStore.load(summary.id)
                        val last = loaded?.messages
                            ?.lastOrNull { it.role == "user" || it.role == "assistant" }
                        val preview = last?.let {
                            it.displayText ?: it.parts.mapNotNull { part -> part.text }.joinToString(" ")
                        }.orEmpty()
                        QuoteConversation(
                            sessionId = summary.id,
                            title = summary.title.ifBlank { "未命名对话" },
                            preview = preview.replace(Regex("\\s+"), " ").take(60),
                            updatedAt = summary.updatedAt,
                        )
                    }
            }
            _state.update {
                if (it.currentSessionId != currentId || !it.quotePickerOpen) it
                else it.copy(quoteConversations = items, quotePickerBusy = false)
            }
        }
    }

    fun closeQuotePicker() {
        quotePickerJob?.cancel()
        _state.update { it.copy(quotePickerOpen = false, quotePickerBusy = false, quoteConversations = emptyList()) }
    }

    fun pickQuoteConversation(sessionId: String) {
        val source = _state.value
        if (!source.quotePickerOpen || sessionId == source.currentSessionId) return
        val existing = source.referencedConversations.firstOrNull { it.sessionId == sessionId }
        if (existing == null && source.referencedConversations.size >= ConversationReferences.MAX_COUNT) {
            _state.update { it.copy(toast = "每条消息最多引用 3 个对话") }
            return
        }
        quotePickerJob?.cancel()
        _state.update { it.copy(quotePickerBusy = true) }
        quotePickerJob = viewModelScope.launch {
            val session = sessionStore.load(sessionId)
            val ref = session?.let {
                withContext(Dispatchers.IO) {
                    ConversationRef(it.id, it.title.ifBlank { "未命名对话" }, ConversationReferences.excerpt(it.messages))
                }
            }
            _state.update { state ->
                if (state.currentSessionId != source.currentSessionId || state.input != source.input || !state.quotePickerOpen) {
                    state
                } else if (ref == null) {
                    state.copy(quotePickerBusy = false, toast = "原对话已删除")
                } else {
                    state.copy(
                        input = if (existing != null) source.input.substringBeforeLast('@')
                            else ConversationReferences.insert(source.input, ref.sessionId),
                        referencedConversations = state.referencedConversations.filterNot { it.sessionId == ref.sessionId } + ref,
                        quotePickerOpen = false,
                        quotePickerBusy = false,
                        quoteConversations = emptyList(),
                    )
                }
            }
        }
    }

    fun removeConversationRef(sessionId: String) {
        updateInput(ConversationReferences.remove(_state.value.input, sessionId))
    }

    /** 选中一条消息作为引用；只收有正文的用户/助手消息。 */
    fun pickQuote(messageId: String) {
        val state = _state.value
        val message = state.messages.firstOrNull { it.id == messageId } ?: return
        val speaker = when (message.role) {
            UiMessage.Role.USER -> state.profile.displayName.ifBlank { "我" }
            UiMessage.Role.ASSISTANT -> message.author
                ?.let { id -> state.bots.firstOrNull { it.id == id }?.name }
                ?: state.activeBot?.name
                ?: "助手"
            else -> return
        }
        val text = message.text.trim()
        if (text.isEmpty()) return
        _state.update {
            it.copy(quote = QuoteRef(message.id, speaker, text), quotePickerOpen = false)
        }
    }

    /** 长按单个气泡引用：只引用这一段，而不是整条回复。 */
    fun quoteBubble(messageId: String, text: String) {
        val state = _state.value
        val message = state.messages.firstOrNull { it.id == messageId } ?: return
        val speaker = when (message.role) {
            UiMessage.Role.USER -> state.profile.displayName.ifBlank { "我" }
            UiMessage.Role.ASSISTANT -> message.author
                ?.let { id -> state.bots.firstOrNull { it.id == id }?.name }
                ?: state.activeBot?.name
                ?: "助手"
            else -> return
        }
        val clean = text.trim()
        if (clean.isEmpty()) return
        _state.update {
            it.copy(quote = QuoteRef(messageId, speaker, clean), quotePickerOpen = false)
        }
    }

    fun clearQuote() = _state.update { it.copy(quote = null) }

    // ---------- 输入栏附件与计划 / 目标 ----------

    fun pickPhoto() = _state.update { it.copy(photoPicking = true) }

    fun cancelPhotoPicking() = _state.update { it.copy(photoPicking = false) }

    fun pickFile() = _state.update { it.copy(filePicking = true) }

    fun cancelFilePicking() = _state.update { it.copy(filePicking = false) }

    fun takePhoto() = _state.update { it.copy(cameraPicking = true) }

    fun cancelCameraPicking() = _state.update { it.copy(cameraPicking = false) }

    fun attachPhoto(uri: Uri) = attach(uri, "图片读取失败")

    /** Photo Picker 多选：逐张导入，失败的跳过，成功后一次性入队。 */
    fun attachPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val imported = withContext(Dispatchers.IO) {
                uris.mapNotNull { ComposerAttachments.import(getApplication(), it) }
            }
            if (imported.isEmpty()) {
                _state.update { it.copy(toast = "图片读取失败") }
                return@launch
            }
            _state.update { it.copy(attachments = it.attachments + imported) }
        }
    }

    fun attachFile(uri: Uri) = attach(uri, "文件读取失败")

    /** 拍照结果：相机写在缓存目录，搬进工作区后把临时文件删了。 */
    fun finishCameraShot(file: File?) {
        if (file == null) return
        viewModelScope.launch {
            val attachment = withContext(Dispatchers.IO) {
                ComposerAttachments.importFile(
                    getApplication(),
                    file,
                    "照片-${System.currentTimeMillis()}.jpg",
                ).also { file.delete() }
            }
            if (attachment == null) {
                _state.update { it.copy(toast = "照片保存失败") }
                return@launch
            }
            _state.update { it.copy(attachments = it.attachments + attachment) }
        }
    }

    fun removeAttachment(id: String) = _state.update { state ->
        state.copy(attachments = state.attachments.filterNot { it.id == id })
    }

    fun togglePlanMode() = _state.update { it.copy(planMode = !it.planMode) }

    /** 空文本等于取消目标。 */
    fun setGoal(text: String) = _state.update {
        it.copy(goal = text.trim().takeIf { goal -> goal.isNotEmpty() })
    }

    fun clearGoal() = _state.update { it.copy(goal = null) }

    private fun attach(uri: Uri, failure: String) {
        viewModelScope.launch {
            val attachment = withContext(Dispatchers.IO) {
                ComposerAttachments.import(getApplication(), uri)
            }
            if (attachment == null) {
                _state.update { it.copy(toast = failure) }
                return@launch
            }
            _state.update { it.copy(attachments = it.attachments + attachment) }
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    private fun cancelConversationWork() {
        conversationVersion++
        sendPreparation?.cancel()
        runQueue.cancel()
        runJob?.cancel()
        _state.update { it.copy(preparingSend = false, isRunning = false, pendingApproval = null, pendingHandOver = null) }
    }

    fun newSession() {
        closeQuotePicker()
        cancelConversationWork()
        // 先不落盘：切过来看看不写消息的话，不该在抽屉里留一条空会话
        history.clear()
        _state.update {
            it.copy(
                currentSessionId = null,
                messages = emptyList(),
                input = "",
                error = null,
                attachments = emptyList(),
                quote = null,
                referencedConversations = emptyList(),
                quotePickerOpen = false,
                planMode = false,
                goal = null,
                tempChat = false,
                contextUsage = null,
                contextSummary = null,
                summaryUpTo = 0,
                summaryWatermarkVersion = 0,
                compressing = false,
                restoringSession = false,
            )
        }
    }

    fun openSession(id: String) {
        closeQuotePicker()
        cancelConversationWork()
        viewModelScope.launch { loadSession(id) }
    }

    /**
     * 载入会话。它属于别的 Bot 时顺手切过去，
     * 否则顶栏显示的人格与实际对话用的模型会对不上。
     */
    private suspend fun loadSession(id: String) {
        closeQuotePicker()
        val session = sessionStore.load(id) ?: return
        // 旧版本把系统提示词也存进了会话，别把它当消息显示
        val visible = session.messages.filterNot { it.role == "system" }
        val summary = ContextCompress.restore(
            session.contextSummary,
            session.summaryUpTo,
            visible.size,
            session.summaryWatermarkVersion,
        )
        // 记下当前停留的会话，下次启动直接回到这里
        welcomePrefs.edit().putString(KEY_LAST_SESSION, id).apply()
        com.qiqi.agent.life.AppState.activeSessionId = id
        com.qiqi.agent.life.AppState.activeBotId = session.botId
        history.clear()
        history += visible.map { it.toDomain() }
        // 打开即已读
        if (session.unread) sessionStore.setUnread(id, false)
        val owner = session.botId
        val groupId = session.groupId
        // 群聊会话不归任何单个 Bot，头上要切到那个群；单聊才切 Bot
        val switched = groupId == null &&
            owner != null &&
            owner != _state.value.activeBotId &&
            _state.value.bots.any { it.id == owner }
        val file = if (switched) botStore.activate(owner) else null
        _state.update {
            it.copy(
                bots = file?.bots ?: it.bots,
                activeBotId = if (groupId != null) null else (file?.activeId ?: it.activeBotId),
                activeGroupId = groupId,
                currentSessionId = id,
                input = "",
                sessions = sessionStore.listSessions(),
                planMode = session.planMode,
                goal = session.goal,
                contextSummary = summary.text,
                summaryUpTo = summary.upTo,
                summaryWatermarkVersion = if (summary.text == null) 0
                else ContextCompress.SUMMARY_WATERMARK_VERSION,
                compressing = false,
                attachments = emptyList(),
                quote = null,
                referencedConversations = emptyList(),
                quotePickerOpen = false,
                messages = toUiMessages(session),
                selectingTextId = null,
                error = null,
                restoringSession = false,
            )
        }
        // 重开会话时先把用量算出来，顶栏圆环不用等下一轮才有值
        refreshContextUsage(0)
    }

    /** 把一个存储会话的消息转成界面消息。启动恢复与会话切换共用。 */
    private fun toUiMessages(session: StoredSession): List<UiMessage> =
        session.messages.filterNot { it.role == "system" }.flatMap { stored ->
            if (stored.role == "tool") {
                val views = stored.toolResults
                    // speak 的音频标记已并入助手正文，不再作为工具行显示
                    .filterNot { it.name == "speak" && it.content.startsWith("![语音") }
                return@flatMap views.mapIndexed { index, result ->
                    UiMessage(
                        role = UiMessage.Role.TOOL,
                        text = result.content.take(2000),
                        toolName = result.name.takeIf { it.isNotBlank() },
                        toolArguments = result.arguments,
                        callId = result.callId,
                        step = result.step,
                        isError = result.isError,
                        at = stored.at.takeIf { it > 0 } ?: session.updatedAt,
                    )
                }
            }
            listOf(
                UiMessage(
                    role = when (stored.role) {
                        "user" -> UiMessage.Role.USER
                        "assistant" -> UiMessage.Role.ASSISTANT
                        else -> UiMessage.Role.SYSTEM
                    },
                    text = stored.displayText ?: stored.parts.joinToString("") { it.text.orEmpty() }
                        .ifBlank { stored.toolResults.joinToString("\n") { r -> r.content } },
                    inputText = stored.inputText,
                    conversationRefs = stored.conversationRefs,
                    isError = stored.toolResults.any { it.isError },
                    taskName = stored.taskName,
                    tokens = stored.tokens,
                    // 旧数据没有时间，用会话更新时间兑一个，避免时间分隔全部堆到开头
                    at = stored.at.takeIf { it > 0 } ?: session.updatedAt,
                    toolArguments = stored.toolArguments
                        .ifBlank { stored.toolCalls.firstOrNull()?.arguments.orEmpty() },
                    reasoning = stored.reasoning,
                    reasoningMs = stored.reasoningMs,
                    images = stored.parts.filter { it.type == "image" }.mapNotNull { it.dataUrl },
                    attachments = stored.attachments.map { ChatAttachment(name = it.name, path = it.path) },
                    author = stored.author,
                    quote = stored.quote,
                ),
            )
        }

    /**
     * 启动时同步恢复上次停留的会话。
     *
     * 必须在 init 里、第一帧之前跑完：用协程的话会先渲染一帧空列表，
     * 表现为「打开应用闪一下空白」。
     */
    private fun restoreLastSessionNow() {
        val id = welcomePrefs.getString(KEY_LAST_SESSION, null) ?: return
        val session = sessionStore.loadNow(id) ?: return
        val visible = session.messages.filterNot { it.role == "system" }
        val summary = ContextCompress.restore(
            session.contextSummary,
            session.summaryUpTo,
            visible.size,
            session.summaryWatermarkVersion,
        )
        com.qiqi.agent.life.AppState.activeSessionId = id
        com.qiqi.agent.life.AppState.activeBotId = session.botId
        history.clear()
        history += visible.map { it.toDomain() }
        _state.update {
            it.copy(
                currentSessionId = id,
                activeGroupId = session.groupId,
                messages = toUiMessages(session),
                planMode = session.planMode,
                goal = session.goal,
                contextSummary = summary.text,
                summaryUpTo = summary.upTo,
                summaryWatermarkVersion = if (summary.text == null) 0
                else ContextCompress.SUMMARY_WATERMARK_VERSION,
                restoringSession = false,
            )
        }
    }

    fun deleteSession(id: String) {
        // 主对话是每个 Bot 的底线，删了就没了；要换先在 Bot 设置里换主对话
        if (_state.value.bots.any { it.mainSessionId == id }) {
            _state.update { it.copy(mainSessionDeleteBlocked = true) }
            return
        }
        viewModelScope.launch {
            sessionStore.delete(id)
            historyIndex.removeSession(id)
            val remaining = sessionStore.listSessions()
            _state.update { state ->
                val removedRef = state.referencedConversations.any { it.sessionId == id }
                state.copy(
                    sessions = remaining,
                    input = if (removedRef) ConversationReferences.remove(state.input, id) else state.input,
                    referencedConversations = state.referencedConversations.filterNot { it.sessionId == id },
                )
            }
            if (_state.value.currentSessionId == id) {
                val groupId = _state.value.activeGroupId
                val mine = if (groupId != null) {
                    remaining.filter { it.groupId == groupId }
                } else {
                    remaining.filter { it.botId == _state.value.activeBotId }
                }
                if (mine.isEmpty()) newSession() else loadSession(mine.first().id)
            }
        }
    }

    fun dismissMainSessionDeleteBlocked() =
        _state.update { it.copy(mainSessionDeleteBlocked = false) }

    // ---------- 供应商 ----------

    fun openProviders() = push(Screen.Providers)

    /** 输入栏点模型名：进模型选择页，而不是供应商管理页。 */

    fun openModelRoles() = push(Screen.ModelRoles)

    /** 默认模型页点某一行：进该用途的模型选择页。 */
    fun openModelRolePicker(role: com.qiqi.agent.data.ModelRole) {
        push(Screen.ModelRolePicker(role))
    }

    /** 选中某个用途的模型；两个参数都传 null 表示这个用途不单独指定。 */
    fun pickRoleModel(providerId: String?, model: String?) {
        val role = (_state.value.current as? Screen.ModelRolePicker)?.role ?: return
        val roles = _state.value.roles.with(role, providerId, model)
        rolesStore.save(roles)
        _state.update { it.copy(roles = roles) }
        back()
    }

    // ---------- Bots ----------

    fun openBots() = push(Screen.Bots)

    // ---------- 主对话 ----------

    /** 主对话固定叫这个名字，也不允许改。 */
    private val mainTitle: String get() = "主对话"

    /**
     * 保证每个 Bot 都有一条主对话。
     *
     * 老版本没有这个字段：已有会话的挑最早那条升成主对话（它就是「初始的对话」），
     * 一条都没有的新建一条。
     */
    private suspend fun ensureMainSessions() {
        var file = botStore.load()
        var touched = false
        file.bots.forEach { bot ->
            val current = bot.mainSessionId?.let { id -> sessionStore.load(id) }
            if (current != null && current.botId == bot.id) {
                if (!current.pinned || current.title != mainTitle) {
                    sessionStore.save(current.copy(pinned = true, title = mainTitle))
                    touched = true
                }
                return@forEach
            }
            val mine = sessionStore.listSessions().filter { it.botId == bot.id }
            val target = mine.minByOrNull { it.createdAt }
            val session = target?.let { sessionStore.save(it.copy(pinned = true, title = mainTitle)) }
                ?: sessionStore.save(
                    sessionStore.create(title = mainTitle, botId = bot.id).copy(pinned = true),
                )
            file = botStore.upsert(bot.copy(mainSessionId = session.id))
            touched = true
        }
        if (touched) {
            _state.update { it.copy(bots = file.bots, sessions = sessionStore.listSessions()) }
        }
    }

    /** Bot 设置里换主对话：新主升顶改名，旧主放回普通会话。 */
    fun setMainSession(botId: String, sessionId: String) {
        val bot = _state.value.bots.firstOrNull { it.id == botId } ?: return
        if (bot.mainSessionId == sessionId) return
        viewModelScope.launch {
            bot.mainSessionId?.let { previous ->
                sessionStore.load(previous)?.let { old ->
                    if (old.botId == botId) {
                        sessionStore.save(old.copy(pinned = false, title = "新对话"))
                    }
                }
            }
            sessionStore.load(sessionId)?.let { target ->
                sessionStore.save(target.copy(pinned = true, title = mainTitle))
            }
            val file = botStore.upsert(bot.copy(mainSessionId = sessionId))
            _state.update {
                it.copy(
                    bots = file.bots,
                    sessions = sessionStore.listSessions(),
                )
            }
            back()
        }
    }

    /** 当前 Bot 的会话列表（选主对话用）。 */
    fun botSessionsOf(botId: String): List<StoredSession> =
        _state.value.sessions
            .filter { it.botId == botId }
            .sortedByDescending { it.updatedAt }

    fun openBotMainSession(botId: String) = push(Screen.BotMainSession(botId))

    // ---------- 群聊 ----------

    fun openGroups() = push(Screen.Groups)

    /** 新建群聊：先开草稿页，确认后建群并切过去。 */
    fun newGroupDraft() = _state.update {
        it.copy(
            groupDraft = GroupDraft(
                title = "群聊",
                memberIds = listOfNotNull(it.activeBotId),
                mode = GroupReplyMode.ALL,
            ),
        )
    }

    /** 现有多群聊点进去：可以改群名、成员与发言方式。 */
    fun editGroupDraft(groupId: String) {
        val group = _state.value.groups.firstOrNull { it.id == groupId } ?: return
        _state.update {
            it.copy(
                groupDraft = GroupDraft(
                    groupId = group.id,
                    title = group.name,
                    memberIds = group.memberIds,
                    mode = group.mode,
                ),
            )
        }
    }

    fun closeGroupDraft() = _state.update { it.copy(groupDraft = null) }

    fun setGroupTitle(title: String) = _state.update { state ->
        state.copy(groupDraft = state.groupDraft?.copy(title = title))
    }

    fun toggleGroupMember(botId: String) = _state.update { state ->
        val draft = state.groupDraft
        if (draft == null) {
            state
        } else {
            val members = if (botId in draft.memberIds) {
                draft.memberIds - botId
            } else {
                draft.memberIds + botId
            }
            state.copy(groupDraft = draft.copy(memberIds = members))
        }
    }

    fun setGroupMode(mode: GroupReplyMode) = _state.update { state ->
        state.copy(groupDraft = state.groupDraft?.copy(mode = mode))
    }

    /** 保存群聊：新建则建群并切过去，已有则改元信息。 */
    fun saveGroupDraft() {
        val draft = _state.value.groupDraft ?: return
        if (draft.memberIds.size < 2) {
            _state.update { it.copy(toast = "群聊至少选两个 Bot") }
            return
        }
        val title = draft.title.trim().ifBlank { "群聊" }
        val now = System.currentTimeMillis()
        val existing = draft.groupId?.let { id -> _state.value.groups.firstOrNull { it.id == id } }
        val group = existing?.copy(
            name = title,
            memberIds = draft.memberIds,
            replyMode = draft.mode.id,
            updatedAt = now,
        ) ?: Group(
            id = UUID.randomUUID().toString(),
            name = title,
            memberIds = draft.memberIds,
            replyMode = draft.mode.id,
            createdAt = now,
            updatedAt = now,
        )
        val groups = groupStore.upsert(group)
        _state.update { it.copy(groupDraft = null, groups = groups) }
        if (existing == null) switchToGroup(group.id) else refreshGroupIfOpen(group.id)
    }

    /**
     * 把旧的 `MEMORY.md` 里的「核心记忆」条目搬进记忆引擎。
     *
     * 只搬一次：按「文件大小 + 修改时间」记账，文件没变就不重复搬。
     * 引擎自己会按相似度合并，所以即便重复导入也不会堆出一堆一模一样的老条目。
     */
    private suspend fun importLegacyMemory() {
        val prefs = getApplication<Application>()
            .getSharedPreferences("qiqi_memory_engine", android.content.Context.MODE_PRIVATE)
        val targets = buildList {
            add(
                Triple(
                    com.qiqi.agent.memory.MemoryScope.Global,
                    File(getApplication<Application>().filesDir, "MEMORY.md"),
                    "global",
                ),
            )
            _state.value.bots.forEach { bot ->
                add(
                    Triple(
                        com.qiqi.agent.memory.MemoryScope.Bot(bot.id),
                        com.qiqi.agent.data.BotFiles.memory(getApplication(), bot.id),
                        "bot:${bot.id}",
                    ),
                )
            }
        }
        targets.forEach { (scope, file, key) ->
            if (!file.exists()) return@forEach
            val stamp = "${file.length()}-${file.lastModified()}"
            if (prefs.getString("imported:$key", null) == stamp) return@forEach
            val text = runCatching { file.readText() }.getOrNull().orEmpty()
            val bullets = com.qiqi.agent.persona.Evolution.parseMemoryBullets(
                // parseMemoryBullets 只认列表行，正文里的标题与段落会被自然丢掉
                text.lineSequence().filter { it.trimStart().startsWith("-") || it.trimStart().startsWith("•") }
                    .joinToString("\n"),
            )
            bullets.forEach { bullet ->
                runCatching {
                    memoryEngine.remember(
                        scope = scope,
                        text = bullet,
                        source = "import:md",
                    )
                }
            }
            prefs.edit().putString("imported:$key", stamp).apply()
        }
    }

    /** 一个群下面可以有很多个会话，这里只是把群当成「所有者」切过去。 */
    fun switchToGroup(groupId: String) {
        val group = _state.value.groups.firstOrNull { it.id == groupId } ?: return
        cancelConversationWork()
        _state.update { it.copy(activeGroupId = group.id, activeBotId = null, botSwitcherOpen = false) }
        viewModelScope.launch {
            val latest = sessionStore.listSessions().firstOrNull { it.groupId == group.id }
            if (latest == null) newSession() else loadSession(latest.id)
        }
    }

    /** 正在看的群改了成员/方式：刷新一下，顶栏和发言编排都要用新值。 */
    private fun refreshGroupIfOpen(groupId: String) {
        val current = _state.value.currentSession ?: return
        if (current.groupId != groupId) return
        refreshContextUsage()
    }

    /** 解散群聊：群下的对话一起删，不能留一堆没有主的会话。 */
    fun deleteGroup(groupId: String) {
        viewModelScope.launch {
            sessionStore.listSessions()
                .filter { it.groupId == groupId }
                .forEach { session ->
                    sessionStore.delete(session.id)
                    historyIndex.removeSession(session.id)
                }
            val groups = groupStore.delete(groupId)
            val sessions = sessionStore.listSessions()
            _state.update {
                it.copy(groupDraft = null, groups = groups, sessions = sessions)
            }
            if (_state.value.activeGroupId == groupId) {
                // 群没了，回到 Bot：优先当前还在的 Bot，否则第一个
                val fallback = _state.value.bots.firstOrNull()
                _state.update { it.copy(activeGroupId = null) }
                if (fallback != null) switchBot(fallback.id) else newSession()
            }
        }
    }

    fun openBotSwitcher() {
        _state.update { it.copy(botSwitcherOpen = true) }
    }

    fun closeBotSwitcher() {
        _state.update { it.copy(botSwitcherOpen = false) }
    }

    /** 从顶栏面板直接换 Bot：人格、模型和会话列表一起换。 */
    fun switchBot(id: String) {
        closeQuotePicker()
        val file = botStore.activate(id)
        cancelConversationWork()
        com.qiqi.agent.life.AppState.activeBotId = id
        _state.update {
            it.copy(
                bots = file.bots,
                activeBotId = file.activeId,
                activeGroupId = null,
                input = "",
                referencedConversations = emptyList(),
                quote = null,
                botSwitcherOpen = false,
            )
        }
        viewModelScope.launch { openBotSession(file.activeId) }
    }

    /** 打开某个 Bot 最近一次的会话；它还没有会话就先摆个空白聊天。 */
    private suspend fun openBotSession(botId: String?) {
        if (botId == null) {
            newSession()
            return
        }
        val main = _state.value.bots.firstOrNull { it.id == botId }?.mainSessionId
        val target = sessionStore.listSessions().let { all ->
            main?.let { id -> all.firstOrNull { it.id == id } }
                ?: all.firstOrNull { it.botId == botId }
        }
        if (target == null) newSession() else loadSession(target.id)
    }

    fun setBotQuery(text: String) {
        _state.update { it.copy(botQuery = text) }
    }

    // ---------- 应用身份 ----------

    /** 名字与头像跟随账号：未登录时只提示，不打开编辑。 */
    fun openProfileEditor() {
        if (_state.value.cloudAccount == null) {
            _state.update { it.copy(toast = "登录账号后才能修改名字与头像") }
            return
        }
        _state.update { it.copy(profileEditing = true) }
    }

    fun closeProfileEditor() {
        _state.update { it.copy(profileEditing = false) }
    }

    /** 名字与签名一起提交：空名字退回默认值，不把卡片搞成空白。 */
    fun saveProfile(name: String, signature: String) {
        val next = _state.value.profile.copy(
            name = name.trim().ifBlank { com.qiqi.agent.data.AppProfile.DEFAULT_NAME },
            signature = signature.trim(),
        )
        profileStore.save(next)
        _state.update { it.copy(profile = next, profileEditing = false) }
    }

    /** 请求选应用头像图。由 Activity 监听到标志后拉起系统选择器。 */
    fun pickProfileAvatar() {
        if (_state.value.cloudAccount == null) {
            _state.update { it.copy(profileAvatarError = "登录账号后才能设置头像") }
            return
        }
        _state.update { it.copy(profileAvatarPicking = true) }
    }

    fun cancelProfileAvatarPicking() {
        _state.update { it.copy(profileAvatarPicking = false) }
    }

    fun setProfileAvatarImage(uri: android.net.Uri) {
        val context = getApplication<android.app.Application>()
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                com.qiqi.agent.data.ProfileAvatars.save(context, uri)
            }
            if (saved == null) {
                _state.update { it.copy(profileAvatarError = "这张图片读不出来，换一张试试") }
                return@launch
            }
            val next = _state.value.profile.copy(avatarImage = saved)
            profileStore.save(next)
            _state.update { it.copy(profileAvatarError = null, profile = next) }
        }
    }

    fun clearProfileAvatarImage() {
        com.qiqi.agent.data.ProfileAvatars.delete(getApplication())
        val next = _state.value.profile.copy(avatarImage = null)
        profileStore.save(next)
        _state.update { it.copy(profileAvatarError = null, profile = next) }
    }

    fun openBotEditor(id: String?) {
        val existing = id?.let { target -> _state.value.bots.firstOrNull { it.id == target } }
        val draft = existing ?: com.qiqi.agent.data.Bot(id = UUID.randomUUID().toString())
        _state.update { it.copy(botDraft = draft) }
        push(Screen.BotEditor(id))
    }

    /** 编辑页返回：丢弃未保存的修改。 */
    fun closeBotEditor() {
        val draft = _state.value.botDraft
        // 新建了却没保存的 Bot，头像图别留在磁盘上
        if (draft != null && _state.value.bots.none { it.id == draft.id }) {
            com.qiqi.agent.data.BotAvatars.delete(getApplication(), draft.id)
        }
        popScreen { it.copy(botDraft = null, botAvatarError = null) }
    }

    /** 请求选头像图。由 Activity 监听到标志后拉起系统选择器。 */
    fun pickBotAvatar() {
        _state.update { it.copy(avatarPicking = true) }
    }

    /** 详情页 / 形象页直接换头像：不经过 Bot 编辑草稿，选完立即落盘。 */
    fun pickBotAvatarFor(id: String) {
        avatarTargetId = id
        _state.update { it.copy(avatarPicking = true) }
    }

    private var avatarTargetId: String? = null

    /** 选好图后缩图存进应用目录；有 [avatarTargetId] 时直接写回该 Bot。 */
    fun setBotAvatarForPicked(uri: android.net.Uri): Boolean {
        val target = avatarTargetId ?: return false
        avatarTargetId = null
        val context = getApplication<android.app.Application>()
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                com.qiqi.agent.data.BotAvatars.save(context, target, uri)
            }
            if (saved == null) {
                _state.update { it.copy(toast = "这张图片读不出来，换一张试试") }
                return@launch
            }
            updateBot(target) { it.copy(avatarImage = saved) }
        }
        return true
    }

    fun cancelBotAvatarPicking() {
        _state.update { it.copy(avatarPicking = false) }
    }

    /** 选好图后缩图存进应用目录，旧图原地覆盖。 */
    fun setBotAvatarImage(uri: android.net.Uri) {
        val draft = _state.value.botDraft ?: return
        val context = getApplication<android.app.Application>()
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                com.qiqi.agent.data.BotAvatars.save(context, draft.id, uri)
            }
            if (saved == null) {
                _state.update { it.copy(botAvatarError = "这张图片读不出来，换一张试试") }
                return@launch
            }
            _state.update { s ->
                s.copy(
                    botAvatarError = null,
                    botDraft = s.botDraft?.copy(avatarImage = saved),
                )
            }
        }
    }

    /** 改回 emoji 头像。 */
    fun clearBotAvatarImage() {
        val draft = _state.value.botDraft ?: return
        com.qiqi.agent.data.BotAvatars.delete(getApplication(), draft.id)
        _state.update { s ->
            s.copy(botAvatarError = null, botDraft = s.botDraft?.copy(avatarImage = null))
        }
    }

    private fun editDraft(transform: (com.qiqi.agent.data.Bot) -> com.qiqi.agent.data.Bot) {
        _state.update { s -> s.copy(botDraft = s.botDraft?.let(transform)) }
    }

    fun setBotName(text: String) = editDraft { it.copy(name = text) }

    fun setBotIntro(text: String) = editDraft { it.copy(intro = text) }

    fun setBotAvatar(emoji: String) = editDraft { it.copy(avatar = emoji) }

    fun setBotPrompt(text: String) = editDraft { it.copy(systemPrompt = text) }

    fun setBotModel(providerId: String?, model: String?) =
        editDraft { it.copy(providerId = providerId, model = model) }

    fun setBotTemperature(value: Double?) = editDraft { it.copy(temperature = value) }

    fun setBotTopP(value: Double?) = editDraft { it.copy(topP = value) }

    /** 变量追加到提示词末尾，位置由用户自己挪。 */
    fun insertBotVariable(variable: String) = editDraft {
        val base = it.systemPrompt.trimEnd()
        it.copy(systemPrompt = if (base.isEmpty()) variable else base + "\n" + variable)
    }

    fun resetBotPrompt() = editDraft { it.copy(systemPrompt = com.qiqi.agent.data.Bot.DEFAULT_PROMPT) }

    fun saveBot() {
        val draft = _state.value.botDraft ?: return
        val name = draft.name.trim()
        if (name.isEmpty()) return
        val bot = draft.copy(
            name = name,
            intro = draft.intro.trim(),
            createdAt = if (draft.createdAt == 0L) System.currentTimeMillis() else draft.createdAt,
        )
        var file = botStore.upsert(bot)
        // 第一个 Bot 建好就直接用它，省一次点击
        if (file.activeId == null) file = botStore.activate(bot.id)
        popScreen { it.copy(bots = file.bots, activeBotId = file.activeId, botDraft = null) }
        // 新 Bot 还没有会话：顺手把主对话建好，不然头像它就是一个空列表
        viewModelScope.launch { ensureMainSessions() }
    }

    fun deleteBot(id: String) {
        val wasActive = _state.value.activeBotId == id
        val file = botStore.delete(id)
        com.qiqi.agent.data.BotAvatars.delete(getApplication(), id)
        com.qiqi.agent.data.BotFiles.delete(getApplication(), id)
        // 从群成员里摘掉：留着的话群里会出现一个永远不发言的空位
        val groupList = groupStore.load()
        val updatedGroups = groupList.map { group ->
            if (id in group.memberIds) group.copy(memberIds = group.memberIds - id) else group
        }
        groupStore.save(updatedGroups)
        // 这个 Bot 的详情/设置/形象等页面都指向已删的对象，会逐层自动退栈；
        // 一次更新里把它们全部摘掉，落在最近的有效页面（通常是 Bots 列表）。
        _state.update { s ->
            val kept = s.stack.filterNot { screen ->
                when (screen) {
                    is Screen.BotSettings -> screen.botId == id
                    is Screen.BotProfile -> screen.botId == id
                    is Screen.BotLook -> screen.botId == id
                    is Screen.BotMainSession -> screen.botId == id
                    is Screen.BotEvolve -> screen.botId == id
                    is Screen.BotMemory -> screen.botId == id
                    is Screen.BotSoul -> screen.botId == id
                    is Screen.BotVoice -> screen.botId == id
                    is Screen.BotTools -> screen.botId == id
                    is Screen.BotMcp -> screen.botId == id
                    is Screen.BotSkills -> screen.botId == id
                    is Screen.BotLife -> screen.botId == id
                    is Screen.BotEditor -> screen.botId == id
                    else -> false
                }
            }
            val stack = if (kept.isEmpty()) listOf<Screen>(Screen.Bots) else kept
            s.copy(
                bots = file.bots,
                activeBotId = file.activeId,
                botDraft = null,
                groups = updatedGroups,
                stack = stack,
            )
        }
        // 删掉的正是当前 Bot：退回默认人格的会话列表
        if (wasActive) viewModelScope.launch { openBotSession(file.activeId) }
    }

    fun activateBot(id: String) {
        val file = botStore.activate(id)
        _state.update { it.copy(bots = file.bots, activeBotId = file.activeId) }
        viewModelScope.launch { openBotSession(file.activeId) }
    }

    // ---------- Bot 设置 ----------

    private fun bot(id: String?): com.qiqi.agent.data.Bot? =
        id?.let { target -> _state.value.bots.firstOrNull { it.id == target } }

    fun openBotSettings(id: String) = push(Screen.BotSettings(id))

    /** 顶栏点头像：有当前 Bot 就开它的详情，群聊或没有时不开。 */
    fun openActiveBotProfile() {
        val bot = _state.value.activeBot ?: return
        // 换了 Bot 就从第一个页签开始，别把上一个 Bot 停在的页签带过来
        _state.update {
            if (it.botProfilePaneOwner == bot.id) it
            else it.copy(botProfilePane = 0, botProfilePaneOwner = bot.id)
        }
        push(Screen.BotProfile(bot.id))
    }

    fun openBotLook(id: String) {
        // 换了 Bot 就清空草稿，否则 A 写的形象描述会出现在 B 的输入框里
        _state.update {
            if (it.botLookOwner == id) it
            else it.copy(botLookPrompt = "", botLookStyle = "", botLookCustomStyle = "", botLookOwner = id)
        }
        push(Screen.BotLook(id))
    }

    fun setBotProfilePane(pane: Int) = _state.update { it.copy(botProfilePane = pane) }

    fun setBotLookPrompt(text: String) = _state.update { it.copy(botLookPrompt = text) }

    fun setBotLookStyle(style: String) = _state.update { it.copy(botLookStyle = style) }

    fun setBotLookCustomStyle(style: String) = _state.update { it.copy(botLookCustomStyle = style) }

    fun setBackupTab(tab: Int) = _state.update { it.copy(backupTab = tab) }

    fun setMcpTab(tab: Int) = _state.update { it.copy(mcpTab = tab) }

    fun setProviderEditTab(tab: Int) = _state.update { it.copy(providerEditTab = tab) }

    fun setProviderModelTab(tab: Int) = _state.update { it.copy(providerModelTab = tab) }

    fun setProviderModelListPosition(index: Int, offset: Int) = _state.update {
        val firstVisibleIndex = index.coerceAtLeast(0)
        val firstVisibleOffset = offset.coerceAtLeast(0)
        if (it.providerModelListIndex == firstVisibleIndex && it.providerModelListOffset == firstVisibleOffset) it
        else it.copy(providerModelListIndex = firstVisibleIndex, providerModelListOffset = firstVisibleOffset)
    }

    fun setProviderModelQuery(query: String) = _state.update { it.copy(providerModelQuery = query) }

    fun setImDrafts(token: String, secret: String) =
        _state.update { it.copy(imTokenDraft = token, imSecretDraft = secret) }

    fun setCloudDrafts(email: String, password: String, code: String) =
        _state.update { it.copy(cloudEmailDraft = email, cloudPasswordDraft = password, cloudCodeDraft = code) }

    fun setSkillPasteDraft(text: String) = _state.update { it.copy(skillPasteDraft = text) }

    fun setSkillPasteOpen(open: Boolean) = _state.update { it.copy(skillPasteOpen = open) }

    fun setSkillGithubDraft(url: String) = _state.update { it.copy(skillGithubDraft = url) }

    fun setSkillGithubOpen(open: Boolean) = _state.update { it.copy(skillGithubOpen = open) }

    fun setMemoryAddText(text: String) = _state.update { it.copy(memoryAddText = text) }

    fun setMemoryEditText(text: String) = _state.update { it.copy(memoryEditText = text) }

    fun setTaskEditorDraft(draft: TaskEditorDraft?) = _state.update { it.copy(taskEditorDraft = draft) }

    fun setBrowserUrlDraft(url: String) = _state.update { it.copy(browserUrlDraft = url) }

    fun setEnvDrafts(key: String, value: String) =
        _state.update { it.copy(envKeyDraft = key, envValueDraft = value) }

    /** 聊天列表滚动位置：页面重建时靠它回到原处。 */
    fun saveChatScroll(sessionId: String?, index: Int, offset: Int) {
        _state.update {
            if (it.chatScrollSessionId != sessionId) it
            else it.copy(chatScrollIndex = index, chatScrollOffset = offset)
        }
    }

    /** 进聊天页前先认下当前会话，让滚动位置归属于它。 */
    fun adoptChatScrollSession(sessionId: String?) = _state.update {
        if (it.chatScrollSessionId == sessionId) it
        else it.copy(chatScrollIndex = 0, chatScrollOffset = 0, chatScrollSessionId = sessionId)
    }

    /** 记下某一轮过程是展开还是收起：聊天页被重建后靠它保持原样。 */
    fun toggleTurnCollapsed(turnKey: String, collapsed: Boolean) = _state.update {
        it.copy(collapsedTurns = it.collapsedTurns + (turnKey to collapsed))
    }

    private var faceAfterglowJob: Job? = null

    /** 一轮结束后先笑/惊一下，几秒后自己回到待命。 */
    private fun afterglow(failed: Boolean) {
        val mood = if (failed) FaceMood.ERROR else FaceMood.HAPPY
        faceAfterglowJob?.cancel()
        _state.update { it.copy(faceAfterglow = mood) }
        faceAfterglowJob = viewModelScope.launch {
            delay(if (failed) 4_000L else 3_000L)
            _state.update { current ->
                if (current.faceAfterglow == mood) current.copy(faceAfterglow = null) else current
            }
        }
    }

    // ---------- 形象工作室 ----------

    private fun faceEndpoint(): Pair<ProviderProfile, String>? {
        val choices = FaceImageGen.imageModels(_state.value.providers.profiles)
        val saved = choices.firstOrNull {
            it.providerId == _state.value.faceProviderId && it.model == _state.value.faceModel
        }
        val active = choices.firstOrNull {
            it.providerId == _state.value.effectiveProvider?.id
        }
        return (saved ?: active ?: choices.firstOrNull())?.let { choice ->
            val provider = _state.value.providers.profiles.firstOrNull { it.id == choice.providerId }
            provider?.let { it to choice.model }
        }
    }

    fun selectFaceModel(option: FaceModelOption?) {
        val context = getApplication<android.app.Application>()
        if (option == null) {
            FaceImageGen.clearSelection(context)
            _state.update { it.copy(faceProviderId = null, faceModel = null) }
            return
        }
        val valid = FaceImageGen.imageModels(_state.value.providers.profiles).any {
            it.providerId == option.providerId && it.model == option.model
        }
        if (!valid) return
        FaceImageGen.saveSelection(context, option.providerId, option.model)
        _state.update { it.copy(faceProviderId = option.providerId, faceModel = option.model) }
    }

    fun dismissFaceMessage() = _state.update { it.copy(faceMessage = null) }

    fun pickFaceClip(botId: String, mood: FaceMood? = null) {
        _state.update { it.copy(faceClipPicking = true, faceClipBotId = botId, faceClipMood = mood) }
    }

    fun cancelFaceClipPicking() {
        _state.update { it.copy(faceClipPicking = false) }
    }

    fun acceptFaceClip(uri: android.net.Uri) {
        val snapshot = _state.value
        val botId = snapshot.faceClipBotId ?: return
        val mood = snapshot.faceClipMood?.toBotMood()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                com.qiqi.agent.data.BotFaces.stageClip(getApplication(), botId, mood, uri)
            }
            when (result) {
                is com.qiqi.agent.data.BotFaces.ClipResult.Ready -> {
                    snapshot.faceClipStage?.let(com.qiqi.agent.data.BotFaces::discardClip)
                    _state.update { it.copy(faceClipPicking = false, faceClipStage = result.stage, faceClipMessage = null) }
                }

                is com.qiqi.agent.data.BotFaces.ClipResult.Rejected -> {
                    val text = when (result.reason) {
                        com.qiqi.agent.data.BotFaces.ClipError.FORMAT -> "请选 MP4 或 MOV 容器、H.264 编码的视频"
                        com.qiqi.agent.data.BotFaces.ClipError.TOO_LONG -> "视频最长 15 秒"
                        com.qiqi.agent.data.BotFaces.ClipError.TOO_LARGE -> "视频最大 30 MB"
                    }
                    _state.update { it.copy(faceClipPicking = false, faceClipMessage = text) }
                }
            }
        }
    }

    fun confirmFaceClip() {
        val state = _state.value
        val stage = state.faceClipStage ?: return
        val botId = state.faceClipBotId ?: return
        val context = getApplication<android.app.Application>()
        viewModelScope.launch {
            withContext(Dispatchers.IO) { com.qiqi.agent.data.BotFaces.adoptClip(context, botId, stage) }
            _state.update { it.copy(faceClipStage = null, faceClipMessage = null) }
            updateBot(botId) { it.copy(faceUpdatedAt = System.currentTimeMillis()) }
        }
    }

    fun discardFaceClip() {
        val stage = _state.value.faceClipStage
        if (stage != null) com.qiqi.agent.data.BotFaces.discardClip(stage)
        _state.update { it.copy(faceClipStage = null) }
    }

    fun exportFaceGallery(botId: String) {
        val target = bot(botId) ?: return
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) {
            _state.update { it.copy(faceMessage = "相册批量保存需要 Android 10 或更新版本") }
            return
        }
        _state.update { it.copy(faceMessage = "正在保存形象素材到相册…") }
        viewModelScope.launch {
            val result = runCatching {
                com.qiqi.agent.data.BotFaces.exportToGallery(
                    getApplication(), botId, target.name.ifBlank { "Bot" },
                )
            }
            result.onSuccess { exported ->
                _state.update {
                    it.copy(faceMessage = if (exported.pictures + exported.videos == 0) {
                        "还没有可保存的形象素材"
                    } else {
                        "已保存 ${exported.pictures} 张图片、${exported.videos} 段视频到 Pictures/七七/形象 与 Movies/七七/形象"
                    })
                }
            }.onFailure { error ->
                _state.update { it.copy(faceMessage = "保存到相册失败：${error.message ?: "写入失败"}") }
            }
        }
    }

    private var faceMotionJob: Job? = null

    fun generateFaceMotions(botId: String) {
        if (_state.value.faceMotionBusy) return
        val roles = _state.value.roles
        val providerId = roles.videoProviderId
        val model = roles.videoModel
        val provider = _state.value.providers.profiles.firstOrNull { it.id == providerId }
        if (provider == null || model.isNullOrBlank()) {
            _state.update { it.copy(faceMessage = "先在模型角色里选择视频模型") }
            return
        }
        val modelProfile = provider.modelProfiles.firstOrNull { it.name == model }
        if (!FaceMotionGen.supports(provider) || modelProfile?.supportsImageToVideo != true) {
            _state.update { it.copy(faceMessage = "形象动作视频仅支持已识别的百炼 DashScope Wan I2V 模型，请重新选择视频模型") }
            return
        }
        val context = getApplication<android.app.Application>()
        _state.update { it.copy(faceMessage = null, faceMotionBusy = true, faceMotionProgress = "准备首帧…") }
        var succeeded = 0
        val failed = mutableListOf<String>()
        var cancelled = false
        faceMotionJob = viewModelScope.launch {
            try {
                for (mood in com.qiqi.agent.data.BotMood.entries) {
                    _state.update { it.copy(faceMotionProgress = "正在生成${mood.label}动作（${succeeded + failed.size + 1}/5）…") }
                    val frame = withContext(Dispatchers.IO) {
                        com.qiqi.agent.data.BotFaces.loadMood(context, botId, mood)
                            ?: com.qiqi.agent.data.BotFaces.loadIdle(context, botId)
                    }
                    if (frame == null) {
                        failed += mood.label
                        continue
                    }
                    val result = runCatching {
                        FaceMotionGen.imageToVideo(provider, model, frame, faceMotionPrompt(mood)) { progress ->
                            val text = when (progress) {
                                FaceMotionGen.Progress.Uploading -> "正在上传${mood.label}首帧…"
                                FaceMotionGen.Progress.Submitted -> "${mood.label}视频任务已提交…"
                                is FaceMotionGen.Progress.Running -> "正在生成${mood.label}动作… ${progress.elapsedSeconds} 秒"
                                FaceMotionGen.Progress.Downloading -> "正在下载${mood.label}视频…"
                            }
                            _state.update { it.copy(faceMotionProgress = text) }
                        }
                    }.onFailure { error -> if (error is kotlinx.coroutines.CancellationException) throw error }
                    result.onSuccess { bytes ->
                        withContext(Dispatchers.IO) {
                            com.qiqi.agent.data.BotFaces.saveMotionClip(context, botId, mood, bytes)
                        }
                        updateBot(botId) { it.copy(faceUpdatedAt = System.currentTimeMillis()) }
                        succeeded++
                    }.onFailure { error ->
                        failed += mood.label
                        _state.update { it.copy(faceMessage = "${mood.label}视频：${error.message ?: "生成失败"}") }
                    }
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                cancelled = true
            } finally {
                faceMotionJob = null
                _state.update {
                    it.copy(
                        faceMotionBusy = false,
                        faceMotionProgress = null,
                        faceMessage = when {
                            cancelled -> "已停止生成动作视频"
                            failed.isEmpty() -> "已生成 $succeeded 段动作视频"
                            else -> "完成 $succeeded 段；失败：${failed.joinToString("、")}"
                        },
                    )
                }
            }
        }
    }

    fun cancelFaceMotions() {
        faceMotionJob?.cancel()
    }

    private fun faceMotionPrompt(mood: com.qiqi.agent.data.BotMood): String {
        val action = when (mood) {
            com.qiqi.agent.data.BotMood.IDLE -> "The character stays in place and gently shakes its head left and right while its round body sways slightly, calm and friendly, like a mascot idle animation."
            com.qiqi.agent.data.BotMood.WORKING -> "The character wears headphones and types on the small laptop, nodding slightly, focused and content."
            com.qiqi.agent.data.BotMood.WAITING -> "The character holds a small glowing crystal ball and slowly turns it, peeking into it with curiosity."
            com.qiqi.agent.data.BotMood.HAPPY -> "The character plays happily with a small golden five-pointed star, bouncing gently with joy."
            com.qiqi.agent.data.BotMood.ERROR -> "The character looks flustered with a small sweat drop, then takes a breath and settles."
        }
        return "${action} Plain white background, static camera, no zoom, no cuts, soft even studio lighting, " +
            "the exact same character and art style as the reference image throughout, nothing else appears, " +
            "and the motion loops naturally with the character back in its starting pose at the end."
    }

    fun clearFaceClip(botId: String, mood: FaceMood? = null) {
        val target = mood?.toBotMood()
        com.qiqi.agent.data.BotFaces.clearClip(getApplication(), botId, target)
        updateBot(botId) { it.copy(faceUpdatedAt = System.currentTimeMillis()) }
    }

    /** 按描述画四张候选图。已经画着时不重入。 */
    fun drawFaceCandidates(botId: String) {
        if (_state.value.faceDrawing) return
        val description = _state.value.botLookPrompt.trim()
        if (description.isEmpty()) {
            _state.update { it.copy(faceMessage = "先描述一下想要什么形象") }
            return
        }
        val (provider, model) = faceEndpoint() ?: run {
            _state.update { it.copy(faceMessage = "还没有能画图的模型，先在供应商里配一个图像模型") }
            return
        }
        val styleLabel = _state.value.botLookStyle
        val style = FaceStyle.byLabel(styleLabel)
        val custom = _state.value.botLookCustomStyle.trim()
        val stylePhrase = when {
            styleLabel == CUSTOM_FACE_STYLE -> custom
            style != null -> style.phrase
            else -> ""
        }
        // 不指定风格时让模型自己判断（中性措辞）；自定义风格也用中性措辞
        val chibi: Boolean? = when {
            styleLabel == CUSTOM_FACE_STYLE -> null
            style != null -> style.chibi
            else -> null
        }
        _state.update {
            it.copy(
                faceDrawing = true,
                faceMessage = null,
                faceSlots = List(4) { FaceSlot.Loading },
            )
        }
        viewModelScope.launch {
            val context = getApplication<android.app.Application>()
            try {
                for (index in 0 until 4) {
                    val prompt = faceCandidatePrompt(description, stylePhrase, index, chibi)
                    val result = runCatching {
                        FaceImageGen.generate(provider, model, prompt)
                    }
                    result.onSuccess { bitmap ->
                        withContext(Dispatchers.IO) {
                            com.qiqi.agent.data.BotFaces.saveCandidate(context, botId, index, bitmap)
                        }
                        val shown = bitmap.asImageBitmap()
                        _state.update { s ->
                            s.copy(
                                faceSlots = s.faceSlots.toMutableList().also { it[index] = FaceSlot.Ready(shown) },
                            )
                        }
                    }.onFailure { error ->
                        _state.update { s ->
                            s.copy(
                                faceSlots = s.faceSlots.toMutableList().also {
                                    it[index] = FaceSlot.Failed(error.message ?: "画不出来")
                                },
                            )
                        }
                    }
                }
            } finally {
                _state.update { it.copy(faceDrawing = false) }
            }
        }
    }

    /** 选定第几张：它成为待命图，接着在后台把其他四个状态摆出来。 */
    fun adoptFaceCandidate(botId: String, index: Int) {
        val context = getApplication<android.app.Application>()
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                com.qiqi.agent.data.BotFaces.adoptCandidate(context, botId, index)
            }
            if (!ok) {
                _state.update { it.copy(faceMessage = "这张图读不出来，再选一张") }
                return@launch
            }
            updateBot(botId) { it.copy(faceUpdatedAt = System.currentTimeMillis()) }
            drawFaceMoods(botId)
        }
    }

    /** 以已选的待命图为参考，把干活中 / 等你回复 / 搞定 / 出问题都画出来。 */
    fun drawFaceMoods(botId: String) {
        val (provider, model) = faceEndpoint() ?: return
        val context = getApplication<android.app.Application>()
        viewModelScope.launch {
            val base = withContext(Dispatchers.IO) {
                com.qiqi.agent.data.BotFaces.loadIdle(context, botId)
            } ?: return@launch
            val moods = listOf(FaceMood.WORKING, FaceMood.WAITING, FaceMood.HAPPY, FaceMood.ERROR)
            _state.update { it.copy(faceMoodDone = 0, faceMoodTotal = moods.size) }
            var done = 0
            for (mood in moods) {
                val result = runCatching {
                    FaceImageGen.edit(provider, model, base, faceMoodPrompt(mood))
                }
                result.onSuccess { bitmap ->
                    val target = mood.toBotMood()
                    withContext(Dispatchers.IO) {
                        com.qiqi.agent.data.BotFaces.saveMood(context, botId, target, bitmap)
                    }
                    updateBot(botId) { it.copy(faceUpdatedAt = System.currentTimeMillis()) }
                }
                done++
                _state.update { it.copy(faceMoodDone = done) }
            }
            _state.update { it.copy(faceMoodDone = 0, faceMoodTotal = 0) }
        }
    }

    /** 回到 emoji 头像，把画出来的形象与候选图都清掉。 */
    fun resetFace(botId: String) {
        val context = getApplication<android.app.Application>()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                com.qiqi.agent.data.BotFaces.reset(context, botId)
            }
            _state.update { it.copy(faceSlots = List(4) { FaceSlot.Empty }) }
            updateBot(botId) { it.copy(faceUpdatedAt = System.currentTimeMillis()) }
        }
    }

    /** 详情页里改名：开已有的 Bot 编辑页，保存后回到详情。 */
    fun openBotRename(id: String) = openBotEditor(id)

    fun openBotProfileTasks(id: String) {
        openTasks()
    }

    fun openBotEvolve(id: String) {
        // 进化页要同时展示两份文档的现状，打开时现读，不拿缓存的旧值
        val soul = com.qiqi.agent.persona.SoulStore(
            com.qiqi.agent.data.BotFiles.soul(getApplication(), id)
        ).load()
        val memoryChars = runCatching {
            com.qiqi.agent.data.BotFiles.memory(getApplication(), id)
                .takeIf { it.exists() }?.readText()?.length
        }.getOrNull() ?: 0
        _state.update {
            it.copy(botSoul = soul, botEvolveMemoryChars = memoryChars, botEvolveMessage = null)
        }
        push(Screen.BotEvolve(id))
    }

    fun openBotVoice(id: String) = push(Screen.BotVoice(id))

    fun openBotTools(id: String) = push(Screen.BotTools(id))

    fun openBotMcp(id: String) = push(Screen.BotMcp(id))

    fun openBotSkills(id: String) = push(Screen.BotSkills(id))

    fun openBotMemory(id: String) {
        val content = runCatching {
            com.qiqi.agent.data.BotFiles.memory(getApplication(), id)
                .takeIf { it.exists() }?.readText()
        }.getOrNull().orEmpty()
        _state.update { it.copy(botMemoryContent = content) }
        push(Screen.BotMemory(id))
    }

    fun openBotSoul(id: String) {
        val soul = com.qiqi.agent.persona.SoulStore(
            com.qiqi.agent.data.BotFiles.soul(getApplication(), id)
        ).load()
        _state.update { it.copy(botSoul = soul) }
        push(Screen.BotSoul(id))
    }

    /** 改 Bot 的某项设置并落盘；改完留在原页面。 */
    private fun updateBot(id: String, transform: (com.qiqi.agent.data.Bot) -> com.qiqi.agent.data.Bot) {
        val current = bot(id) ?: return
        val file = botStore.upsert(transform(current))
        _state.update { it.copy(bots = file.bots) }
    }

    fun setBotEvolveEnabled(id: String, enabled: Boolean) =
        updateBot(id) { it.copy(evolveEnabled = enabled) }

    fun setBotEvolveEvery(id: String, value: Int) =
        updateBot(id) { it.copy(evolveEvery = com.qiqi.agent.data.BotEvolve.clampEvery(value)) }

    fun setBotEvolveHours(id: String, value: Int) =
        updateBot(id) { it.copy(evolveHours = com.qiqi.agent.data.BotEvolve.clampHours(value)) }

    fun setBotMemoryEnabled(id: String, enabled: Boolean) =
        updateBot(id) { it.copy(memoryEnabled = enabled) }

    fun setBotProactive(id: String, enabled: Boolean) =
        updateBot(id) { it.copy(proactiveEnabled = enabled) }

    // ---------- 生命 / 病娇 / 桌宠 ----------

    /** 生命的开关改动后都要让常驻服务重新对一次表。 */
    private fun syncLife() = runCatching {
        com.qiqi.agent.life.LifeService.sync(getApplication())
    }

    fun setBotLifeEnabled(id: String, enabled: Boolean) {
        updateBot(id) { it.copy(lifeEnabled = enabled) }
        syncLife()
    }

    fun setBotProactiveSend(id: String, enabled: Boolean) {
        updateBot(id) { it.copy(proactiveEnabled = enabled) }
        syncLife()
    }

    fun setBotProactiveBackground(id: String, enabled: Boolean) {
        updateBot(id) { it.copy(proactiveBackground = enabled) }
        syncLife()
    }

    fun setBotProactiveMinutes(id: String, value: Int) =
        updateBot(id) {
            it.copy(proactiveMinutes = com.qiqi.agent.data.ProactivePlan.clampMinutes(value))
        }

    fun setBotProactivePerDay(id: String, value: Int) =
        updateBot(id) {
            it.copy(proactivePerDay = com.qiqi.agent.data.ProactivePlan.clampPerDay(value))
        }

    fun setBotProactiveAllDay(id: String, enabled: Boolean) =
        updateBot(id) { it.copy(proactiveAllDay = enabled) }

    fun setBotProactiveTimeAware(id: String, enabled: Boolean) =
        updateBot(id) { it.copy(proactiveTimeAware = enabled) }

    fun setBotYandere(id: String, enabled: Boolean) {
        updateBot(id) { it.copy(yandereEnabled = enabled) }
        // 开了却没有使用情况权限：直接跳到系统设置，不让用户找
        if (enabled && !com.qiqi.agent.device.UsageAccess.canRead(getApplication())) {
            com.qiqi.agent.device.UsageAccess.openSettings(getApplication())
        }
    }

    fun setBotPetFaceMode(id: String, mode: com.qiqi.agent.data.PetFaceMode) {
        updateBot(id) { it.copy(petFaceMode = mode) }
        if (_state.value.activeBotId == id && _state.value.general.desktopPet) {
            runCatching { com.qiqi.agent.life.PetService.start(getApplication(), id) }
        }
    }

    fun setBotPet(id: String, enabled: Boolean) {
        updateBot(id) { it.copy(petEnabled = enabled) }
        if (!enabled) {
            runCatching { com.qiqi.agent.life.PetService.stop(getApplication()) }
            return
        }
        // 桌宠只依赖悬浮窗权限，不再要求无障碍服务
        val app = getApplication<Application>()
        if (!android.provider.Settings.canDrawOverlays(app)) {
            openOverlaySettings()
            return
        }
        runCatching { com.qiqi.agent.life.PetService.start(app, id) }
    }

    /** 切换当前 Bot 后对齐桌宠（桌宠跟着当前 Bot）。 */
    private fun syncPetForActiveBot() = syncPetService()

    fun openBotLife(id: String) = push(Screen.BotLife(id))

    fun setBotTool(id: String, toolId: String, enabled: Boolean) = updateBot(id) {
        it.copy(tools = it.tools + (toolId to enabled))
    }

    fun setBotUseGlobalMcp(id: String, enabled: Boolean) =
        updateBot(id) { it.copy(useGlobalMcp = enabled) }

    fun setBotUseGlobalSkills(id: String, enabled: Boolean) =
        updateBot(id) { it.copy(useGlobalSkills = enabled) }

    fun setBotVoiceEnabled(id: String, enabled: Boolean) =
        updateBot(id) { it.copy(voiceEnabled = enabled) }

    fun setBotVoice(id: String, voiceId: String?) = updateBot(id) { it.copy(voiceId = voiceId) }

    fun saveBotMemory(id: String, text: String) {
        runCatching {
            com.qiqi.agent.data.BotFiles.memory(getApplication(), id).writeText(text)
        }
        _state.update { it.copy(botMemoryContent = text) }
    }

    fun saveBotSoul(id: String, soul: com.qiqi.agent.persona.Soul) {
        com.qiqi.agent.persona.SoulStore(
            com.qiqi.agent.data.BotFiles.soul(getApplication(), id)
        ).save(soul)
        _state.update { it.copy(botSoul = soul) }
    }

    /** 分享 Bot：导出成一段 JSON，头像图片是本地路径，不跟着走。 */
    fun shareBot(id: String) {
        val target = bot(id) ?: return
        val app = getApplication<Application>()
        val text = runCatching {
            kotlinx.serialization.json.Json { prettyPrint = true; encodeDefaults = true }
                .encodeToString(
                    com.qiqi.agent.data.Bot.serializer(),
                    target.copy(avatarImage = null),
                )
        }.getOrNull() ?: return
        val file = File(app.cacheDir, "bot-${target.id}.json")
        runCatching { file.writeText(text) }
        shareFile(file, "application/json", "分享 Bot")
    }

    /** 进化页的「立即进行一次进化」。 */
    fun evolveBotNow(id: String) {
        if (_state.value.botEvolving) return
        viewModelScope.launch { evolveBot(id) }
    }

    /**
     * 从这只 Bot 自己的会话里提炼 Soul 与记忆，并把轮数清零。
     *
     * 两份文档分开提炼：人格只看「怎么说话」，记忆只看「事实」，混在一起会互相
     * 污染。任一份失败不影响另一份——进化是后台轻活，不该因为一次模型报错全部作废。
     * 用快速模型：不占主对话的额度。
     */
    private suspend fun evolveBot(id: String) {
        val bot = bot(id) ?: return
        val (provider, model) = fastModel() ?: run {
            _state.update { it.copy(botEvolveMessage = "先配一个可用的模型") }
            return
        }
        _state.update { it.copy(botEvolving = true, botEvolveMessage = null) }

        val app = getApplication<Application>()
        val soulStore = com.qiqi.agent.persona.SoulStore(com.qiqi.agent.data.BotFiles.soul(app, id))
        val memoryStore = if (bot.memoryEnabled) {
            MemoryStore(com.qiqi.agent.data.BotFiles.memory(app, id))
        } else {
            null
        }
        val current = soulStore.load()
        val transcript = withContext(Dispatchers.IO) { botTranscript(id) }.take(6000)
        if (transcript.isBlank()) {
            _state.update { it.copy(botEvolving = false, botEvolveMessage = "还没有足够的对话") }
            return
        }

        val result = withContext(Dispatchers.IO) {
            val failures = mutableListOf<String>()

            val soul = runCatching { distillFrom(provider, model, transcript, current, turns = 0) }
                .onSuccess { runCatching { soulStore.save(it) } }
                .onFailure { failures += "人格：${it.message}" }
                .getOrNull()

            val memoryDoc = if (memoryStore == null) {
                null
            } else {
                runCatching { distillMemoryFrom(provider, model, transcript, memoryStore) }
                    .onFailure { failures += "记忆：${it.message}" }
                    .getOrNull()
            }
            Triple(soul, memoryDoc, failures)
        }
        val (soul, memoryDoc, failures) = result

        if (soul != null || memoryDoc != null) {
            val latest = bot(id)
            if (latest != null) {
                val file = botStore.upsert(
                    latest.copy(repliesSinceEvolve = 0, lastEvolveAt = System.currentTimeMillis())
                )
                _state.update { it.copy(bots = file.bots) }
            }
        }
        _state.update {
            it.copy(
                botSoul = soul ?: it.botSoul,
                botEvolveMemoryChars = memoryDoc?.length ?: it.botEvolveMemoryChars,
                botEvolving = false,
                botEvolveMessage = evolveSummary(soul != null, memoryDoc != null, failures),
            )
        }
    }

    private fun evolveSummary(soulDone: Boolean, memoryDone: Boolean, failures: List<String>): String {
        val parts = buildList {
            if (soulDone) add("人格已更新")
            if (memoryDone) add("记忆已更新")
            addAll(failures)
        }
        return parts.joinToString("；").ifBlank { "这次没有可沉淀的内容" }
    }

    /**
     * 提炼记忆并写回 Bot 自己的 MEMORY.md。
     *
     * 写入走 MemoryStore 的 revision 校验：用户在进化期间可能正在手改这份文件，
     * 直接覆盖会把他的改动抹掉。拿到新文档内容用于回显。
     */
    private suspend fun distillMemoryFrom(
        provider: ProviderProfile,
        model: String,
        transcript: String,
        store: MemoryStore,
    ): String {
        val snapshot = store.read()
        val client = ModelClientFactory.create(provider, model)
        val response = client.complete(
            messages = listOf(
                Message.User(com.qiqi.agent.persona.Evolution.memoryPrompt(transcript, snapshot.content))
            ),
            tools = emptyList(),
            params = ModelClientFactory.paramsFor(provider, model),
            sink = null,
        )
        val text = response.parts.filterIsInstance<ContentPart.Text>().joinToString("") { it.text }
        val bullets = com.qiqi.agent.persona.Evolution.parseMemoryBullets(text)
        if (bullets.isEmpty()) return snapshot.content
        val merged = com.qiqi.agent.persona.Evolution.mergeMemory(snapshot.content, bullets)
        store.write(merged, snapshot.revision).getOrThrow()
        return merged
    }

    /** 某个 Bot 所有会话里最近的对话文本，按时间从旧到新。 */
    private suspend fun botTranscript(id: String): String {
        val lines = mutableListOf<String>()
        // listSessions() 是索引，不带 messages；正文要逐个 load 才有
        val mine = sessionStore.listSessions()
            .filter { it.botId == id }
            .reversed()
            .mapNotNull { sessionStore.load(it.id) }
        for (session in mine) {
            for (message in session.messages) {
                if (message.role != "user" && message.role != "assistant") continue
                val text = message.parts.mapNotNull { it.text }.joinToString("").trim()
                if (text.isBlank()) continue
                lines += (if (message.role == "user") "用户：" else "七七：") + text
            }
        }
        return lines.takeLast(40).joinToString("\n")
    }

    /**
     * 本轮对话的模型：Bot 指定了且仍可用就用它，否则退回聊天模型。
     *
     * Bot 的人格不受模型回退影响——模型没了，人格还在。
     */
    /** 当前模型的上下文窗口；模型没填就按常见值算。 */
    private fun contextWindow(): Int {
        val target = chatTarget() ?: return ContextUsage.DEFAULT_CONTEXT_WINDOW
        val (provider, model, _) = target
        return provider.modelProfiles
            .firstOrNull { it.name == model }
            ?.contextWindow
            ?.takeIf { it > 0 }
            ?: ContextUsage.DEFAULT_CONTEXT_WINDOW
    }

    /** Bot 关掉记忆时返回 null，记忆段与记忆工具一起消失。 */
    private fun botMemory(bot: com.qiqi.agent.data.Bot?): com.qiqi.agent.memory.MemoryStore? = when {
        bot == null -> memoryStore
        bot.memoryEnabled -> com.qiqi.agent.memory.MemoryStore(
            com.qiqi.agent.data.BotFiles.memory(getApplication(), bot.id),
        )
        else -> null
    }

    private fun botSoul(bot: com.qiqi.agent.data.Bot?): com.qiqi.agent.persona.Soul =
        if (bot == null) {
            soulStore.load()
        } else {
            com.qiqi.agent.persona.SoulStore(
                com.qiqi.agent.data.BotFiles.soul(getApplication(), bot.id),
            ).load()
        }

    /**
     * 估算一轮请求的上下文占用。
     *
     * 图片按 0 算：data URL 的长度跟实际视觉 token 毫无关系，拿它估只会把数字带偏。
     */
    private fun buildContextUsage(
        toolTokens: Int,
        state: ChatUiState = _state.value,
        sourceHistory: List<Message> = history.toList(),
    ): ContextUsage {
        val bot = state.activeBot
        val memory = botMemory(bot)
        val sections = SystemPrompt.sections(
            memory = memory ?: memoryStore,
            memoryEnabled = memory != null,
            skills = skillStore,
            skillsEnabled = bot?.useGlobalSkills != false,
            capabilities = state.capabilities,
            deviceControlEnabled = state.deviceControlEnabled,
            soul = botSoul(bot),
            botPrompt = bot?.let { renderBotPrompt(it) },
            planMode = state.planMode,
            goal = state.goal,
            bubbleReplies = state.appearance.messageStyle == com.qiqi.agent.data.MessageStyle.BUBBLE,
        )
        val messages = trimHistory(
            ContextCompress.apply(sourceHistory, state.contextSummary, state.summaryUpTo),
            state.general.contextMessages,
        ).filterNot { it is Message.System }.sumOf { messageTokens(it) }
        return ContextUsage(
            segments = listOf(
                ContextSegment(ContextKind.MESSAGES, messages),
                ContextSegment(ContextKind.TOOLS, toolTokens),
                ContextSegment(ContextKind.SKILLS, estimateTokens(sections.skills)),
                ContextSegment(ContextKind.PROMPT, estimateTokens(sections.core)),
                // Soul 与记忆都是磁盘上的 markdown 文件，合成一项
                ContextSegment(
                    ContextKind.MEMORY,
                    estimateTokens(sections.soul) + estimateTokens(sections.memory),
                ),
                ContextSegment(ContextKind.BOT, estimateTokens(sections.bot.orEmpty())),
            ),
            window = contextWindow(),
        )
    }

    private fun refreshContextUsage(toolTokens: Int = _state.value.contextUsage?.toolTokens ?: 0) {
        val source = _state.value
        val sourceHistory = history.toList()
        contextUsageJob?.cancel()
        contextUsageJob = viewModelScope.launch {
            val usage = withContext(Dispatchers.IO) { buildContextUsage(toolTokens, source, sourceHistory) }
            _state.update {
                if (it.currentSessionId == source.currentSessionId && it.activeBotId == source.activeBotId &&
                    it.activeGroupId == source.activeGroupId
                ) it.copy(contextUsage = usage) else it
            }
        }
    }

    private fun messageTokens(message: Message): Int = when (message) {
        is Message.System -> estimateTokens(message.text)
        is Message.User -> message.parts.sumOf { partTokens(it) }
        is Message.Assistant ->
            message.parts.sumOf { partTokens(it) } +
                message.toolCalls.sumOf { estimateTokens(it.name) + estimateTokens(it.arguments) }
        is Message.Tool -> message.results.sumOf { estimateTokens(it.content) }
    }

    private fun partTokens(part: ContentPart): Int =
        if (part is ContentPart.Text) estimateTokens(part.text) else 0

    private fun chatTarget(): Triple<ProviderProfile, String, com.qiqi.agent.data.Bot?>? =
        targetFor(_state.value.activeBot)

    /** 群聊里要按发言人取模型，所以把原来写死 activeBot 的那段抽出来。 */
    private fun targetFor(
        bot: com.qiqi.agent.data.Bot?,
    ): Triple<ProviderProfile, String, com.qiqi.agent.data.Bot?>? {
        if (bot != null) {
            val provider = bot.providerId
                ?.let { id -> _state.value.providers.profiles.firstOrNull { it.id == id } }
            val model = bot.model
            if (provider != null && model != null && provider.isUsable &&
                provider.modelProfiles.any { it.name == model }
            ) {
                return Triple(provider, model, bot)
            }
        }
        val provider = _state.value.effectiveProvider ?: return null
        val model = _state.value.effectiveModel ?: return null
        return Triple(provider, model, bot)
    }

    /**
     * 当前可见的记忆层：优先级从高到低。
     *
     * 只带「当前对话 + 它所属的 Bot 或群 + 全局」。同一 Bot 的**其它对话**故意不在里面，
     * 想要得靠 memory_search 显式去查——否则每个会话都会被别人的上下文串味。
     */
    private fun memoryScopes(): List<com.qiqi.agent.memory.MemoryScope> {
        val state = _state.value
        val session = state.currentSession
        val conv = session?.id?.let { com.qiqi.agent.memory.MemoryScope.Conversation(it) }
        val owner = session?.groupId?.let { com.qiqi.agent.memory.MemoryScope.Group(it) }
            ?: session?.botId?.let { com.qiqi.agent.memory.MemoryScope.Bot(it) }
            ?: state.activeGroupId?.let { com.qiqi.agent.memory.MemoryScope.Group(it) }
            ?: state.activeBotId?.let { com.qiqi.agent.memory.MemoryScope.Bot(it) }
        return listOfNotNull(conv, owner, com.qiqi.agent.memory.MemoryScope.Global)
    }

    /** 新记忆默认写哪一层：群聊写群，单聊写这条对话。 */
    private fun memoryWriteScope(): com.qiqi.agent.memory.MemoryScope =
        memoryScopes().firstOrNull {
            it is com.qiqi.agent.memory.MemoryScope.Conversation ||
                it is com.qiqi.agent.memory.MemoryScope.Group
        } ?: memoryScopes().firstOrNull() ?: com.qiqi.agent.memory.MemoryScope.Global

    /** 注入块：本对话在前，所属 Bot/群在后，最后是全局。 */
    private fun engineMemoryBlock(): String {
        if (!_state.value.general.memoryEngine) return ""
        val scopes = memoryScopes()
        val sections = scopes.mapIndexed { index, scope ->
            scope to when (scope) {
                is com.qiqi.agent.memory.MemoryScope.Conversation -> "本对话"
                is com.qiqi.agent.memory.MemoryScope.Group -> "这个群"
                is com.qiqi.agent.memory.MemoryScope.Bot -> "关于用户"
                com.qiqi.agent.memory.MemoryScope.Global -> if (index == 0) "关于用户" else "通用"
            }
        }
        return memoryEngine.promptBlock(sections)
    }

    /** 群聊提示里要列的其他成员名字；单聊返回空。 */
    private fun groupMemberLabels(speakerId: String?): List<String> {
        val group = _state.value.currentGroup ?: return emptyList()
        return group.memberIds
            .filter { it != speakerId }
            .mapNotNull { id -> _state.value.bots.firstOrNull { it.id == id } }
            .map { it.name.ifBlank { "未命名" } }
    }

    /** Bot 提示词里的模板变量换成当前值。 */
    private fun renderBotPrompt(bot: com.qiqi.agent.data.Bot): String {
        val device = "Android ${android.os.Build.VERSION.RELEASE}" +
            "（SDK ${android.os.Build.VERSION.SDK_INT}），" +
            "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}，" +
            (android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "?")
        return com.qiqi.agent.data.BotPrompt.render(
            text = bot.systemPrompt,
            now = System.currentTimeMillis(),
            deviceInfo = device,
        )
    }

    /**
     * 轻活用的模型：配了快速模型且它仍然可用就用它，否则退回主对话。
     * 供应商被删、Key 被清、模型被移除时都自然退回，不需要额外清理配置。
     */
    private fun fastModel(): Pair<ProviderProfile, String>? {
        val roles = _state.value.roles
        if (roles.hasFast) {
            val provider = _state.value.providers.profiles
                .firstOrNull { it.id == roles.fastProviderId }
            val model = roles.fastModel
            if (provider != null && model != null && provider.isUsable &&
                provider.modelProfiles.any { it.name == model }
            ) {
                return provider to model
            }
        }
        val provider = _state.value.effectiveProvider ?: return null
        val model = _state.value.effectiveModel ?: return null
        return provider to model
    }

    /** 在模型选择页选中后回到对话。 */
    fun closeProviders() {
        _state.update { it.copy(draft = null) }
        back()
    }

    /** 选中某个供应商 + 模型，作为后续对话的默认。 */
    fun selectModel(providerId: String, model: String) {
        val current = _state.value.providers
        val updated = current.copy(selection = ActiveSelection(providerId, model))
        providerStore.save(updated)
        _state.update { it.copy(providers = updated) }
    }

    fun toggleProviderEnabled(id: String) {
        val current = _state.value.providers
        val updated = current.copy(
            profiles = current.profiles.map {
                if (it.id == id) it.copy(enabled = !it.enabled) else it
            }
        )
        providerStore.save(updated)
        _state.update { it.copy(providers = updated) }
    }

    fun deleteProvider(id: String) {
        val current = _state.value.providers
        val updated = current.copy(
            profiles = current.profiles.filterNot { it.id == id },
            selection = if (current.selection.providerId == id) ActiveSelection() else current.selection,
        )
        providerStore.save(updated)
        _state.update { it.copy(providers = updated) }
    }

    private var providerFetchJob: Job? = null
    private var providerTestJob: Job? = null
    private var modelDetectJob: Job? = null

    /** 打开编辑面板：传 null 表示新增。 */
    fun startEditProvider(id: String? = null) {
        providerFetchJob?.cancel()
        providerTestJob?.cancel()
        modelDetectJob?.cancel()
        val existing = id?.let { pid -> _state.value.providers.profiles.firstOrNull { it.id == pid } }
        val draft = if (existing != null) {
            ProviderDraft(
                id = existing.id,
                name = existing.name,
                protocolId = existing.protocol.id,
                baseUrl = existing.baseUrl,
                apiKey = existing.apiKey,
                extraKeys = existing.extraKeys.joinToString("\n"),
                apiPath = existing.effectiveApiPath,
                headers = existing.headers,
                modelProfiles = existing.modelProfiles,
                selectedModel = _state.value.providers.selection
                    .takeIf { it.providerId == existing.id }?.model
                    ?: existing.models.firstOrNull().orEmpty(),
                enabled = existing.enabled,
                responsesApi = existing.responsesApi,
                resendReasoning = existing.resendReasoning,
                queryBalance = existing.queryBalance,
            )
        } else {
            ProviderDraft()
        }
        _state.update {
            it.copy(
                draft = draft,
                providerBaseline = draft.configuration(),
                providerEditTab = 0,
                providerModelTab = 0,
                providerModelListIndex = 0,
                providerModelListOffset = 0,
                providerModelQuery = "",
            )
        }
    }

    fun cancelEditProvider() {
        providerFetchJob?.cancel()
        providerTestJob?.cancel()
        modelDetectJob?.cancel()
        _state.update {
            it.copy(draft = null, providerBaseline = null, modelDraft = null, modelOriginal = null,
                modelDetecting = false, modelDetectMessage = null, modelExtraBodyDraft = "")
        }
    }

    /** 打开单模型编辑，保存时与供应商配置一并落盘。 */
    fun editModel(name: String) {
        val model = _state.value.draft?.modelProfiles?.firstOrNull { it.name == name } ?: return
        modelDetectJob?.cancel()
        _state.update {
            it.copy(modelDraft = model, modelOriginal = model, modelDetectMessage = null,
                modelDetecting = false, providerModelTab = 0,
                modelExtraBodyDraft = model.extraBody.entries.joinToString("\n") { entry -> "${entry.key}=${entry.value}" })
        }
        detectModelSettings()
    }

    /** 新建一个模型并直接打开编辑。同名已存在时只打开编辑。 */
    fun addNewModel(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val draft = _state.value.draft ?: return
        val existing = draft.modelProfiles.firstOrNull { it.name == trimmed }
        if (existing != null) {
            editModel(existing.name)
            return
        }
        val metadata = draft.availableModelDetails.firstOrNull { it.id == trimmed }
            ?: com.qiqi.agent.provider.inferModelMetadata(trimmed)
        val model = metadata.profile()
        modelDetectJob?.cancel()
        _state.update {
            it.copy(modelDraft = model, modelOriginal = null, modelDetectMessage = null,
                modelDetecting = false, providerModelTab = 0, modelExtraBodyDraft = "")
        }
        if (draft.availableModelDetails.none { it.id == trimmed }) detectModelSettings()
    }

    fun updateModelDraft(model: com.qiqi.agent.provider.ModelProfile) =
        _state.update { it.copy(modelDraft = model) }

    fun setModelExtraBodyDraft(text: String) = _state.update {
        it.copy(modelExtraBodyDraft = text, modelDraft = it.modelDraft?.copy(extraBody = parseModelExtraBody(text)))
    }

    fun confirmModelEdit(model: com.qiqi.agent.provider.ModelProfile) {
        if (!isModelExtraBodyValid(_state.value.modelExtraBodyDraft)) {
            _state.update { it.copy(modelDetectMessage = "自定义请求体请按每行 key=value 填写") }
            return
        }
        if (model.name.isBlank()) {
            _state.update { it.copy(modelDetectMessage = "请填写模型名称") }
            return
        }
        val draft = _state.value.draft ?: return
        if (draft.modelProfiles.any { it.id != model.id && it.name == model.name.trim() }) {
            _state.update { it.copy(modelDetectMessage = "已经有同名模型，请修改名称") }
            return
        }
        val normalized = model.copy(name = model.name.trim())
        val updatedDraft = draft.withModel(
            normalized.copy(extraBody = parseModelExtraBody(_state.value.modelExtraBodyDraft)),
            _state.value.modelOriginal?.name,
        )
        if (persistProvider(updatedDraft, close = false)) {
            modelDetectJob?.cancel()
            _state.update {
                it.copy(modelDraft = null, modelOriginal = null, modelDetectMessage = null,
                    modelDetecting = false, modelExtraBodyDraft = "")
            }
        } else {
            _state.update { it.copy(modelDetectMessage = it.draft?.fetchMessage) }
        }
    }

    fun discardModelEdit() {
        modelDetectJob?.cancel()
        _state.update {
            it.copy(modelDraft = null, modelOriginal = null, modelDetecting = false,
                modelDetectMessage = null, modelExtraBodyDraft = "")
        }
    }

    fun detectModelSettings() {
        val snapshot = _state.value.modelDraft ?: return
        val draft = _state.value.draft ?: return
        val isNewModel = _state.value.modelOriginal == null
        if (_state.value.modelDetecting) return
        _state.update { it.copy(modelDetecting = true, modelDetectMessage = null) }
        modelDetectJob = viewModelScope.launch {
            val result = probe.fetchModels(draft.toProfile())
            val remote = result.getOrNull()?.firstOrNull { it.id == snapshot.name || it.id == snapshot.id }
            val inferred = com.qiqi.agent.provider.inferModelMetadata(snapshot.name)
            val fallback = if (isNewModel) inferred else inferred.copy(capabilities = null)
            val metadata = (remote ?: com.qiqi.agent.provider.ModelMetadata(snapshot.name)).merge(fallback)

            _state.update { current ->
                if (current.modelDraft?.id != snapshot.id || current.draft?.id != draft.id ||
                    current.draft?.baseUrl != draft.baseUrl || current.draft?.protocolId != draft.protocolId
                ) return@update current
                if (current.modelDraft != snapshot) return@update current.copy(
                    modelDetecting = false, modelDetectMessage = "表单已修改，请重新识别以免覆盖正在输入的内容",
                )
                current.copy(
                    modelDraft = metadata.applyTo(snapshot),
                    modelDetecting = false,
                    modelDetectMessage = when {
                        remote?.hasDetails == true -> "已读取接口模型信息；未返回的项目保留原值，可继续修改后保存"
                        result.isFailure && inferred.hasDetails -> "接口信息获取失败，已按模型 ID 识别已知参数；上下文和输出上限未猜测"
                        result.isFailure -> "获取模型信息失败，已保留原设置：${result.exceptionOrNull()?.message.orEmpty()}"
                        inferred.hasDetails -> "接口未提供完整参数，已按模型 ID 识别已知参数；上下文和输出上限未猜测"
                        else -> "接口未提供该模型的能力参数，已保留原设置"
                    },
                )
            }
        }
    }

    fun updateDraft(transform: (ProviderDraft) -> ProviderDraft) {
        _state.update { state ->
            val draft = state.draft ?: return@update state
            state.copy(draft = transform(draft))
        }
    }

    /** 获取模型列表。 */
    fun fetchModels() {
        val draft = _state.value.draft ?: return
        if (draft.fetching) return
        if (draft.baseUrl.isBlank()) {
            updateDraft { it.copy(fetchMessage = "请先填写接口地址", fetchOk = false) }
            return
        }
        updateDraft { it.copy(fetching = true, fetchMessage = null, testMessage = null) }

        providerFetchJob = viewModelScope.launch {
            val probeProfile = draft.toProfile()
            val result = probe.fetchModels(probeProfile)
            result.fold(
                onSuccess = { models ->
                    updateDraft {
                        it.copy(
                            fetching = false,
                            availableModels = models.map { model -> model.id },
                            availableModelDetails = models,
                            availableOpen = true,
                            fetchMessage = "获取到 ${models.size} 个模型",
                            fetchOk = true,
                        )
                    }
                },
                onFailure = { error ->
                    updateDraft {
                        it.copy(
                            fetching = false,
                            fetchMessage = error.message ?: "获取失败",
                            fetchOk = false,
                        )
                    }
                },
            )
        }
    }

    /** 测试连接：真的发一次最小对话。 */
    fun testConnection() {
        val draft = _state.value.draft ?: return
        if (draft.testing) return
        if (draft.apiKey.isBlank()) {
            updateDraft { it.copy(testMessage = "请先填写 API Key", testOk = false) }
            return
        }
        val model = draft.selectedModel.ifBlank { draft.modelProfiles.firstOrNull()?.name.orEmpty() }
        if (model.isBlank()) {
            updateDraft { it.copy(testMessage = "请先获取模型或手动填写模型名", testOk = false) }
            return
        }
        updateDraft { it.copy(testing = true, testMessage = null) }

        providerTestJob = viewModelScope.launch {
            when (val result = probe.testConnection(draft.toProfile(), model)) {
                is ProbeResult.Success -> updateDraft {
                    it.copy(testing = false, testMessage = result.detail, testOk = true)
                }

                is ProbeResult.Failure -> updateDraft {
                    it.copy(testing = false, testMessage = result.message, testOk = false)
                }
            }
        }
    }

    fun saveProvider() {
        val draft = _state.value.draft ?: return
        persistProvider(draft, close = false)
    }

    fun saveProviderAndClose() {
        val draft = _state.value.draft ?: return
        persistProvider(draft, close = true)
    }

    private fun persistProvider(draft: ProviderDraft, close: Boolean): Boolean {
        if (draft.name.isBlank()) {
            updateDraft { it.copy(fetchMessage = "请填写供应商名称", fetchOk = false) }
            return false
        }
        if (draft.baseUrl.isBlank()) {
            updateDraft { it.copy(fetchMessage = "请填写接口地址", fetchOk = false) }
            return false
        }

        val profile = draft.toProfile()
        val current = _state.value.providers
        val existingIndex = current.profiles.indexOfFirst { it.id == profile.id }
        val profiles = current.profiles.toMutableList().apply {
            if (existingIndex >= 0) this[existingIndex] = profile else add(profile)
        }
        val selection = current.selection.takeIf { it.providerId != null && profiles.any { p -> p.id == it.providerId && p.isUsable } }
            ?: ActiveSelection(profile.id, profile.models.firstOrNull())
        // 草稿里点过「设为默认」时以草稿为准，否则保留原有的全局选择
        val picked = draft.selectedModel.takeIf { name -> profile.modelProfiles.any { it.name == name } }
        val finalSelection = if (selection.providerId == profile.id && picked != null) {
            selection.copy(model = picked)
        } else {
            selection
        }

        val updated = ProviderCatalogState(profiles = profiles, selection = finalSelection)
        val result = runCatching { providerStore.save(updated) }
        if (result.isFailure) {
            updateDraft { it.copy(fetchMessage = "保存失败：" + result.exceptionOrNull()?.message.orEmpty(), fetchOk = false) }
            return false
        }
        val savedDraft = draft.copy(id = profile.id, fetchMessage = "已保存", fetchOk = true)
        if (close) {
            providerFetchJob?.cancel()
            providerTestJob?.cancel()
            modelDetectJob?.cancel()
        }
        _state.update {
            it.copy(
                providers = updated,
                draft = if (close) null else savedDraft,
                providerBaseline = if (close) null else savedDraft.configuration(),
                providerModelListIndex = if (close) 0 else it.providerModelListIndex,
                providerModelListOffset = if (close) 0 else it.providerModelListOffset,
                providerModelQuery = if (close) "" else it.providerModelQuery,
                toast = "已保存",
            )
        }
        return true
    }

    private fun ProviderDraft.toProfile(): ProviderProfile = ProviderProfile(
        id = id ?: UUID.randomUUID().toString(),
        name = name.trim().ifBlank { "未命名供应商" },
        protocol = com.qiqi.agent.provider.ProviderProtocol.from(protocolId),
        baseUrl = baseUrl.trim(),
        apiKey = apiKey.trim(),
        extraKeys = extraKeys.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList(),
        modelProfiles = modelProfiles,
        enabled = enabled,
        apiPath = apiPath,
        headers = headers,
        responsesApi = responsesApi,
        resendReasoning = resendReasoning,
        queryBalance = queryBalance,
    )

    // ---------- 对话 ----------

    fun resolveApproval(decision: ApprovalDecision) {
        approvalChannel?.trySend(decision)
        _state.update { it.copy(pendingApproval = null) }
    }

    /** 用户完成亲自操作，屏幕交还 agent。 */
    fun completeHandOver() {
        handOverChannel?.trySend(true)
        _state.update { it.copy(pendingHandOver = null) }
    }

    /** 用户放弃接管，任务按失败继续。 */
    fun cancelHandOver() {
        handOverChannel?.trySend(false)
        _state.update { it.copy(pendingHandOver = null) }
    }

    fun cancelRun() {
        sendPreparation?.cancel()
        runQueue.cancel()
        runJob?.cancel()
        currentLoop?.abort()
        approvalChannel?.trySend(ApprovalDecision.DENY)
        handOverChannel?.trySend(false)
        _state.update {
            it.copy(isRunning = false, preparingSend = false, pendingApproval = null, pendingHandOver = null)
        }
    }

    private fun launchTurn(block: suspend () -> Unit) {
        runJob = runQueue.replace {
            val job = currentCoroutineContext()[Job]
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.update { it.copy(error = error.message ?: "发送失败") }
            } finally {
                withContext(NonCancellable) {
                    currentLoop = null
                    AgentForegroundService.stop(getApplication())
                    floatingApproval.dismiss()
                    if (runQueue.current === job) {
                        _state.update {
                            it.copy(isRunning = false, paused = false, pendingApproval = null, pendingHandOver = null)
                        }
                    }
                }
            }
        }
    }

    /**
     * 发消息。运行中再发一条时，本轮会被中止，新消息直接开新轮。
     *
     * 不让新消息排在旧轮后面：用户在模型思考时又发了一条，说明他不想等旧结果了，
     * 把旧轮跑完再处理，用户会盯着一个不想要的结果干等。
     */
    fun send() {
        if (sendPreparation?.isActive == true) return
        val source = _state.value
        val sourceVersion = conversationVersion
        val text = source.input.trim()
        val pending = source.attachments
        val quote = source.quote
        val refs = ConversationReferences.active(text, source.referencedConversations)
        if (text.isEmpty() && pending.isEmpty() && refs.isEmpty()) return

        val group = source.activeGroup
        val target = if (group == null) chatTarget() else null
        if (group == null && target == null) {
            _state.update {
                it.copy(
                    error = "当前 Bot 没有可用模型。请检查 Bot 绑定的供应商、模型和 API Key。",
                    voiceCallActive = false,
                    voiceRecognitionActive = false,
                    voiceCallPhase = if (it.voiceCallActive) VoiceCallPhase.ERROR else it.voiceCallPhase,
                    voiceCallError = if (it.voiceCallActive) "当前 Bot 没有可用模型" else it.voiceCallError,
                )
            }
            return
        }
        val provider = target?.first
        val model = target?.second
        val bot = target?.third

        // 图片当视觉输入直接给模型；其他文件只给路径，让它自己 read_file
        val images = pending.mapNotNull { it.dataUrl }
        val fileNote = pending
            .filterNot { it.isImage && it.dataUrl != null }
            .joinToString("\n") { "（附件：${it.name} → ${it.path}）" }
        val inputText = listOf(text, fileNote).filter { it.isNotEmpty() }.joinToString("\n\n")
        val body = ConversationReferences.displayText(inputText, refs)
        val displayBody = ConversationReferences.displayText(text, refs)
        val userAttachments = pending
            .filterNot { it.isImage && it.dataUrl != null }
            .map { ChatAttachment(name = it.name, path = it.path) }
        val quoteNote = quote?.let { "（引用${it.speaker}：${it.text.take(2000)}）" }
        val refsNote = ConversationReferences.context(refs)
        val modelBody = listOfNotNull(refsNote, quoteNote, body.ifEmpty { null })
            .joinToString("\n\n")

        val checkContext = !skipContextGuard && source.general.contextGuard
        skipContextGuard = false
        val sourceHistory = history.toList()
        closeQuotePicker()
        _state.update { it.copy(input = "", preparingSend = true, error = null) }

        val preparation = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val job = currentCoroutineContext()[Job]
            try {
                val usage = if (checkContext) withContext(Dispatchers.IO) {
                    buildContextUsage(source.contextUsage?.toolTokens ?: 0, source, sourceHistory)
                } else null
                val current = _state.value
                if (conversationVersion != sourceVersion || current.currentSessionId != source.currentSessionId || current.activeBotId != source.activeBotId ||
                    current.activeGroupId != source.activeGroupId
                ) return@launch
                val incoming = estimateTokens(modelBody)
                if (usage != null && usage.window > 0 && usage.used + incoming > usage.window) {
                    _state.update {
                        it.copy(
                            input = it.input.ifEmpty { source.input },
                            contextGuard = ContextGuardInfo(usage.used + incoming, usage.window, modelBody),
                            voiceCallActive = false,
                            voiceRecognitionActive = false,
                            voiceCallPhase = if (it.voiceCallActive) VoiceCallPhase.ERROR else it.voiceCallPhase,
                            voiceCallError = if (it.voiceCallActive) "上下文已满，语音通话暂停" else it.voiceCallError,
                        )
                    }
                    return@launch
                }

                val pendingIds = pending.map { it.id }.toSet()
                val referenceIds = source.referencedConversations.map { it.sessionId }.toSet()
                _state.update {
                    it.copy(
                        isRunning = true,
                        error = null,
                        paused = false,
                        attachments = it.attachments.filterNot { attachment -> attachment.id in pendingIds },
                        quote = it.quote.takeUnless { currentQuote -> currentQuote == quote },
                        referencedConversations = it.referencedConversations.filterNot { ref -> ref.sessionId in referenceIds },
                        quotePickerOpen = false,
                        messages = it.messages + UiMessage(
                            role = UiMessage.Role.USER,
                            text = displayBody,
                            images = images,
                            attachments = userAttachments,
                            inputText = inputText.takeIf { refs.isNotEmpty() },
                            conversationRefs = refs,
                            quote = quote?.let { "${it.speaker}：${it.text}" }
                                ?: refs.takeIf { r -> r.isNotEmpty() }?.joinToString("、") { "对话「${it.title}」" },
                        ),
                    )
                }
                history += Message.User(buildList {
                    if (modelBody.isNotEmpty()) add(ContentPart.Text(modelBody))
                    images.forEach { add(ContentPart.Image(it)) }
                })
                currentLoop?.abort()
                launchTurn {
                    if (conversationVersion != sourceVersion) return@launchTurn
                    source.activeBotId?.let { botId ->
                        withContext(Dispatchers.IO) {
                            val store = com.qiqi.agent.data.ProactiveStore(File(getApplication<Application>().filesDir, "proactive.json"))
                            store.save(botId, com.qiqi.agent.data.ProactivePlan.onUserReply(store.load(botId), System.currentTimeMillis()))
                        }
                    }
                    val sessionId = _state.value.currentSessionId
                    val id = sessionId ?: if (source.tempChat) null else {
                        withContext(NonCancellable) {
                            val created = sessionStore.create(botId = if (group == null) source.activeBotId else null, groupId = group?.id)
                            val sessions = sessionStore.listSessions()
                            if (conversationVersion == sourceVersion) {
                                _state.update { it.copy(currentSessionId = created.id, sessions = sessions) }
                            }
                            created.id
                        }
                    }
                    currentCoroutineContext().ensureActive()
                    if (group != null) runGroupTurn(id, group, ConversationReferences.removeMentions(inputText))
                    else runAgent(id, provider!!, model!!, bot)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.update { it.copy(input = it.input.ifEmpty { source.input }, error = error.message ?: "发送准备失败") }
            } finally {
                if (sendPreparation === job) _state.update { it.copy(preparingSend = false) }
            }
        }
        sendPreparation = preparation
        preparation.start()
    }

    /**
     * 群聊一轮：按发言方式算出该谁说话，再让他/他们依次发言。
     *
     * 顺序执行而不是并发：后发言的必须能看到前一个人说了什么，否则几个人会同时答一题。
     * 中途用户发了新消息就停下，不要接着让剩余成员对着旧话题发言。
     */
    private suspend fun runGroupTurn(
        sessionId: String?,
        group: Group,
        text: String,
    ) {
        val members = group.memberIds.mapNotNull { id -> _state.value.bots.firstOrNull { it.id == id } }
        if (members.size < 2) {
            _state.update { it.copy(isRunning = false, toast = "群聊至少需要两个成员") }
            return
        }
        val names = members.associate { it.id to it.name.ifBlank { "未命名" } }
        val plan = planTurn(
            mode = group.mode,
            members = members.map { it.id },
            text = text,
            cursor = group.rotateCursor,
            names = names,
        )
        if (plan.speakers.isEmpty()) {
            _state.update {
                it.copy(
                    isRunning = false,
                    toast = "没有 @ 到任何成员，这条不会有人回",
                )
            }
            return
        }
        // ROTATE 的游标先落盘：就算下面被打断，下一轮也不会一直同一个人
        if (plan.nextCursor != group.rotateCursor) {
            val groups = groupStore.setRotateCursor(group.id, plan.nextCursor)
            _state.update { it.copy(groups = groups) }
        }

        val runVersion = conversationVersion
        var needsPersist = false
        try {
            for ((index, speakerId2) in plan.speakers.withIndex()) {
                currentCoroutineContext().ensureActive()
                val speaker = members.firstOrNull { it.id == speakerId2 } ?: continue
                val target = targetFor(speaker) ?: continue
                needsPersist = index != plan.speakers.lastIndex
                runAgent(
                    sessionId = sessionId,
                    provider = target.first,
                    model = target.second,
                    bot = target.third,
                    speakerId = speaker.id,
                    finalize = !needsPersist,
                )
            }
        } finally {
            if (needsPersist && sessionId != null && runVersion == conversationVersion) {
                withContext(NonCancellable) { persist(sessionId) }
            }
        }
    }

    /** 暂停：不取消请求，只在轮次边界停住，保留已生成的内容。 */
    /** 暂停：中断当前请求并停住，已生成的内容保留。 */
    fun togglePause() {
        val loop = currentLoop ?: return
        val paused = !_state.value.paused
        if (paused) loop.pause() else loop.resume()
        _state.update { it.copy(paused = paused) }
    }

    /** [sessionId] 为 null 表示临时对话：不建会话、不落盘，退出即丢。 */
    private suspend fun runAgent(
        sessionId: String?,
        provider: ProviderProfile,
        model: String,
        bot: com.qiqi.agent.data.Bot?,
        /** 群聊里的发言人 id；null 表示单聊。 */
        speakerId: String? = null,
        /** 群里还有下一个人要发言时传 false：不收尾，只把本轮产出落进 history。 */
        finalize: Boolean = true,
    ) {
        val runVersion = conversationVersion
        val job = currentCoroutineContext()[Job]
        val client = ModelClientFactory.create(provider, model)

        // 设备工具只在用户允许且系统权限到位时才对模型可见。
        // 声明了却用不了的工具有害：模型会反复尝试并浪费轮次。
        val botOn: (String) -> Boolean = { key -> bot?.toolEnabled(key) ?: true }
        val botMemory = withContext(Dispatchers.IO) { botMemory(bot) }
        // 内置工具按 Bot 的开关拆分：文件与 shell 属于「工作区」，grep 属于「搜索工作区」，
        // web_fetch 属于「联网搜索」
        val builtinNames = buildSet {
            if (botOn(com.qiqi.agent.data.BotTools.READ_FILE)) add("read_file")
            if (botOn(com.qiqi.agent.data.BotTools.WRITE_FILE)) add("write_file")
            if (botOn(com.qiqi.agent.data.BotTools.EDIT_FILE)) add("edit_file")
            if (botOn(com.qiqi.agent.data.BotTools.LIST_DIR)) add("list_dir")
            if (botOn(com.qiqi.agent.data.BotTools.SHELL)) add("shell")
            if (botOn(com.qiqi.agent.data.BotTools.GREP)) add("grep")
            if (botOn(com.qiqi.agent.data.BotTools.WEB_FETCH)) add("web_fetch")
        }
        var registry = BuiltinTools.registry(workspace) { EnvRules.toMap(envStore.load()) }
            .narrowTo(builtinNames)
            .mergeWith(SandboxTools.registry(sandboxRunner))
            // 模型可以把一段话合成语音条发回来
            .mergeWith(SpeakTool.registry(voiceSynth) { _state.value.voice })
        if (botOn(com.qiqi.agent.data.BotTools.APP_SETTINGS)) {
            registry = registry.mergeWith(appControlTools.registry())
        }
        if (bot?.useGlobalSkills != false) {
            registry = registry.mergeWith(SkillTools.registry(skillStore))
        }
        if (botMemory != null) {
            registry = registry.mergeWith(MemoryTools.registry(botMemory))
        }
        if (_state.value.general.memoryEngine) {
            registry = registry.mergeWith(
                com.qiqi.agent.memory.MemoryEngineTools.registry(
                    engine = memoryEngine,
                    scopes = { memoryScopes() },
                    rememberScope = { memoryWriteScope() },
                    who = { bot?.name.orEmpty() },
                ),
            )
        }
        if (botOn(com.qiqi.agent.data.BotTools.BROWSER)) {
            registry = registry.mergeWith(BrowserTools.registry(browserEngine))
        }
        if (botOn(com.qiqi.agent.data.BotTools.WEB_SEARCH)) {
            registry = registry.mergeWith(WebSearchTools.registry { searchStore.load() })
        }
        if (botOn(com.qiqi.agent.data.BotTools.SCHEDULE)) {
            // AI 自建的提醒默认投递回当前对话
            registry = registry.mergeWith(ScheduleTools.registry(getApplication(), taskStore, sessionId, bot?.id))
        }
        if (bot?.toolEnabled(com.qiqi.agent.data.BotTools.HISTORY) != false) {
            // 只给这只 Bot 自己的会话，别的 Bot 说过的话不该被它看见
            val owner = bot?.id
            registry = registry.mergeWith(
                com.qiqi.agent.history.SearchHistoryTool.registry { query, limit ->
                    historyIndex.search(query, owner, limit)
                }
            )
        }
        if (_state.value.canControlDevice && botOn(com.qiqi.agent.data.BotTools.DEVICE)) {
            registry = registry.mergeWith(DeviceTools.registry(deviceController))
        }
        val yandereToolsEnabled =
            bot?.yandereEnabled == true && _state.value.general.yandere
        if ((botOn(com.qiqi.agent.data.BotTools.SCREEN_TIME) && _state.value.capabilities.usageAccessReady) ||
            yandereToolsEnabled
        ) {
            registry = registry.mergeWith(
                com.qiqi.agent.device.UsageTools.screenTimeRegistry(getApplication()),
            )
        }
        if (yandereToolsEnabled) {
            registry = registry.mergeWith(com.qiqi.agent.device.UsageTools.lockScreenRegistry())
        }
        if (botOn(com.qiqi.agent.data.BotTools.CALENDAR) && _state.value.capabilities.calendarReady) {
            registry = registry.mergeWith(CalendarTools.registry(getApplication()))
        }
        if (bot?.useGlobalMcp != false) {
            // 模型自己也能增删 MCP 服务器：否则「帮我加个 MCP」只能嘴上说说
            registry = registry.mergeWith(
                com.qiqi.agent.mcp.McpTools(getApplication(), mcpStore, mcpManager) {
                    _state.update { it.copy(mcpServers = mcpStore.load()) }
                }.registry(),
            )
            // MCP 工具是运行时连上的，可能一个都没有
            registry = registry.mergeWith(mcpManager.registry(requireApproval = true))
        }
        if (_state.value.planMode) {
            // 计划模式只给只读工具：模型能看能搜，但改不了任何东西
            registry = registry.readOnlyOnly()
        }
        val uiGate = object : ApprovalGate {
            override suspend fun request(
                call: com.qiqi.agent.core.model.ToolCall,
                risk: com.qiqi.agent.core.model.ToolRisk,
                assessment: CallAssessment,
            ): ApprovalDecision {
                val channel = Channel<ApprovalDecision>(Channel.BUFFERED)
                approvalChannel = channel
                val request = PendingApproval(
                    callId = call.id,
                    toolName = call.name,
                    arguments = call.arguments,
                    risk = risk,
                    reason = assessment.reason,
                    memorizable = assessment.memorizable,
                )

                return awaitToolApproval(
                    responses = channel,
                    showFloating = {
                        withContext(Dispatchers.Main.immediate) {
                            floatingApproval.show(request) { decision -> channel.trySend(decision) }
                        }
                    },
                    showInline = { _state.update { it.copy(pendingApproval = request) } },
                    dismiss = {
                        withContext(Dispatchers.Main.immediate) { floatingApproval.dismiss() }
                        if (approvalChannel === channel) approvalChannel = null
                        _state.update { it.copy(pendingApproval = null) }
                    },
                )
            }

            override suspend fun awaitHandOver(call: com.qiqi.agent.core.model.ToolCall): Boolean {
                val channel = Channel<Boolean>(Channel.BUFFERED)
                handOverChannel = channel
                _state.update {
                    it.copy(
                        pendingHandOver = PendingHandOver(
                            callId = call.id,
                            toolName = call.name,
                            arguments = call.arguments,
                        ),
                    )
                }
                val done = channel.receive()
                handOverChannel = null
                _state.update { it.copy(pendingHandOver = null) }
                return done
            }
        }
        // 包一层记忆：用户选「本会话允许」后，当前对话里该授权不再重复弹窗
        val approvalOwner = _state.value.currentSessionId ?: "conversation:$conversationVersion"
        if (sessionAllowedOwner != approvalOwner) {
            sessionAllowedTools.clear()
            sessionAllowedOwner = approvalOwner
        }
        val gate = SessionApprovalGate(uiGate, sessionAllowedTools)

        // Bot 的采样参数覆盖模型默认值；没填的项保持原样
        val baseParams = ModelClientFactory.paramsFor(provider, model)
        val params = if (bot == null) {
            baseParams
        } else {
            baseParams.copy(
                temperature = bot.temperature ?: baseParams.temperature,
                topP = bot.topP ?: baseParams.topP,
            )
        }

        val loop = AgentLoop(
            model = client,
            registry = registry,
            params = params,
            budget = Budget(
                maxSteps = _state.value.general.maxSteps,
                maxToolCalls = _state.value.general.maxToolCalls,
            ),
            approval = gate,
            // 屏幕类工具接屏幕重估：点击/输入前看目标是否命中敏感词
            assessor = if (_state.value.canControlDevice && botOn(com.qiqi.agent.data.BotTools.DEVICE)) {
                com.qiqi.agent.device.DeviceTools.screenAssessor(deviceController)
            } else {
                com.qiqi.agent.core.loop.StaticCallAssessor
            },
        )
        currentLoop = loop

        val promptState = _state.value
        val members = groupMemberLabels(speakerId)
        val systemPrompt = withContext(Dispatchers.IO) {
            SystemPrompt.build(
                    memory = botMemory ?: memoryStore,
                    memoryEnabled = botMemory != null,
                    skills = skillStore,
                    skillsEnabled = bot?.useGlobalSkills != false,
                    capabilities = promptState.capabilities,
                    deviceControlEnabled = promptState.deviceControlEnabled,
                    soul = botSoul(bot),
                    botPrompt = bot?.let { renderBotPrompt(it) },
                    planMode = promptState.planMode,
                    goal = promptState.goal,
                    groupMembers = members,
                    engineMemory = engineMemoryBlock(),
                    bubbleReplies = promptState.appearance.messageStyle ==
                        com.qiqi.agent.data.MessageStyle.BUBBLE,
            )
        }
        history.removeAll { it is Message.System }
        history.add(0, Message.System(systemPrompt))

        val contextHistory = history.toList()
        val usage = withContext(Dispatchers.IO) {
            val toolTokens = estimateTokens(registry.specs.joinToString("\n") { "${it.name}\n${it.description}\n${it.parameters}" })
            buildContextUsage(toolTokens, promptState, contextHistory)
        }
        _state.update { it.copy(contextUsage = usage) }

        runSpeakerId = speakerId
        _state.update {
            it.copy(
                messages = it.messages + UiMessage(
                    role = UiMessage.Role.ASSISTANT,
                    text = "",
                    author = speakerId,
                ),
            )
        }

        // 任务要操作其他 App，七七会退到后台，必须用前台服务保活
        runCatching { AgentForegroundService.start(getApplication()) }

        // 循环把助手回复、工具结果都追加到传进去的那个 list 上，所以它必须和落盘用的
        // history 对得上：传副本的话回复只活在内存里，切走再回来就没了。
        // 群聊里先换成「本发言人视角」：别人的发言降为 user 消息，不能当自己说的。
        val dialog = if (speakerId == null) history else groupHistoryFor(history, speakerId) { id ->
            _state.value.bots.firstOrNull { it.id == id }?.name?.ifBlank { "未命名" } ?: id
        }
        val working = trimHistory(
            ContextCompress.apply(dialog, _state.value.contextSummary, _state.value.summaryUpTo),
            _state.value.general.contextMessages,
        ).toMutableList()
        val newFrom = working.size
        // 跑的过程中用户可能又发了消息（会直接追加到 history），本轮产出得插在它前面
        val historySize = history.size

        try {
            loop.run(working).collect { event ->
                when (event) {
                    is LoopEvent.AssistantText -> appendAssistantText(event.delta)
                    is LoopEvent.ToolStarted -> {
                        val step = event.call.step.ifBlank { event.call.name }
                        FluidCloudNotifier.showStage(getApplication(), step)
                        _state.update {
                            val messages = it.messages.toMutableList()
                            // 还没说任何话的占位助手消息让位给工具行，避免中间夹一个「…」
                            val last = messages.lastOrNull()
                            if (last != null && last.role == UiMessage.Role.ASSISTANT &&
                                last.text.isBlank() && last.reasoning.isBlank()
                            ) {
                                messages.removeAt(messages.lastIndex)
                            }
                            messages += UiMessage(
                                role = UiMessage.Role.TOOL,
                                text = step,
                                toolName = event.call.name,
                                toolArguments = event.call.arguments,
                                callId = event.call.id,
                                step = event.call.step,
                            )
                            it.copy(messages = messages)
                        }
                    }

                    is LoopEvent.ToolFinished -> {
                        // speak 工具产出的是语音条，属于「回复」而不是「过程」，
                        // 把它从工具日志里挪到助手正文，界面才会渲染成气泡。
                        if (!event.result.isError &&
                            event.result.content.startsWith("![语音")
                        ) {
                            appendAssistantText("\n\n" + event.result.content)
                            _state.update { s ->
                                s.copy(messages = s.messages.filterNot {
                                    it.role == UiMessage.Role.TOOL && it.toolName == "speak"
                                })
                            }
                        } else {
                            updateLastTool(
                                event.result.content,
                                event.result.isError,
                                event.result.images.firstOrNull(),
                            )
                        }
                    }
                    is LoopEvent.Failed -> _state.update { it.copy(error = event.message) }
                    is LoopEvent.Cancelled -> {
                        if (!runQueue.hasReplacement(job) && runVersion == conversationVersion) {
                            _state.update { it.copy(error = "已取消") }
                        }
                    }
                    // 推理过程单独显示在助手气泡上方，不混进正文
                    is LoopEvent.ReasoningText -> appendReasoning(event.delta)
                    // token 用量只落在最后一条助手消息上，与操作栏一起展示
                    is LoopEvent.TurnFinished -> setLastAssistantUsage(event)
                    // 暂停只是停住，不是结束：不能把 isRunning 置 false，否则再点继续就没循环了
                    is LoopEvent.Paused -> Unit
                    else -> Unit
                }
            }
            val latestReply = _state.value.messages.lastOrNull { it.role == UiMessage.Role.ASSISTANT }
            if (finalize && runVersion == conversationVersion && !runQueue.hasReplacement(job) &&
                latestReply?.text.isNullOrBlank() && _state.value.error == null
            ) {
                _state.update {
                    it.copy(error = "模型已结束请求，但没有返回内容。请检查模型可用性与接口配置后重试。")
                }
            }
        } catch (e: ModelException) {
            _state.update { it.copy(error = e.message ?: "模型请求失败") }
        } catch (e: CancellationException) {
            throw e
        } finally {
            // 第一件事就把本轮产出搬回 history：后面一旦挂起，协程已取消会直接抛出。
            val appended = working.drop(newFrom).map { message ->
                // 群聊里标记说话人，下一轮换成别人时才能把这段降为 user 消息
                if (speakerId != null && message is Message.Assistant && message.authorId == null) {
                    message.copy(authorId = speakerId)
                } else {
                    message
                }
            }
            // 临时对话没有会话 id，只要用户没切走就还是同一个对话
            val sameSession = runVersion == conversationVersion &&
                (sessionId?.let { _state.value.currentSessionId == it } ?: (_state.value.currentSessionId == null))
            if (appended.isNotEmpty() && sameSession) {
                history.addAll(historySize.coerceAtMost(history.size), appended)
            }
            currentLoop = null
            if (finalize) withContext(NonCancellable) {
            runCatching { AgentForegroundService.stop(getApplication()) }
            // 用户已离开前台（去别的 App 看 Agent 干活）时，挂一个「结果已就绪」胶囊，
            // 点开即返回七七；仍停在聊天页则不弹，避免重复打扰。
            if (ProcessLifecycleOwner.get().lifecycle.currentState <= Lifecycle.State.STARTED) {
                val last = working.lastOrNull { it is com.qiqi.agent.core.model.Message.Assistant }
                val text = (last as? com.qiqi.agent.core.model.Message.Assistant)
                    ?.parts
                    ?.firstOrNull { it is com.qiqi.agent.core.model.ContentPart.Text }
                    ?.let { (it as com.qiqi.agent.core.model.ContentPart.Text).text }
                    .orEmpty()
                FluidCloudNotifier.showReady(getApplication(), "七七已完成回复", text)
            } else {
                FluidCloudNotifier.hideReady(getApplication())
            }
            floatingApproval.dismiss()
            if (sameSession && !runQueue.hasReplacement(job)) {
                runCatching { maybeAppendAutoVoiceBar() }
                val lastAssistant = working.lastOrNull {
                    it is com.qiqi.agent.core.model.Message.Assistant
                } as? com.qiqi.agent.core.model.Message.Assistant
                val reply = lastAssistant?.parts
                    ?.filterIsInstance<com.qiqi.agent.core.model.ContentPart.Text>()
                    ?.joinToString("") { it.text }
                    .orEmpty()
                val failed = _state.value.error != null || reply.isBlank()
                _state.update { it.copy(isRunning = false, paused = false, pendingApproval = null, pendingHandOver = null) }
                afterglow(failed = failed)
            }
            // 本轮可能建了或删了定时任务，列表与设置页的计数要跟着变
            refreshTasks()
            // 攒够轮数就让这个 Bot 自己沉淀一次人格
            val evolved = _state.value.activeBot
            if (sameSession && evolved != null && evolved.id == bot?.id && job?.isActive == true) {
                val bumped = evolved.copy(repliesSinceEvolve = evolved.repliesSinceEvolve + 1)
                val file = withContext(Dispatchers.IO) { botStore.upsert(bumped) }
                _state.update { it.copy(bots = file.bots) }
                if (com.qiqi.agent.data.BotEvolve.due(bumped, System.currentTimeMillis())) {
                    viewModelScope.launch { evolveBot(bumped.id) }
                }
            }
            // 起标题要请求模型，不能卡住收尾：新消息接手下一轮要等这里跑完
            if (sameSession && sessionId != null) {
                if (job?.isActive == true) viewModelScope.launch { generateTitle(sessionId) }
                persist(sessionId)
                // 跑完时用户已经离开聊天页，这一轮就算没看到
                if (_state.value.current != Screen.Chat) {
                    sessionStore.setUnread(sessionId, true, _state.value.activeBotId)
                    _state.update { it.copy(sessions = sessionStore.listSessions()) }
                }
            }

            if (sameSession && job?.isActive == true && !runQueue.hasReplacement(job)) {
                val stateAfterTurn = _state.value
                val voiceCallFailed = stateAfterTurn.error != null ||
                    stateAfterTurn.messages.lastOrNull { it.role == UiMessage.Role.ASSISTANT }?.text.isNullOrBlank()
                if (stateAfterTurn.voiceCallActive) {
                    if (voiceCallFailed) {
                        _state.update {
                            it.copy(
                                voiceCallPhase = VoiceCallPhase.ERROR,
                                voiceCallError = it.error ?: "回复未完成，语音通话暂停",
                            )
                        }
                    } else {
                        _state.update { it.copy(voiceCallPhase = VoiceCallPhase.SPEAKING) }
                        speakLastAssistant {
                            _state.update {
                                if (it.voiceCallActive) it.copy(
                                    voiceCallPhase = VoiceCallPhase.LISTENING,
                                    voiceRecognitionActive = true,
                                    voiceRecognitionRequestId = it.voiceRecognitionRequestId + 1,
                                    voiceRecognitionPartial = "",
                                ) else it
                            }
                        }
                    }
                } else if (stateAfterTurn.voice.autoSpeak) {
                    speakLastAssistant()
                }
                maybeAutoCapture()
            }
            }
        }
    }

    /**
     * 自动记下值得记住的事。
     *
     * 默认关（要额外一次模型调用）。开时每两轮抽一次，最多两条，只写当前对话层——
     * 对话层自己会跟 Bot/群层一起被注入，不需要这里再往上抬。
     */
    private fun maybeAutoCapture() {
        if (!_state.value.general.memoryEngine) return
        if (!_state.value.general.memoryAutoCapture) return
        autoCaptureTurns++
        if (autoCaptureTurns % 2 != 0) return

        val messages = _state.value.messages
        val lastUser = messages.lastOrNull { it.role == UiMessage.Role.USER } ?: return
        val lastAssistant = messages.lastOrNull { it.role == UiMessage.Role.ASSISTANT } ?: return
        val transcript = buildString {
            appendLine("用户：" + lastUser.text.take(1500))
            if (lastAssistant.text.isNotBlank()) {
                appendLine("助手：" + lastAssistant.text.take(1500))
            }
        }.trim()
        if (transcript.length < 24) return

        val (provider, model) = fastModel() ?: return
        val scope = memoryWriteScope()
        viewModelScope.launch {
            val reply = runCatching {
                val client = ModelClientFactory.create(provider, model)
                client.complete(
                    messages = listOf(
                        Message.User(
                            com.qiqi.agent.persona.Evolution.memoryPrompt(transcript, existing = ""),
                        ),
                    ),
                    tools = emptyList(),
                    params = ModelClientFactory.paramsFor(provider, model),
                    sink = null,
                ).parts.filterIsInstance<ContentPart.Text>().joinToString("") { it.text }
            }.getOrNull() ?: return@launch

            com.qiqi.agent.persona.Evolution.parseMemoryBullets(reply).take(2).forEach { bullet ->
                runCatching {
                    memoryEngine.remember(
                        scope = scope,
                        text = bullet,
                        source = "auto",
                    )
                }
            }
        }
    }

    /** 用户明确要听声音、但模型没调用 speak 时，自动把最终文字回复合成成语音条。 */
    private suspend fun maybeAppendAutoVoiceBar() {
        val snapshot = _state.value
        val userText = snapshot.messages.lastOrNull { it.role == UiMessage.Role.USER }?.text.orEmpty()
        if (!requestsVoiceReply(userText)) return
        val index = snapshot.messages.indexOfLast { it.role == UiMessage.Role.ASSISTANT }
        if (index < 0) return
        val old = snapshot.messages[index]
        if (old.text.isBlank()) return
        if (AudioDetector.detect(old.text).any { it.isVoice }) return
        val script = voiceScriptFromReply(old.text).take(1200)
        if (script.isBlank()) return
        val result = voiceSynth.synthesize(script, snapshot.voice)
        val file = result.file
        if (file == null) {
            _state.update { it.copy(toast = "语音条生成失败：${result.error ?: "未知错误"}") }
            return
        }
        val seconds = voiceSynth.durationSeconds(file).coerceAtLeast(1)
        val markup = "![语音 ${seconds}s](${file.absolutePath})"
        _state.update { state ->
            val messages = state.messages.toMutableList()
            val latest = messages.indexOfLast { it.role == UiMessage.Role.ASSISTANT }
            if (latest < 0 || messages[latest].text != old.text) return@update state
            messages[latest] = messages[latest].copy(text = old.text + "\n\n" + markup)
            state.copy(messages = messages)
        }
    }

    /** 自动播报刚跑完的那条回复。工具轮里的中间文字不念，只念最后一条。 */
    private fun speakLastAssistant(onDone: () -> Unit = {}) {
        val last = _state.value.messages.lastOrNull { it.role == UiMessage.Role.ASSISTANT }
        if (last == null || last.text.isBlank()) {
            onDone()
            return
        }
        _state.update { it.copy(speakingMessageId = last.id) }
        speak(last.text) {
            _state.update { s -> if (s.speakingMessageId == last.id) s.copy(speakingMessageId = null) else s }
            onDone()
        }
    }

    private fun setLastAssistantUsage(event: LoopEvent.TurnFinished) {
        _state.update { state ->
            val messages = state.messages.toMutableList()
            val lastIndex = messages.indexOfLast { it.role == UiMessage.Role.ASSISTANT }
            if (lastIndex >= 0) {
                val old = messages[lastIndex]
                messages[lastIndex] = old.copy(
                    tokens = old.tokens + event.usage.totalTokens,
                    promptTokens = event.usage.promptTokens,
                    completionTokens = old.completionTokens + event.usage.completionTokens,
                    durationMs = old.durationMs + event.durationMs,
                )
            }
            state.copy(messages = messages)
        }
    }

    /** 当前这条助手消息开始思考的时刻；第一段正文到达时结算。 */
    private var reasoningStartedAt: Long = 0L

    /** 当前轮的说话人（群聊里多段消息各有作者），每轮开始时设置。 */
    @Volatile
    private var runSpeakerId: String? = null

    /**
     * 只写最后一条助手消息。
     *
     * 边做边说：上一条是工具行说明已经进了下一步，再来的思考/正文另起一条消息，
     * 时间线才是「说一句 → 做一步 → 再说一句」；全塞进最早那条会让正文掉到工具下面。
     */
    private fun appendReasoning(delta: String) {
        _state.update { state ->
            val messages = state.messages.toMutableList()
            if (messages.lastOrNull()?.role != UiMessage.Role.ASSISTANT) {
                reasoningStartedAt = System.currentTimeMillis()
                messages += UiMessage(
                    role = UiMessage.Role.ASSISTANT,
                    reasoning = delta,
                    author = runSpeakerId,
                )
                return@update state.copy(messages = messages)
            }
            val lastIndex = messages.lastIndex
            if (messages[lastIndex].reasoning.isEmpty()) reasoningStartedAt = System.currentTimeMillis()
            messages[lastIndex] = messages[lastIndex].copy(
                reasoning = messages[lastIndex].reasoning + delta,
            )
            state.copy(messages = messages)
        }
    }

    private fun appendAssistantText(delta: String) {
        _state.update { state ->
            val messages = state.messages.toMutableList()
            if (messages.lastOrNull()?.role != UiMessage.Role.ASSISTANT) {
                val started = reasoningStartedAt
                val spent = if (started > 0) {
                    reasoningStartedAt = 0L
                    System.currentTimeMillis() - started
                } else 0L
                messages += UiMessage(
                    role = UiMessage.Role.ASSISTANT,
                    text = delta,
                    reasoningMs = spent,
                    author = runSpeakerId,
                )
                return@update state.copy(messages = messages)
            }
            val lastIndex = messages.lastIndex
            val started = reasoningStartedAt
            val spent = if (started > 0 && messages[lastIndex].text.isEmpty()) {
                reasoningStartedAt = 0L
                System.currentTimeMillis() - started
            } else {
                messages[lastIndex].reasoningMs
            }
            messages[lastIndex] = messages[lastIndex].copy(
                text = messages[lastIndex].text + delta,
                reasoningMs = spent,
            )
            state.copy(messages = messages)
        }
    }

    private fun updateLastTool(content: String, isError: Boolean, image: String? = null) {
        _state.update { state ->
            val messages = state.messages.toMutableList()
            val lastIndex = messages.indexOfLast { it.role == UiMessage.Role.TOOL }
            if (lastIndex >= 0) {
                messages[lastIndex] = messages[lastIndex].copy(
                    text = content.take(2000),
                    isError = isError,
                    image = image,
                )
            }
            state.copy(messages = messages)
        }
    }

    /**
     * 给新会话起标题。
     *
     * 只在标题还是自动值（「新对话」或首句截断）时覆盖：用户手动改过、
     * 或者已经生成过，就保持原样。失败不影响保存，persist 会写截断标题。
     */
    private suspend fun generateTitle(sessionId: String) {
        // 用户已经切走会话时，history 已经是别人的，不能拿来起标题
        if (_state.value.currentSessionId != sessionId) return
        val session = sessionStore.load(sessionId) ?: return
        val first = history.firstOrNull { it is Message.User } as? Message.User ?: return
        val raw = first.parts.filterIsInstance<ContentPart.Text>().joinToString("") { it.text }
        if (raw.isBlank()) return
        // 与 persist 的兜底标题一致，见到它就说明还没生成过
        val fallback = raw.take(20)
        if (session.title != "新对话" && session.title != fallback) return

        val (provider, model) = fastModel() ?: return

        val title = withContext(Dispatchers.IO) {
            runCatching {
                val client = ModelClientFactory.create(provider, model)
                val reply = client.complete(
                    messages = listOf(
                        Message.User(
                            "把下面这句话压缩成一个不超过 12 字的对话标题，只输出标题本身，" +
                                "不要引号、句号，也不要任何解释：\n\n" + raw.trim().take(400),
                        ),
                    ),
                    tools = emptyList(),
                    params = ModelClientFactory.paramsFor(provider, model),
                    sink = null,
                )
                SessionTitle.clean(
                    reply.parts.filterIsInstance<ContentPart.Text>().joinToString("") { it.text },
                )
            }.getOrElse { "" }
        }
        if (title.isBlank()) return

        // 生成期间 persist 可能已经写入截断标题，也可能用户已经切走
        if (_state.value.currentSessionId != sessionId) return
        val latest = sessionStore.load(sessionId) ?: return
        if (latest.title != "新对话" && latest.title != fallback) return
        sessionStore.save(latest.copy(title = title))
        _state.update { it.copy(sessions = sessionStore.listSessions()) }
    }

    private suspend fun persist(sessionId: String) {
        val current = sessionStore.load(sessionId) ?: return
        val title = current.title.takeIf { it != "新对话" }
            ?: history.firstOrNull { it is Message.User }
                ?.let { (it as Message.User).parts.filterIsInstance<ContentPart.Text>().joinToString("") { p -> p.text } }
                ?.take(20)
                ?.takeIf { it.isNotBlank() }
            ?: current.title

        // 把界面上的附加信息（token、时间、思考、工具参数）合并回去。
        // 领域历史里没有这些展示字段，丢了的话重开会话操作栏就全空了。
        // 系统提示词每轮重建，不落盘：存下来重开会话会变成一条消息。
        val stored = history.filterNot { it is Message.System }.map { it.toStored() }
        val ui = _state.value.messages
        val toolViews = ui.filter { it.role == UiMessage.Role.TOOL && it.callId != null }
            .associateBy { it.callId }
        val textViews = ui.filterNot { it.role == UiMessage.Role.TOOL }
        var textCursor = 0
        val merged = stored.map { message ->
            if (message.role == "tool") {
                return@map message.copy(
                    toolResults = message.toolResults.map { result ->
                        val view = toolViews[result.callId] ?: return@map result
                        result.copy(
                            name = view.toolName ?: result.name,
                            arguments = view.toolArguments,
                            step = view.step,
                        )
                    },
                )
            }
            val view = textViews.getOrNull(textCursor++) ?: return@map message
            message.copy(
                tokens = view.tokens,
                at = view.at,
                toolArguments = view.toolArguments,
                reasoning = view.reasoning,
                reasoningMs = view.reasoningMs,
                quote = view.quote,
                displayText = when {
                    view.role == UiMessage.Role.USER &&
                        (view.attachments.isNotEmpty() || view.conversationRefs.isNotEmpty()) -> view.text
                    view.role == UiMessage.Role.ASSISTANT && view.text.isNotBlank() -> view.text
                    else -> message.displayText
                },
                inputText = view.inputText,
                conversationRefs = view.conversationRefs,
                attachments = view.attachments.map {
                    com.qiqi.agent.data.StoredAttachment(name = it.name, path = it.path)
                },
            )
        }

        sessionStore.save(
            current.copy(
                title = title,
                messages = merged,
                // 会话归属建它时的 Bot；老会话没归属就按当前 Bot 补上。群聊不归属任何单个 Bot。
                botId = if (current.isGroup) current.botId else current.botId ?: _state.value.activeBotId,
                planMode = _state.value.planMode,
                goal = _state.value.goal,
                contextSummary = _state.value.contextSummary,
                summaryUpTo = _state.value.summaryUpTo,
                summaryWatermarkVersion = _state.value.summaryWatermarkVersion,
            ),
        ).let { saved ->
            // search_history 走的是这份索引，不跟着更新就搜不到刚说完的话
            historyIndex.indexSession(saved)
        }
        _state.update { it.copy(sessions = sessionStore.listSessions()) }
    }

}
