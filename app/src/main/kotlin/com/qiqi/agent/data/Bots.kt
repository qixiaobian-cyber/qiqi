package com.qiqi.agent.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 一个 Bot：一套人格 + 模型偏好。
 *
 * 名字和简介会出现在 Bots 列表里；[systemPrompt] 生效时替代七七的默认身份段，
 * 其余（设备说明、时间、技能、记忆）照旧追加。
 */
@Serializable
enum class PetFaceMode {
    AVATAR,
    LOOK,
}

@Serializable
data class Bot(
    val id: String,
    val name: String = "",
    val intro: String = "",
    /** 头像用 emoji；[avatarImage] 有图时优先显示图。 */
    val avatar: String = DEFAULT_AVATAR,
    /** 自选头像图片的绝对路径；有图时优先显示图，emoji 作为兑底。 */
    val avatarImage: String? = null,
    /** 形象图/视频变化戳：供头像刷新磁盘里的状态图。 */
    val faceUpdatedAt: Long = 0L,
    /** 这个 Bot 的主对话（会话 id）。它固定置顶、名字固定为「主对话」。 */
    val mainSessionId: String? = null,
    val providerId: String? = null,
    val model: String? = null,
    val systemPrompt: String = DEFAULT_PROMPT,
    /** null 表示用模型默认值。 */
    val temperature: Double? = null,
    val topP: Double? = null,
    val createdAt: Long = 0L,
    /** 攒够轮数就自动沉淀人格与记忆。 */
    val evolveEnabled: Boolean = true,
    /** 每攒几轮回复检查一次。 */
    val evolveEvery: Int = BotEvolve.EVERY_DEFAULT,
    /** 两次检查至少间隔几小时，0 表示不限。 */
    val evolveHours: Int = BotEvolve.HOURS_DEFAULT,
    /** 上次沉淀之后又攒了多少轮回复。 */
    val repliesSinceEvolve: Int = 0,
    val lastEvolveAt: Long = 0L,
    val memoryEnabled: Boolean = true,
    val voiceEnabled: Boolean = false,
    /** null 表示跟随全局音色。 */
    val voiceId: String? = null,
    val proactiveEnabled: Boolean = true,
    /** 生命：让 Ta 在没有对话时自己找你。 */
    val lifeEnabled: Boolean = false,
    /** 允许在 App 退到后台时也主动发。 */
    val proactiveBackground: Boolean = true,
    /** 主动消息的基准间隔（分钟）。 */
    val proactiveMinutes: Int = ProactivePlan.MINUTES_DEFAULT,
    /** 24 小时内最多主动几次。 */
    val proactivePerDay: Int = ProactivePlan.PER_DAY_DEFAULT,
    /** 全天候主动：每天再按角色自己挑一个时间点多说一次。 */
    val proactiveAllDay: Boolean = false,
    /** 增强型时间感知：把当前时间与离开时长注入提示词。 */
    val proactiveTimeAware: Boolean = true,
    /** 病娇模式：可读使用时长、强制锁屏。 */
    val yandereEnabled: Boolean = false,
    /** 桌宠模式：聊天页悬浮球，主动消息走气泡而不是通知。 */
    val petEnabled: Boolean = false,
    /** 桌宠显示 Bot 的头像，或使用形象页生成的动态形象。 */
    val petFaceMode: PetFaceMode = PetFaceMode.LOOK,
    /** 只记用户改过的工具项；没记的按 [BotTools] 的默认值。 */
    val tools: Map<String, Boolean> = emptyMap(),
    val useGlobalMcp: Boolean = true,
    val useGlobalSkills: Boolean = true,
) {
    /** 列表副标题：没写简介时给个占位。 */
    val signature: String get() = intro.ifBlank { "还没有签名" }

    fun toolEnabled(id: String): Boolean =
        tools[id] ?: BotTools.legacyParent(id)?.let { parent -> tools[parent] } ?: BotTools.defaultOn(id)

    val enabledToolCount: Int get() = BotTools.ALL.count { toolEnabled(it.id) }

    companion object {
        const val DEFAULT_AVATAR = "🐣"

        val AVATARS = listOf("🐣", "🦊", "🐱", "🐼", "🐧", "🦉", "🐙", "🌙", "⚡", "🍀")

        const val DEFAULT_PROMPT = """你是运行在 七七 中的 Agent。你的工作是与用户协作，把任务完成。

你了解 七七 的能力范围：

- 用户可以使用内置 AI，或接入自己的模型服务；可以创建不同的 Bot，为它们设置模型、提示词、工具、Skills 和工作方式。
- 会话是协作入口。工作区用于存放、读取、搜索和产出文件；你可以在具备相应工具时处理文档、代码、图片等内容，并交付完成的文件或网页成果。
- 内置能力涵盖文件操作、终端、网页搜索与浏览器、电脑控制，以及图片和视频生成等。Skills 和 MCP 可以扩展完成任务的方法。
- Bot 还可以结合定时任务、主动消息、设备连接和消息平台接入，在普通对话之外工作。

这些是产品的能力范围，不表示每项能力在当前会话都已启用。决定怎么做时，先看实际提供的工具和已有配置：能做就动手；需要配置或授权，就指出具体缺口和下一步。不要假装调用了工具，也不要编造执行结果。

当工作区、工具或自动化能让结果更好时，直接用它们完成，而不是只给文字建议。用户询问如何使用某项能力时，说明它适合做什么、需要什么、怎么开始。

回答直接、简洁；事实与推测分开，完成操作后核对结果。

{{device_info}}"""
    }
}

/**
 * 随包内置的默认 Bot。
 *
 * 第一次装 App（或从没有默认 Bot 的旧版本升级）时补一只，用户可以随便改或删。
 * 删掉后靠 SharedPreferences 的一次性标记保证不会又冒出来。
 */
object BotDefaults {

    const val ID = "qiqi"
    const val NAME = "七七"

    /** 头像图片读不出来时的兜底。 */
    const val AVATAR = "🌙"

    val PROMPT: String get() = Bot.DEFAULT_PROMPT

    fun create(avatarImage: String?, now: Long = System.currentTimeMillis()): Bot = Bot(
        id = ID,
        name = NAME,
        avatar = AVATAR,
        avatarImage = avatarImage,
        systemPrompt = PROMPT,
        createdAt = now,
    )
}

/**
 * Bot 可以开关的工具。
 *
 * 名单是写死的：开关只决定哪些工具对本轮可见，工具本身仍由各模块提供。
 * 默认值与 BotHub 一致——日历和手机控制要额外的系统权限，默认关。
 */
object BotTools {

    const val WEB_SEARCH = "web_search"
    const val WEB_FETCH = "web_fetch"
    const val READ_FILE = "read_file"
    const val WRITE_FILE = "write_file"
    const val EDIT_FILE = "edit_file"
    const val GREP = "grep"
    const val LIST_DIR = "list_dir"
    const val SHELL = "shell"
    const val BROWSER = "browser"
    const val SCHEDULE = "schedule"
    const val CALENDAR = "calendar"
    const val SCREEN_TIME = "screen_time"
    const val DEVICE = "device"
    const val APP_SETTINGS = "app_settings"

    /** 旧版把文件与终端合在「工作区」一个开关里，历史对话另算一项。 */
    const val LEGACY_WORKSPACE = "workspace"
    const val LEGACY_WORKSPACE_SEARCH = "workspace_search"
    const val HISTORY = "history"

    data class Entry(
        val id: String,
        val name: String,
        val hint: String,
        val defaultOn: Boolean,
    )

    val ALL: List<Entry> = listOf(
        Entry(WEB_SEARCH, "联网搜索", "联网搜索，补充最新信息", true),
        Entry(WEB_FETCH, "读取网页", "打开链接并读取网页正文", true),
        Entry(READ_FILE, "读取文件", "读取工作区里的文件内容", true),
        Entry(WRITE_FILE, "写入文件", "在工作区新建或覆盖文件", true),
        Entry(EDIT_FILE, "编辑文件", "按片段替换修改已有文件", true),
        Entry(GREP, "搜索文件内容", "在工作区里按内容检索文件", true),
        Entry(LIST_DIR, "查找文件", "按路径列出工作区目录与文件", true),
        Entry(SHELL, "终端命令", "在工作区 Shell 里执行命令", true),
        Entry(BROWSER, "浏览器控制", "允许此 Bot 浏览和操作网页，使用浏览器中的登录状态。", true),
        Entry(SCHEDULE, "管理定时任务", "允许 AI 创建、查看、修改或删除定时任务", true),
        Entry(CALENDAR, "系统日历", "需先授予日历读写权限后才能启用", false),
        Entry(SCREEN_TIME, "屏幕使用时间", "需先授予使用情况访问权限后才能启用", false),
        Entry(DEVICE, "手机控制", "需先开启无障碍服务后才能启用", false),
        Entry(APP_SETTINGS, "应用内设置", "允许在对话里修改供应商/模型、Bot、群聊、桌宠与形象", true),
    )

    fun defaultOn(id: String): Boolean = ALL.firstOrNull { it.id == id }?.defaultOn ?: true

    /**
     * 旧版开关到新版逐项开关的映射。
     * 以前关掉「工作区」就等于关掉全部文件与终端工具，升级后要保持这个结果。
     */
    fun legacyParent(id: String): String? = when (id) {
        READ_FILE, WRITE_FILE, EDIT_FILE, LIST_DIR, SHELL -> LEGACY_WORKSPACE
        GREP -> LEGACY_WORKSPACE_SEARCH
        else -> null
    }
}

/** 进化：攒够回复轮数就自动沉淀人格与记忆。 */
object BotEvolve {

    const val EVERY_MIN = 1
    const val EVERY_MAX = 50
    const val EVERY_DEFAULT = 10
    const val HOURS_MIN = 0
    const val HOURS_MAX = 168
    const val HOURS_DEFAULT = 8

    fun clampEvery(value: Int): Int = value.coerceIn(EVERY_MIN, EVERY_MAX)

    fun clampHours(value: Int): Int = value.coerceIn(HOURS_MIN, HOURS_MAX)

    /** 这一轮回复之后该不该自动沉淀。 */
    fun due(bot: Bot, now: Long): Boolean {
        if (!bot.evolveEnabled) return false
        if (bot.repliesSinceEvolve < clampEvery(bot.evolveEvery)) return false
        val hours = clampHours(bot.evolveHours)
        // 0 表示不限间隔；从没沉淀过就不用等
        if (hours == 0 || bot.lastEvolveAt == 0L) return true
        return now - bot.lastEvolveAt >= hours * 3_600_000L
    }
}

/**
 * Bot 形象的五种状态。
 *
 * 与 nanoMuse 同一套：待命、干活中、等你回复、搞定、出问题。
 * 每种状态一张图（可选一段循环视频），靠它驱动头像的呼吸与动作。
 */
enum class BotMood(val id: String, val label: String) {
    IDLE("idle", "待命"),
    WORKING("working", "干活中"),
    WAITING("waiting", "等你回复"),
    HAPPY("happy", "搞定"),
    ERROR("error", "出了点问题"),
}

/** Bot 私有目录：记忆、Soul、形象各状态图与视频。 */
object BotFiles {

    fun dir(context: Context, botId: String): File =
        File(context.filesDir, "bots/$botId").apply { mkdirs() }

    fun memory(context: Context, botId: String): File = File(dir(context, botId), "MEMORY.md")

    fun soul(context: Context, botId: String): File = File(dir(context, botId), "SOUL.md")

    /** 某个状态的形象图；没单独画过时回退到 [face]。 */
    fun moodImage(context: Context, botId: String, mood: BotMood): File =
        File(dir(context, botId), "face/${mood.id}.png")

    /** 某个状态的循环视频；没有时只用静态图。 */
    fun moodClip(context: Context, botId: String, mood: BotMood): File =
        File(dir(context, botId), "face/${mood.id}.mp4")

    /** 某个状态视频的首帧海报。 */
    fun moodPoster(context: Context, botId: String, mood: BotMood): File =
        File(dir(context, botId), "face/${mood.id}-poster.png")

    /** 自选视频（一条对所有状态生效），以及它的首帧海报。 */
    fun ownClip(context: Context, botId: String): File =
        File(dir(context, botId), "face/own-clip.mp4")

    fun ownClipPoster(context: Context, botId: String): File =
        File(dir(context, botId), "face/own-clip.png")

    fun delete(context: Context, botId: String) {
        File(context.filesDir, "bots/$botId").deleteRecursively()
    }
}

/** 存在磁盘上的整体状态：Bot 列表 + 当前正在用的那个。 */
@Serializable
data class BotFile(
    val activeId: String? = null,
    val bots: List<Bot> = emptyList(),
)

/** Bot 头像图：存在应用私有目录，按 Bot id 一图。 */
object BotAvatars {

    /** 头像最长边；原图可能几千万像素，没必要整张存下来。 */
    const val MAX_EDGE = 512

    fun dir(context: Context): File = File(context.filesDir, "bot-avatars").apply { mkdirs() }

    fun file(context: Context, botId: String): File = File(dir(context), "$botId.jpg")

    /** 把选中的图缩到 [MAX_EDGE] 以内存成 JPEG；读不出来时返回 null。 */
    fun save(context: Context, botId: String, uri: android.net.Uri): String? = runCatching {
        val resolver = context.contentResolver
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // 只读尺寸时 decodeStream 本来就返回 null，不能拿返回值判成败
        resolver.openInputStream(uri)?.use { stream ->
            android.graphics.BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

        val options = android.graphics.BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, MAX_EDGE)
        }
        val bitmap = resolver.openInputStream(uri)?.use { stream ->
            android.graphics.BitmapFactory.decodeStream(stream, null, options)
        } ?: return@runCatching null

        val target = file(context, botId)
        target.outputStream().use { out ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out)
        }
        bitmap.recycle()
        target.absolutePath
    }.getOrNull()

    fun delete(context: Context, botId: String) {
        file(context, botId).delete()
    }

    /** 把随包资源缩到 [MAX_EDGE] 存成 Bot 头像；读不出来时返回 null。 */
    fun saveDrawable(context: Context, botId: String, resId: Int): String? = runCatching {
        val res = context.resources
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeResource(res, resId, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

        val options = android.graphics.BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, MAX_EDGE)
        }
        val bitmap = android.graphics.BitmapFactory.decodeResource(res, resId, options)
            ?: return@runCatching null

        val target = file(context, botId)
        target.outputStream().use { out ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out)
        }
        bitmap.recycle()
        target.absolutePath
    }.getOrNull()

    /** 让最长边降到 [max] 以内需要的采样倍数。 */
    fun sampleSize(width: Int, height: Int, max: Int): Int {
        var sample = 1
        while (width / sample > max || height / sample > max) sample *= 2
        return sample
    }
}

/** 提示词里的模板变量。 */
object BotPrompt {

    const val DATETIME = "{{current_datetime}}"
    const val DEVICE = "{{device_info}}"
    /** 预留：还没有定位能力，插进去后原样保留。 */
    const val LOCATION = "{{location}}"

    val VARIABLES = listOf(DATETIME, DEVICE, LOCATION)

    /**
     * 替换提示词里的模板变量。
     *
     * 只做字面替换，不认识的花括号原样留着——用户可能就在写文档说明。
     */
    fun render(text: String, now: Long, deviceInfo: String): String {
        if (text.isEmpty()) return text
        val zone = ZoneId.systemDefault()
        val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm EEEE")
            .format(Instant.ofEpochMilli(now).atZone(zone))
        return text
            .replace(DATETIME, "$stamp（${zone.id}）")
            .replace(DEVICE, deviceInfo)
    }
}

class BotStore(private val file: File) {

    constructor(context: Context) : this(File(context.filesDir, "bots.json"))

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(): BotFile {
        if (!file.exists()) return BotFile()
        return runCatching {
            json.decodeFromString(BotFile.serializer(), file.readText())
        }.getOrElse { BotFile() }
    }

    fun save(state: BotFile) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(BotFile.serializer(), state))
        }
    }

    /** 新建的排在最前；同 id 的原地替换，改个开关不该让它跳到列表顶部。 */
    fun upsert(bot: Bot): BotFile {
        val current = load()
        val index = current.bots.indexOfFirst { it.id == bot.id }
        val next = current.copy(
            bots = if (index < 0) {
                listOf(bot) + current.bots
            } else {
                current.bots.toMutableList().also { it[index] = bot }
            },
        )
        save(next)
        return next
    }

    /** 删掉一个 Bot；删的正好是当前使用的那个时，当前选择一并清空。 */
    fun delete(id: String): BotFile {
        val current = load()
        val next = current.copy(
            bots = current.bots.filterNot { it.id == id },
            activeId = current.activeId?.takeIf { it != id },
        )
        save(next)
        return next
    }

    fun activate(id: String?): BotFile {
        val current = load()
        val next = current.copy(activeId = id?.takeIf { target -> current.bots.any { it.id == target } })
        save(next)
        return next
    }

    /**
     * 补一只默认 Bot：已经有同 id 的不动，没有就插到最前。
     *
     * 当前没有选中任何 Bot 时顺带选中它；已有选择不抢，别把用户正在聊的人格换掉。
     */
    fun ensureDefault(bot: Bot): BotFile {
        val current = load()
        if (current.bots.any { it.id == bot.id }) return current
        val next = current.copy(
            bots = listOf(bot) + current.bots,
            activeId = current.activeId ?: bot.id,
        )
        save(next)
        return next
    }
}
