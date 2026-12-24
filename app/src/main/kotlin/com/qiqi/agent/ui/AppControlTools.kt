package com.qiqi.agent.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.provider.Settings
import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.core.tool.Tool
import com.qiqi.agent.core.tool.ToolRegistry
import com.qiqi.agent.data.Bot
import com.qiqi.agent.data.BotAvatars
import com.qiqi.agent.data.BotFaces
import com.qiqi.agent.data.BotMood
import com.qiqi.agent.data.BotStore
import com.qiqi.agent.data.GeneralSettings
import com.qiqi.agent.data.GeneralStore
import com.qiqi.agent.data.Group
import com.qiqi.agent.data.AccentPalette
import com.qiqi.agent.data.AppearanceSettings
import com.qiqi.agent.data.AppearanceStore
import com.qiqi.agent.data.ChatLayout
import com.qiqi.agent.data.MessageStyle
import com.qiqi.agent.data.ThemeMode
import com.qiqi.agent.data.WidgetStyle
import com.qiqi.agent.data.GroupStore
import com.qiqi.agent.data.PetFaceMode
import com.qiqi.agent.data.ProviderStore
import com.qiqi.agent.data.SessionStore
import com.qiqi.agent.provider.ActiveSelection
import com.qiqi.agent.provider.ModelCapability
import com.qiqi.agent.provider.ModelKind
import com.qiqi.agent.provider.ModelModality
import com.qiqi.agent.provider.ModelProfile
import com.qiqi.agent.provider.ProviderCatalogState
import com.qiqi.agent.provider.ProviderProtocol
import com.qiqi.agent.browser.SearchApiProtocol
import com.qiqi.agent.browser.SearchConfig
import com.qiqi.agent.browser.SearchProviderProfile
import com.qiqi.agent.browser.SearchStore
import com.qiqi.agent.provider.ProviderProfile
import com.qiqi.agent.skill.SkillStore
import com.qiqi.agent.voice.SpeechEngine
import com.qiqi.agent.voice.VoiceEngine
import com.qiqi.agent.voice.VoiceSettings
import com.qiqi.agent.voice.VoiceStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

/**
 * 应用内设置管理工具。
 *
 * 让 Bot 能像用户在设置页里一样查询和修改供应商、模型、Bot、群聊、桌宠与形象。
 * 所有写操作声明为 SENSITIVE_WRITE，由现有审批流程放行；返回结果不回显任何密钥。
 */
class AppControlTools(
    context: Context,
    private val providerStore: ProviderStore,
    private val botStore: BotStore,
    private val groupStore: GroupStore,
    private val generalStore: GeneralStore,
    private val sessionStore: SessionStore,
    private val appearanceStore: AppearanceStore,
    private val searchStore: SearchStore,
    private val voiceStore: VoiceStore,
    private val skillStore: SkillStore,
    private val currentBotId: () -> String?,
    private val onChanged: suspend () -> Unit,
) {
    private val appContext = context.applicationContext

    fun registry(): ToolRegistry = ToolRegistry(
        listOf(
            listSettings, updateGeneral, saveProvider, saveBot, saveGroup, setPet, setAppearance,
            updateAppearance, updateSearch, updateVoice, setSkill,
        ),
    )

    private val listSettings = object : Tool {
        override val spec = ToolSpec(
            name = "app_list_settings",
            description = "查看七七应用内当前设置：供应商与模型（不显示密钥）、Bot、群聊、桌宠、通用、搜索、语音与技能。修改前先查这个拿 id。",
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("section") {
                        put("type", "string")
                        put("description", "可选：all、providers、bots、groups、pet、general、search、voice、skills，默认 all")
                    }
                }
                put("additionalProperties", false)
            },
            risk = ToolRisk.READ_ONLY,
        )

        override suspend fun execute(arguments: String): ToolResult = runIo {
            val args = parseArgs(arguments)
            val section = args.str("section")?.lowercase(Locale.ROOT) ?: "all"
            val providers = providerStore.load()
            val bots = botStore.load()
            val groups = groupStore.load()
            val general = generalStore.load()
            val search = searchStore.load()
            val voice = voiceStore.load()
            val text = buildString {
                if (section == "all" || section == "providers") {
                    appendLine("供应商（当前默认：${providers.selection.providerId ?: "无"} / ${providers.selection.model ?: "无"}）：")
                    if (providers.profiles.isEmpty()) appendLine("- 暂无")
                    providers.profiles.forEach { p ->
                        appendLine(
                            "- id=${p.id} 名称=${p.name} 协议=${p.protocol.id} 地址=${p.baseUrl} " +
                                "启用=${p.enabled} Key已配置=${p.allKeys.isNotEmpty()} " +
                                "模型=${p.modelProfiles.joinToString(",") { m -> "${m.name}(${m.kind.id})" }.ifBlank { "无" }}",
                        )
                    }
                }
                if (section == "all" || section == "bots") {
                    appendLine("Bot（当前：${currentBotId() ?: "无"}）：")
                    if (bots.bots.isEmpty()) appendLine("- 暂无")
                    bots.bots.forEach { b ->
                        appendLine(
                            "- id=${b.id} 名称=${b.name} 供应商=${b.providerId ?: "跟随默认"} 模型=${b.model ?: "跟随默认"} " +
                                "桌宠=${b.petEnabled}/${b.petFaceMode.name.lowercase()} 语音=${b.voiceEnabled} " +
                                "形象戳=${b.faceUpdatedAt} 头像=${if (b.avatarImage != null) "已设置" else "emoji"}",
                        )
                    }
                }
                if (section == "all" || section == "groups") {
                    appendLine("群聊：")
                    if (groups.isEmpty()) appendLine("- 暂无")
                    groups.forEach { g ->
                        appendLine(
                            "- id=${g.id} 名称=${g.name} 成员=${g.memberIds.joinToString(",")} 发言方式=${g.replyMode}",
                        )
                    }
                }
                if (section == "all" || section == "pet") {
                    appendLine("桌宠：全局开关=${general.desktopPet} 当前Bot=${currentBotId() ?: "无"}")
                }
                if (section == "all" || section == "general") {
                    appendLine(
                        "通用：context_messages=${general.contextMessages} max_steps=${general.maxSteps} " +
                            "max_tool_calls=${general.maxToolCalls} memory_engine=${general.memoryEngine} " +
                            "memory_auto_capture=${general.memoryAutoCapture} device_control=${general.deviceControl} " +
                            "context_guard=${general.contextGuard} dream_enabled=${general.dreamEnabled} " +
                            "life=${general.life} yandere=${general.yandere} desktop_pet=${general.desktopPet}",
                    )
                }
                if (section == "all" || section == "search") {
                    appendLine("搜索：当前=${search.activeProviderId} 条数=${search.limit} 供应商=" +
                        search.providers.joinToString("；") { "${it.name}(${it.protocol.id}, ${it.baseUrl})" })
                }
                if (section == "all" || section == "voice") {
                    appendLine(
                        "语音：朗读引擎=${voice.engine} 自动播报=${voice.autoSpeak} 语速=${voice.rate} " +
                            "音调=${voice.pitch} 识别引擎=${voice.asrEngine} 当前语音服务=${voice.activeVoiceProvider.name}",
                    )
                }
                if (section == "all" || section == "skills") {
                    appendLine("技能：" + skillStore.list().joinToString("；") {
                        "${it.name}(${if (it.enabled) "启用" else "停用"})"
                    })
                }
            }.trim()
            ToolResult("", text.ifBlank { "没有可用设置" })
        }
    }

    private val updateGeneral = object : Tool {
        override val spec = ToolSpec(
            name = "app_update_general",
            description = "修改七七通用设置：上下文条数/步数上限、工具次数上限、记忆引擎、自动记忆、设备控制、上下文超限提醒、每日复盘、生命主动消息、病娇模式、桌宠总开关。只改传入的项。",
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    intProp("context_messages", "历史消息条数 10-200")
                    intProp("max_steps", "单轮最多步数 5-100")
                    intProp("max_tool_calls", "单轮最多工具调用 10-500")
                    boolProp("memory_engine", "分层记忆引擎")
                    boolProp("memory_auto_capture", "每轮自动抽取记忆")
                    boolProp("device_control", "允许操作手机界面")
                    boolProp("context_guard", "上下文超限前提醒")
                    boolProp("dream_enabled", "每日凌晨复盘")
                    boolProp("life", "生命主动消息总开关")
                    boolProp("yandere", "病娇模式总开关")
                    boolProp("desktop_pet", "桌宠总开关")
                }
                put("additionalProperties", false)
            },
            risk = ToolRisk.SENSITIVE_WRITE,
        )

        override suspend fun execute(arguments: String): ToolResult = runIo {
            val args = parseArgs(arguments)
            var next = generalStore.load()
            args.int("context_messages")?.let {
                next = next.copy(contextMessages = it.coerceIn(GeneralSettings.MIN_CONTEXT, GeneralSettings.MAX_CONTEXT))
            }
            args.int("max_steps")?.let {
                next = next.copy(maxSteps = it.coerceIn(GeneralSettings.MIN_STEPS, GeneralSettings.MAX_STEPS))
            }
            args.int("max_tool_calls")?.let {
                next = next.copy(maxToolCalls = it.coerceIn(GeneralSettings.MIN_TOOL_CALLS, GeneralSettings.MAX_TOOL_CALLS))
            }
            args.bool("memory_engine")?.let { next = next.copy(memoryEngine = it) }
            args.bool("memory_auto_capture")?.let { next = next.copy(memoryAutoCapture = it) }
            args.bool("device_control")?.let { next = next.copy(deviceControl = it) }
            args.bool("context_guard")?.let { next = next.copy(contextGuard = it) }
            args.bool("dream_enabled")?.let { next = next.copy(dreamEnabled = it) }
            args.bool("life")?.let { next = next.copy(life = it) }
            args.bool("yandere")?.let { next = next.copy(yandere = it) }
            args.bool("desktop_pet")?.let { next = next.copy(desktopPet = it) }
            if (next == generalStore.load()) return@runIo fail("没有需要修改的通用设置")
            generalStore.save(next)
            onChanged()
            ToolResult("", "已更新通用设置：步骤上限=${next.maxSteps}，工具次数=${next.maxToolCalls}，上下文=${next.contextMessages}，桌宠=${next.desktopPet}")
        }
    }

    private val saveProvider = object : Tool {
        override val spec = ToolSpec(
            name = "app_save_provider",
            description = "添加或修改模型供应商并配置模型。传 provider_id 更新已有项，不传则新建；models 可传模型名数组。可用 default_model 同时设为全局默认模型，model_kind 支持 chat/image/video。",
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    strProp("provider_id", "已有供应商 id，更新时传；新建不传")
                    strProp("name", "供应商名称，新建必填")
                    strProp("base_url", "接口地址，例如 https://api.example.com/v1，新建必填")
                    strProp("protocol", "openai、anthropic 或 gemini，默认 openai")
                    strProp("api_key", "API Key，新建必填；更新时不传则保留原 Key")
                    arrayProp("models", "模型名数组，例如 [\"gpt-4o\", \"my-chat-model\"]")
                    strProp("model_kind", "新建模型的用途：chat、image、video、embedding，默认 chat")
                    strProp("default_model", "设为全局默认模型的名称，必须在上面的 models 中")
                    boolProp("set_default", "是否把该供应商/模型设为全局默认")
                    boolProp("enabled", "是否启用，默认启用")
                    strProp("api_path", "OpenAI 兼容对话路径，默认 /chat/completions")
                }
                put("additionalProperties", false)
            },
            risk = ToolRisk.SENSITIVE_WRITE,
        )

        override suspend fun execute(arguments: String): ToolResult = runIo {
            val args = parseArgs(arguments)
            val state = providerStore.load()
            val existing = args.str("provider_id")?.takeIf { it.isNotBlank() }?.let { id ->
                state.profiles.firstOrNull { it.id == id } ?: return@runIo fail("找不到供应商 id=$id")
            }
            val name = args.str("name")?.trim()?.takeIf { it.isNotEmpty() } ?: existing?.name
                ?: return@runIo fail("新建供应商需要 name")
            val baseUrl = args.str("base_url")?.trim()?.takeIf { it.isNotEmpty() } ?: existing?.baseUrl
                ?: return@runIo fail("新建供应商需要 base_url")
            val protocol = args.str("protocol")?.trim()?.lowercase(Locale.ROOT)?.let { id ->
                ProviderProtocol.entries.firstOrNull { it.id == id } ?: return@runIo fail("不支持的协议：$id")
            } ?: existing?.protocol ?: ProviderProtocol.OPENAI
            val apiKey = args.str("api_key") ?: existing?.apiKey.orEmpty()
            val kindArg = args.str("model_kind")?.lowercase(Locale.ROOT)
            val kind = if (kindArg != null) {
                ModelKind.entries.firstOrNull { it.id == kindArg } ?: return@runIo fail("不支持的 model_kind：$kindArg")
            } else ModelKind.CHAT
            val modelsArg = args.stringList("models")
            val modelProfiles = if (modelsArg == null) {
                existing?.modelProfiles.orEmpty()
            } else {
                modelsArg.map { modelName ->
                    val old = existing?.modelProfiles?.firstOrNull { it.name == modelName }
                    if (old != null && kindArg == null) old else newModelProfile(modelName, kind)
                }
            }
            val base = existing ?: ProviderProfile(name = name, baseUrl = baseUrl, createdAt = System.currentTimeMillis())
            val profile = base.copy(
                name = name,
                baseUrl = baseUrl,
                protocol = protocol,
                apiKey = apiKey.trim(),
                enabled = args.bool("enabled") ?: existing?.enabled ?: true,
                apiPath = args.str("api_path")?.trim()?.takeIf { it.isNotEmpty() } ?: base.apiPath,
                modelProfiles = modelProfiles,
            )
            val defaultModel = args.str("default_model")?.trim()?.takeIf { it.isNotEmpty() }
            if (defaultModel != null && modelProfiles.none { it.name == defaultModel }) {
                return@runIo fail("default_model「$defaultModel」不在 models 中")
            }
            val profiles = state.profiles.filterNot { it.id == profile.id } + profile
            var selection = state.selection
            val select = args.bool("set_default") ?: (existing == null || defaultModel != null)
            val selectedModel = defaultModel ?: modelProfiles.firstOrNull()?.name
            if (select && selectedModel != null) {
                selection = ActiveSelection(profile.id, selectedModel)
            } else if (selection.providerId == profile.id &&
                (selection.model == null || modelProfiles.none { it.name == selection.model })
            ) {
                selection = selection.copy(model = modelProfiles.firstOrNull()?.name)
            }
            val currentUsable = profiles.any { it.id == selection.providerId && it.isUsable }
            if (!currentUsable) {
                val fallback = profiles.firstOrNull { it.isUsable }
                if (fallback != null) selection = ActiveSelection(fallback.id, fallback.models.first())
            }
            val updated = ProviderCatalogState(profiles = profiles, selection = selection)
            providerStore.save(updated)
            onChanged()
            ToolResult(
                "",
                "已保存供应商「${profile.name}」id=${profile.id}，模型=" +
                    "${modelProfiles.joinToString(",") { it.name }.ifBlank { "无" }}；" +
                    "全局默认=${updated.selection.providerId}/${updated.selection.model}；" +
                    "Key=${if (profile.apiKey.isNotBlank()) "已配置" else "未配置"}",
            )
        }
    }

    private val saveBot = object : Tool {
        override val spec = ToolSpec(
            name = "app_save_bot",
            description = "新建或修改 Bot。新建不传 bot_id，必须给 name；修改传 bot_id。可设置模型绑定、提示词、桌宠开关/显示模式、语音、记忆，activate=true 可切为当前 Bot。",
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    strProp("bot_id", "已有 Bot id；新建不传")
                    strProp("name", "Bot 名字")
                    strProp("intro", "简介")
                    strProp("system_prompt", "系统提示词")
                    strProp("provider_id", "绑定的供应商 id；留空表示跟随全局默认")
                    strProp("model", "绑定的模型名")
                    boolProp("voice_enabled", "是否开启语音相关功能")
                    boolProp("memory_enabled", "是否启用记忆")
                    boolProp("pet_enabled", "是否允许该 Bot 显示桌宠")
                    strProp("pet_face_mode", "桌宠外观：look（形象）或 avatar（头像）")
                    boolProp("activate", "创建/修改后是否切为当前 Bot")
                }
                put("additionalProperties", false)
            },
            risk = ToolRisk.SENSITIVE_WRITE,
        )

        override suspend fun execute(arguments: String): ToolResult = runIo {
            val args = parseArgs(arguments)
            val file = botStore.load()
            val idArg = args.str("bot_id")?.trim()?.takeIf { it.isNotEmpty() }
            val existing = idArg?.let { id ->
                file.bots.firstOrNull { it.id == id } ?: return@runIo fail("找不到 Bot id=$id")
            }
            val name = args.str("name")?.trim()?.takeIf { it.isNotEmpty() } ?: existing?.name
                ?: return@runIo fail("新建 Bot 需要 name")
            var bot = (existing ?: Bot(id = UUID.randomUUID().toString(), createdAt = System.currentTimeMillis(), name = name))
                .copy(name = name)
            args.str("intro")?.let { bot = bot.copy(intro = it.trim()) }
            args.str("system_prompt")?.let { bot = bot.copy(systemPrompt = it) }
            args.bool("voice_enabled")?.let { bot = bot.copy(voiceEnabled = it) }
            args.bool("memory_enabled")?.let { bot = bot.copy(memoryEnabled = it) }
            args.bool("pet_enabled")?.let { bot = bot.copy(petEnabled = it) }
            args.str("pet_face_mode")?.let { raw ->
                val mode = when (raw.trim().lowercase(Locale.ROOT)) {
                    "avatar", "头像" -> PetFaceMode.AVATAR
                    "look", "形象" -> PetFaceMode.LOOK
                    else -> return@runIo fail("pet_face_mode 只能是 look 或 avatar")
                }
                bot = bot.copy(petFaceMode = mode)
            }
            if (args.has("provider_id") || args.has("model")) {
                val providerId = if (args.has("provider_id")) {
                    args.str("provider_id")?.trim()?.takeIf { it.isNotEmpty() }
                } else bot.providerId
                val modelName = if (args.has("model")) {
                    args.str("model")?.trim()?.takeIf { it.isNotEmpty() }
                } else bot.model
                if (providerId == null) {
                    bot = bot.copy(providerId = null, model = null)
                } else {
                    val provider = providerStore.load().profiles.firstOrNull { it.id == providerId }
                        ?: return@runIo fail("找不到供应商 id=$providerId")
                    if (modelName != null && provider.modelProfiles.none { it.name == modelName }) {
                        return@runIo fail("供应商「${provider.name}」里没有模型「$modelName」")
                    }
                    bot = bot.copy(providerId = providerId, model = modelName)
                }
            }
            var session = bot.mainSessionId?.let { sessionStore.load(it) }
            if (session == null || session.botId != bot.id) {
                val created = sessionStore.save(
                    sessionStore.create(title = "主对话", botId = bot.id).copy(pinned = true),
                )
                bot = bot.copy(mainSessionId = created.id)
            }
            var saved = botStore.upsert(bot)
            val activate = args.bool("activate") ?: (existing == null && saved.activeId == null)
            if (activate && saved.activeId != bot.id) saved = botStore.activate(bot.id)
            onChanged()
            ToolResult(
                "",
                "已保存 Bot「${bot.name}」id=${bot.id}，当前=${saved.activeId == bot.id}，" +
                    "模型=${bot.providerId ?: "默认"}/${bot.model ?: "默认"}，" +
                    "桌宠=${bot.petEnabled}/${bot.petFaceMode.name.lowercase()}，主对话=${bot.mainSessionId}",
            )
        }
    }

    private val saveGroup = object : Tool {
        override val spec = ToolSpec(
            name = "app_save_group",
            description = "新建或修改 Bot 群聊。成员用 Bot 名字或 id，至少 2 个；mode 支持 all（全员）、mention（只回被@）、rotate（轮流）。修改时传 group_id。",
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    strProp("group_id", "已有群聊 id；新建不传")
                    strProp("name", "群聊名称")
                    arrayProp("members", "成员 Bot 名字或 id 数组")
                    strProp("mode", "发言方式：all、mention、rotate，默认 all")
                }
                put("additionalProperties", false)
            },
            risk = ToolRisk.SENSITIVE_WRITE,
        )

        override suspend fun execute(arguments: String): ToolResult = runIo {
            val args = parseArgs(arguments)
            val existing = args.str("group_id")?.takeIf { it.isNotBlank() }?.let { id ->
                groupStore.load().firstOrNull { it.id == id } ?: return@runIo fail("找不到群聊 id=$id")
            }
            val name = args.str("name")?.trim()?.takeIf { it.isNotEmpty() } ?: existing?.name ?: "群聊"
            val bots = botStore.load().bots
            val memberIds = if (args.has("members")) {
                val tokens = args.stringList("members").orEmpty()
                val resolved = tokens.map { token ->
                    val bot = matchBot(token, bots) ?: return@runIo fail("找不到 Bot：$token")
                    bot.id
                }.distinct()
                if (resolved.size < 2) return@runIo fail("群聊至少需要 2 个不同的 Bot")
                resolved
            } else existing?.memberIds ?: return@runIo fail("新建群聊需要 members")
            val mode = args.str("mode")?.trim()?.lowercase(Locale.ROOT)?.let { id ->
                if (id !in setOf("all", "mention", "rotate")) return@runIo fail("mode 只能是 all、mention、rotate")
                id
            } ?: existing?.replyMode ?: GroupReplyMode.ALL.id
            val now = System.currentTimeMillis()
            val group = existing?.copy(
                name = name,
                memberIds = memberIds,
                replyMode = mode,
                updatedAt = now,
            ) ?: Group(
                id = UUID.randomUUID().toString(),
                name = name,
                memberIds = memberIds,
                replyMode = mode,
                createdAt = now,
                updatedAt = now,
            )
            val saved = groupStore.upsert(group)
            onChanged()
            ToolResult(
                "",
                "已保存群聊「${group.name}」id=${group.id}，成员=${group.memberIds.joinToString(",")}，发言方式=$mode，共 ${saved.size} 个群",
            )
        }
    }

    private val setPet = object : Tool {
        override val spec = ToolSpec(
            name = "app_set_pet",
            description = "开关桌宠及选择 Bot 的桌宠外观。bot 用名字或 id，省略指当前 Bot；desktop_pet 控制全局总开关，enabled 控制该 Bot 是否显示，face_mode 可选 look（形象）或 avatar（头像）。",
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    strProp("bot", "Bot 名字或 id，省略为当前 Bot")
                    boolProp("desktop_pet", "全局桌宠总开关")
                    boolProp("enabled", "该 Bot 是否显示桌宠")
                    strProp("face_mode", "look（形象）或 avatar（头像）")
                }
                put("additionalProperties", false)
            },
            risk = ToolRisk.SENSITIVE_WRITE,
        )

        override suspend fun execute(arguments: String): ToolResult = runIo {
            val args = parseArgs(arguments)
            val changed = mutableListOf<String>()
            if (args.has("desktop_pet")) {
                val on = args.bool("desktop_pet") ?: return@runIo fail("desktop_pet 需要布尔值")
                val current = generalStore.load()
                generalStore.save(current.copy(desktopPet = on))
                changed += "全局桌宠=${on}"
            }
            val needsBot = args.has("enabled") || args.has("face_mode") || !args.has("desktop_pet")
            if (needsBot) {
                val file = botStore.load()
                val bot = resolveBot(args.str("bot"), file.bots, currentBotId())
                    ?: return@runIo fail("找不到指定 Bot（可按 app_list_settings 查询）")
                var updated = bot
                args.bool("enabled")?.let { updated = updated.copy(petEnabled = it) }
                args.str("face_mode")?.let { raw ->
                    val mode = when (raw.trim().lowercase(Locale.ROOT)) {
                        "avatar", "头像" -> PetFaceMode.AVATAR
                        "look", "形象" -> PetFaceMode.LOOK
                        else -> return@runIo fail("face_mode 只能是 look 或 avatar")
                    }
                    updated = updated.copy(petFaceMode = mode)
                }
                if (updated != bot) {
                    botStore.upsert(updated)
                    changed += "Bot「${bot.name}」桌宠=${updated.petEnabled}/${updated.petFaceMode.name.lowercase()}"
                }
            }
            if (changed.isEmpty()) return@runIo fail("没有需要修改的桌宠设置")
            onChanged()
            val overlayOk = Settings.canDrawOverlays(appContext)
            ToolResult(
                "",
                "已更新：" + changed.joinToString("；") +
                    if (!overlayOk) "。注意：尚未授予悬浮窗权限，桌宠还不会显示" else "",
            )
        }
    }

    private val setAppearance = object : Tool {
        override val spec = ToolSpec(
            name = "app_set_bot_appearance",
            description = "修改 Bot 的形象或头像。bot 可省略为当前 Bot；kind=look（形象）或 avatar（头像）。来源三选一：candidate_index 选已画候选图，path 用工作区/附件中的图片文件，prompt 让图像模型按描述生成新形象（可配 style）。",
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    strProp("bot", "Bot 名字或 id，省略为当前 Bot")
                    strProp("kind", "look（形象，默认）或 avatar（头像）")
                    intProp("candidate_index", "已有候选图下标 0-3，仅 kind=look")
                    strProp("path", "图片文件路径（工作区/附件或绝对路径）")
                    strProp("prompt", "生成新形象的形象描述")
                    strProp("style", "可选风格名，例如 3D 玩偶、真人写实、水彩，或自定义风格描述")
                }
                put("additionalProperties", false)
            },
            risk = ToolRisk.SENSITIVE_WRITE,
        )

        override suspend fun execute(arguments: String): ToolResult = runIo {
            val args = parseArgs(arguments)
            val file = botStore.load()
            val bot = resolveBot(args.str("bot"), file.bots, currentBotId())
                ?: return@runIo fail("找不到指定 Bot")
            val kind = args.str("kind")?.trim()?.lowercase(Locale.ROOT) ?: "look"
            if (kind !in setOf("look", "avatar")) return@runIo fail("kind 只能是 look 或 avatar")
            val candidate = args.int("candidate_index")
            val path = args.str("path")?.trim()?.takeIf { it.isNotEmpty() }
            val prompt = args.str("prompt")?.trim()?.takeIf { it.isNotEmpty() }
            val sources = listOf(candidate != null, path != null, prompt != null).count { it }
            if (sources != 1) return@runIo fail("candidate_index、path、prompt 必须且只能提供一个")
            when {
                kind == "look" && candidate != null -> {
                    if (candidate !in 0..3) return@runIo fail("candidate_index 只能是 0-3")
                    val adopted = BotFaces.adoptCandidate(appContext, bot.id, candidate)
                    if (!adopted) return@runIo fail("这张候选图不存在或读不出来，先画候选图")
                    bumpFace(bot.id)
                    onChanged()
                    return@runIo ToolResult("", "已把「${bot.name}」的形象换成候选图 $candidate")
                }

                candidate != null -> return@runIo fail("候选图只能用于 kind=look")
            }
            if (path != null) {
                val source = resolveImageFile(path) ?: return@runIo fail("找不到图片文件：$path")
                if (kind == "avatar") {
                    saveAvatar(bot.id, source) ?: return@runIo fail("图片解码失败，换一张图片试试")
                    botStore.upsert(bot.copy(avatarImage = BotAvatars.file(appContext, bot.id).absolutePath))
                    onChanged()
                    return@runIo ToolResult("", "已把「${bot.name}」的头像换成 ${source.name}")
                }
                val bitmap = decodeImage(source, 2048) ?: return@runIo fail("图片解码失败，换一张图片试试")
                val trimmed = FaceCrop.trim(bitmap)
                BotFaces.clear(appContext, bot.id)
                BotFaces.saveMood(appContext, bot.id, BotMood.IDLE, trimmed)
                if (trimmed !== bitmap) bitmap.recycle()
                trimmed.recycle()
                bumpFace(bot.id)
                onChanged()
                return@runIo ToolResult("", "已把「${bot.name}」的形象换成 ${source.name}")
            }
            if (kind != "look") return@runIo fail("头像修改只支持 path 图片文件")
            val description = prompt ?: return@runIo fail("缺少形象描述 prompt")
            val providers = providerStore.load()
            val choices = FaceImageGen.imageModels(providers.profiles)
            val saved = FaceImageGen.savedSelection(appContext)
            val choice = choices.firstOrNull { it.providerId == saved.first && it.model == saved.second }
                ?: choices.firstOrNull { it.providerId == providers.effectiveProvider?.id }
                ?: choices.firstOrNull()
                ?: return@runIo fail("没有可用的图像模型，先在供应商设置里配置图像模型")
            val provider = providers.profiles.firstOrNull { it.id == choice.providerId }
                ?: return@runIo fail("图像模型对应的供应商已不存在")
            val styleRaw = args.str("style")?.trim().orEmpty()
            val faceStyle = FaceStyle.byLabel(styleRaw)
            val phrase = faceStyle?.phrase ?: styleRaw
            val candidatePrompt = faceCandidatePrompt(
                description = description,
                stylePhrase = phrase,
                index = 0,
                chibi = faceStyle?.chibi,
            )
            val generated = FaceImageGen.generate(provider, choice.model, candidatePrompt)
            BotFaces.clear(appContext, bot.id)
            BotFaces.saveMood(appContext, bot.id, BotMood.IDLE, generated)
            generated.recycle()
            bumpFace(bot.id)
            onChanged()
            ToolResult(
                "",
                "已用 ${provider.name}/${choice.model} 为「${bot.name}」生成并设置新形象",
            )
        }
    }

    private val updateAppearance = object : Tool {
        override val spec = ToolSpec(
            name = "app_update_appearance",
            description = "修改外观设置：主题（跟随系统/浅色/深色）、强调色、字号、消息样式、控件样式、头像布局、聊天背景亮度/模糊；可传背景图片路径替换背景或 clear_background=true 清空。",
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    strProp("theme_mode", "system、light、dark 或对应中文")
                    strProp("accent", "accent 名称或中文，例如 cobalt、暮樱")
                    doubleProp("font_scale", "字号缩放 0.85-1.4")
                    strProp("message_style", "plain（简约）或 bubble（气泡）")
                    strProp("widget_style", "default 或 glass")
                    strProp("chat_layout", "none、bot、user、both")
                    doubleProp("background_dim", "背景遮罩 0-1")
                    doubleProp("background_blur", "背景模糊 0-25")
                    strProp("background_path", "工作区图片文件，用于替换聊天背景")
                    boolProp("clear_background", "true 时清空聊天背景")
                }
                put("additionalProperties", false)
            },
            risk = ToolRisk.SENSITIVE_WRITE,
        )

        override suspend fun execute(arguments: String): ToolResult = runIo {
            val args = parseArgs(arguments)
            var next = appearanceStore.load()
            args.str("theme_mode")?.let { raw ->
                val mode = pickEnum(raw, ThemeMode.entries, { it.name.lowercase(Locale.ROOT) }, { it.label })
                if (mode == null) return@runIo fail("不支持的 theme_mode：$raw")
                next = next.copy(themeMode = mode)
            }
            args.str("accent")?.let { raw ->
                val accent = pickEnum(raw, AccentPalette.entries, { it.name.lowercase(Locale.ROOT) }, { it.label })
                if (accent == null) return@runIo fail("不支持的 accent：$raw")
                next = next.copy(accent = accent)
            }
            args.double("font_scale")?.let { next = next.copy(fontScale = it.toFloat().coerceIn(AppearanceSettings.MIN_FONT_SCALE, AppearanceSettings.MAX_FONT_SCALE)) }
            args.str("message_style")?.let { raw ->
                val style = pickEnum(raw, MessageStyle.entries, { it.name.lowercase(Locale.ROOT) }, { it.label })
                if (style == null) return@runIo fail("不支持的 message_style：$raw")
                next = next.copy(messageStyle = style)
            }
            args.str("widget_style")?.let { raw ->
                val widget = pickEnum(raw, WidgetStyle.entries, { it.name.lowercase(Locale.ROOT) }, { it.label })
                if (widget == null) return@runIo fail("不支持的 widget_style：$raw")
                next = next.copy(widgetStyle = widget)
            }
            args.str("chat_layout")?.let { raw ->
                val layout = pickEnum(raw, ChatLayout.entries, { it.name.lowercase(Locale.ROOT) }, { it.label })
                if (layout == null) return@runIo fail("不支持的 chat_layout：$raw")
                next = next.copy(chatLayout = layout)
            }
            args.double("background_dim")?.let { next = next.copy(backgroundDim = it.toFloat().coerceIn(0f, 1f)) }
            args.double("background_blur")?.let { next = next.copy(backgroundBlur = it.toFloat().coerceIn(0f, 25f)) }
            if (args.bool("clear_background") == true) {
                appearanceStore.backgroundDir().listFiles()?.forEach { it.delete() }
                next = next.copy(backgroundImage = "", backgroundDim = 0f, backgroundBlur = 0f)
            }
            args.str("background_path")?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
                val source = resolveImageFile(raw) ?: return@runIo fail("找不到背景图片文件：$raw")
                val target = saveJpeg(resolveImageFile(raw)!!, appearanceStore.backgroundDir(), "background.jpg", 2048)
                    ?: return@runIo fail("背景图片解码失败")
                next = next.copy(backgroundImage = target.absolutePath)
            }
            appearanceStore.save(next)
            onChanged()
            ToolResult("", "已更新外观设置：主题=${next.themeMode.label}，配色=${next.accent.label}，样式=${next.messageStyle.label}，背景=${if (next.backgroundImage.isEmpty()) "无" else "已设置"}")
        }
    }

    private val updateSearch = object : Tool {
        override val spec = ToolSpec(
            name = "app_update_search",
            description = "新增或修改搜索供应商与搜索配置。传 provider_id 更新，不传新建；支持协议 json、searxng、bing，可设置地址、Key、路径、请求方式、结果条数并设为当前。",
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    strProp("provider_id", "已有供应商 id；新建不传")
                    strProp("name", "搜索服务名称")
                    strProp("protocol", "json、searxng、bing")
                    strProp("base_url", "服务地址，JSON/SearXNG 必填")
                    strProp("api_key", "API Key；更新时不传则保留")
                    strProp("search_path", "搜索路径，默认 /v1/search，SearXNG 为 /search")
                    strProp("method", "POST 或 GET")
                    strProp("api_key_header", "Key 请求头，默认 X-API-Key")
                    strProp("api_key_prefix", "Key 前缀，默认空或 Bearer")
                    strProp("snippet_field", "摘要字段，默认 snippet")
                    boolProp("set_active", "是否设为当前搜索服务")
                    intProp("limit", "每次结果条数 1-10")
                }
                put("additionalProperties", false)
            },
            risk = ToolRisk.SENSITIVE_WRITE,
        )

        override suspend fun execute(arguments: String): ToolResult = runIo {
            val args = parseArgs(arguments)
            val state = searchStore.load()
            val idArg = args.str("provider_id")?.trim()?.takeIf { it.isNotEmpty() }
            val existing = idArg?.let { id -> state.providers.firstOrNull { it.id == id } }
            val protocol = args.str("protocol")?.let { raw ->
                pickEnum(raw, SearchApiProtocol.entries, { it.id }, { it.label })
                    ?: return@runIo fail("不支持的搜索协议：$raw")
            }
            var profile = existing ?: SearchProviderProfile(
                id = UUID.randomUUID().toString(),
                name = args.str("name")?.trim()?.takeIf { it.isNotEmpty() } ?: "搜索服务",
                protocol = protocol ?: SearchApiProtocol.JSON,
            )
            profile = if (protocol != null) profile.withProtocol(protocol) else profile
            args.str("name")?.let { profile = profile.copy(name = it.trim().ifBlank { profile.name }) }
            args.str("base_url")?.let { profile = profile.copy(baseUrl = it.trim()) }
            args.str("api_key")?.let { profile = profile.copy(apiKey = it.trim()) }
            args.str("search_path")?.let { profile = profile.copy(searchPath = it.trim().ifBlank { profile.searchPath }) }
            args.str("method")?.let {
                val method = it.trim().uppercase(Locale.ROOT)
                if (method !in setOf("GET", "POST")) return@runIo fail("method 只能是 GET 或 POST")
                profile = profile.copy(method = method)
            }
            args.str("api_key_header")?.let { profile = profile.copy(apiKeyHeader = it.trim()) }
            args.str("api_key_prefix")?.let { profile = profile.copy(apiKeyPrefix = it.trim()) }
            args.str("snippet_field")?.let { profile = profile.copy(snippetField = it.trim().ifBlank { profile.snippetField }) }
            if (profile.protocol != SearchApiProtocol.BING_HTML && profile.baseUrl.isBlank()) {
                return@runIo fail("${profile.protocol.label}需要 base_url")
            }
            val providers = state.providers.filterNot { it.id == profile.id } + profile
            val limit = args.int("limit")?.coerceIn(1, 10)
            val select = args.bool("set_active") ?: (existing == null)
            val next = SearchConfig(
                providers = providers,
                activeProviderId = if (select) profile.id else state.activeProviderId,
                limit = limit ?: state.limit,
            )
            searchStore.save(next)
            onChanged()
            ToolResult("", "已保存搜索配置，当前=${next.activeProvider.name}，条数=${next.limit}，供应商数=${providers.size}")
        }
    }

    private val updateVoice = object : Tool {
        override val spec = ToolSpec(
            name = "app_update_voice",
            description = "修改语音设置：朗读引擎（system/edge/openai）、自动播报、语速、音调、识别引擎（system/openai）与默认音色。不会输出或改变密钥。",
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    strProp("engine", "朗读引擎：system、edge、openai")
                    boolProp("auto_speak", "回复后是否自动朗读")
                    doubleProp("rate", "语速 0.5-2.0")
                    doubleProp("pitch", "音调 0.5-2.0")
                    strProp("asr_engine", "识别引擎：system、openai")
                    strProp("edge_voice", "Edge 音色 id，默认保留")
                }
                put("additionalProperties", false)
            },
            risk = ToolRisk.SENSITIVE_WRITE,
        )

        override suspend fun execute(arguments: String): ToolResult = runIo {
            val args = parseArgs(arguments)
            var next = voiceStore.load()
            args.str("engine")?.let { raw ->
                val engine = pickEnum(raw, VoiceEngine.entries, { it.name.lowercase(Locale.ROOT) }, { it.name.lowercase(Locale.ROOT) })
                if (engine == null) return@runIo fail("不支持的 engine：$raw")
                next = next.copy(engine = engine)
            }
            args.bool("auto_speak")?.let { next = next.copy(autoSpeak = it) }
            args.double("rate")?.let { next = next.copy(rate = it.toFloat().coerceIn(VoiceSettings.MIN_RATE, VoiceSettings.MAX_RATE)) }
            args.double("pitch")?.let { next = next.copy(pitch = it.toFloat().coerceIn(VoiceSettings.MIN_PITCH, VoiceSettings.MAX_PITCH)) }
            args.str("asr_engine")?.let { raw ->
                val asr = pickEnum(raw, SpeechEngine.entries, { it.name.lowercase(Locale.ROOT) }, { it.name.lowercase(Locale.ROOT) })
                if (asr == null) return@runIo fail("不支持的 asr_engine：$raw")
                next = next.copy(asrEngine = asr)
            }
            args.str("edge_voice")?.let { next = next.copy(edgeVoice = it.trim()) }
            voiceStore.save(next)
            onChanged()
            ToolResult("", "已更新语音设置：引擎=${next.engine}，自动播报=${next.autoSpeak}，语速=${next.rate}，音调=${next.pitch}，识别=${next.asrEngine}")
        }
    }

    private val setSkill = object : Tool {
        override val spec = ToolSpec(
            name = "app_set_skill",
            description = "管理技能：按名称启用/停用，或用 content 和 content_name 直接安装一份 SKILL.md 文本。安装后会自动出现在系统提示的技能索引里。",
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    strProp("name", "已有技能名称或 id")
                    boolProp("enabled", "是否启用；没有 content 时必填")
                    strProp("content_name", "新技能的 name（SKILL.md 里的 name）")
                    strProp("content", "完整 SKILL.md 文本；提供时会直接安装")
                }
                put("additionalProperties", false)
            },
            risk = ToolRisk.SENSITIVE_WRITE,
        )

        override suspend fun execute(arguments: String): ToolResult = runIo {
            val args = parseArgs(arguments)
            val content = args.str("content")
            val contentName = args.str("content_name")?.trim()?.takeIf { it.isNotEmpty() } ?: "技能"
            if (content != null && content.trim().isNotEmpty()) {
                val installed = skillStore.installText(content, contentName).getOrNull()
                    ?: return@runIo fail("技能内容不是有效的 SKILL.md")
                skillStore.setEnabled(installed, true)
                onChanged()
                return@runIo ToolResult("", "已安装技能「$contentName」，id=$installed")
            }
            val name = args.str("name")?.trim()?.takeIf { it.isNotEmpty() }
            val enabled = args.bool("enabled") ?: return@runIo fail("需要 enabled=true/false")
            val target = skillStore.list().firstOrNull {
                it.id == name || it.name == name ||
                    (name != null && it.name.contains(name, ignoreCase = true))
            } ?: return@runIo fail("找不到技能：$name")
            skillStore.setEnabled(target.id, enabled)
            onChanged()
            ToolResult("", "已把技能「${target.name}」设为${if (enabled) "启用" else "停用"}")
        }
    }

    private fun bumpFace(botId: String) {
        val bot = botStore.load().bots.firstOrNull { it.id == botId } ?: return
        botStore.upsert(bot.copy(faceUpdatedAt = System.currentTimeMillis()))
    }

    private fun saveAvatar(botId: String, source: File): File? = runCatching {
        val bitmap = decodeImage(source, 1024) ?: return@runCatching null
        val trimmed = FaceCrop.trim(bitmap)
        val target = BotAvatars.file(appContext, botId)
        FileOutputStream(target).use { out ->
            trimmed.compress(Bitmap.CompressFormat.JPEG, 85, out)
        }
        if (trimmed !== bitmap) bitmap.recycle()
        trimmed.recycle()
        target
    }.getOrNull()

    private fun decodeImage(file: File, maxEdge: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        while (bounds.outWidth / sample > maxEdge || bounds.outHeight / sample > maxEdge) sample *= 2
        BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()

    private fun resolveImageFile(raw: String): File? {
        val direct = File(raw)
        if (direct.isFile) return direct
        val relative = raw.removePrefix("minis://attachments/").trimStart('/')
        val filesDir = appContext.filesDir
        return listOf(
            File(File(filesDir, "workspace"), relative),
            File(File(filesDir, "attachments"), relative),
            File(File(File(filesDir, "workspace"), "attachments"), relative),
        ).firstOrNull { it.isFile }
    }

    private fun resolveBot(token: String?, bots: List<Bot>, activeId: String?): Bot? {
        val key = token?.trim().orEmpty()
        if (key.isEmpty()) return bots.firstOrNull { it.id == activeId }
        return matchBot(key, bots)
    }

    private fun matchBot(token: String, bots: List<Bot>): Bot? {
        val key = token.trim()
        return bots.firstOrNull { it.id == key }
            ?: bots.firstOrNull { it.name == key }
            ?: bots.filter { it.name.contains(key, ignoreCase = true) }.singleOrNull()
    }

    fun <T> pickEnum(raw: String?, entries: List<T>, id: (T) -> String, label: (T) -> String): T? {
        val key = raw?.trim().orEmpty()
        if (key.isEmpty()) return null
        return entries.firstOrNull {
            key.equals(id(it), ignoreCase = true) || key == label(it)
        }
    }

    private fun saveJpeg(source: File, targetDir: File, name: String, maxEdge: Int): File? =
        runCatching {
            val bitmap = decodeImage(source, maxEdge) ?: return@runCatching null
            val target = File(targetDir, name)
            FileOutputStream(target).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out) }
            bitmap.recycle()
            target
        }.getOrNull()

    private fun newModelProfile(name: String, kind: ModelKind): ModelProfile {
        val capabilities = if (kind == ModelKind.CHAT) setOf(ModelCapability.TOOLS) else emptySet()
        val input = if (kind == ModelKind.VIDEO) setOf(ModelModality.TEXT, ModelModality.IMAGE) else setOf(ModelModality.TEXT)
        val output = when (kind) {
            ModelKind.IMAGE -> setOf(ModelModality.IMAGE)
            ModelKind.VIDEO -> setOf(ModelModality.VIDEO)
            else -> setOf(ModelModality.TEXT)
        }
        return ModelProfile(
            id = UUID.randomUUID().toString(),
            name = name,
            kind = kind,
            capabilities = capabilities,
            inputModalities = input,
            outputModalities = output,
        )
    }

    private fun fail(message: String) = ToolResult("", message, isError = true)

    private suspend fun runIo(block: suspend () -> ToolResult): ToolResult = withContext(Dispatchers.IO) {
        runCatching { block() }.getOrElse { fail("操作失败：${it.message ?: "未知错误"}") }
    }

    private fun parseArgs(raw: String): JsonObject =
        runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrElse { buildJsonObject { } }

    private fun JsonObject.str(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        return primitive.contentOrNull?.takeUnless { primitive.isString.not() && it == "null" }
    }

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.double(key: String): Double? =
        (this[key] as? JsonPrimitive)?.doubleOrNull

    private fun JsonObject.stringList(key: String): List<String>? {
        val element = this[key] ?: return null
        val names = when (element) {
            is JsonArray -> element.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            is JsonPrimitive -> element.contentOrNull?.split(',')
            else -> null
        } ?: return null
        return names.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    private fun JsonObject.has(key: String): Boolean = containsKey(key)

    private fun kotlinx.serialization.json.JsonObjectBuilder.strProp(name: String, description: String) {
        putJsonObject(name) { put("type", "string"); put("description", description) }
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.boolProp(name: String, description: String) {
        putJsonObject(name) { put("type", "boolean"); put("description", description) }
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.intProp(name: String, description: String) {
        putJsonObject(name) { put("type", "integer"); put("description", description) }
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.doubleProp(name: String, description: String) {
        putJsonObject(name) { put("type", "number"); put("description", description) }
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.arrayProp(name: String, description: String) {
        putJsonObject(name) {
            put("type", "array")
            put("description", description)
            putJsonObject("items") { put("type", "string") }
        }
    }
}
