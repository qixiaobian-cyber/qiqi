package com.qiqi.agent.ui

import com.qiqi.agent.device.DeviceCapabilities
import com.qiqi.agent.memory.MemoryStore
import com.qiqi.agent.skill.SkillStore
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 系统提示的组装。
 *
 * 结构刻意分成「稳定前缀」和「动态后缀」：
 * 前缀放不随对话变化的内容（身份、行为准则、工具说明），后缀放每次可能变的
 * （记忆、技能索引、设备状态）。这样支持前缀缓存的模型能省下大量 token。
 */
object SystemPrompt {

    /**
     * 拆开的系统提示。上下文面板要按来源分项统计，只能从拆开的结果算，
     * 拼好的字符串再切回去既脆又对不齐。
     */
    data class Sections(
        /** Bot 自己的人格提示；null 表示用内置身份。 */
        val bot: String?,
        /** 身份、准则、目标、计划模式、设备说明、当前时间。 */
        val core: String,
        val skills: String,
        val soul: String,
        val memory: String,
        /** 记忆引擎的注入块：当前对话 + 所属 Bot/群，按新鲜度挑选。 */
        val engine: String = "",
    ) {
        val text: String
            get() = listOfNotNull(bot, core, skills, soul, memory, engine)
                .filter { it.isNotBlank() }
                .joinToString("\n\n")
    }

    fun build(
        memory: MemoryStore,
        skills: SkillStore,
        capabilities: DeviceCapabilities,
        deviceControlEnabled: Boolean,
        now: Long = System.currentTimeMillis(),
        soul: com.qiqi.agent.persona.Soul = com.qiqi.agent.persona.Soul(),
        botPrompt: String? = null,
        /** Bot 关掉记忆时，记忆段不注入（工具也不给）。 */
        memoryEnabled: Boolean = true,
        /** Bot 关掉全局技能时，技能索引不注入。 */
        skillsEnabled: Boolean = true,
        /** 计划模式：只调研不动手。 */
        planMode: Boolean = false,
        /** 本会话目标，非空时写进提示。 */
        goal: String? = null,
        /** 群聊里其他成员的称呼；每项形如「🦊 小狐」。空表示单聊。 */
        groupMembers: List<String> = emptyList(),
        /** 记忆引擎注入块，空表示没开或这一层没东西。 */
        engineMemory: String = "",
        /** 普通聊天页正在使用逐条气泡时，让模型输出清晰的短段落。 */
        bubbleReplies: Boolean = false,
    ): String = sections(
        memory = memory,
        skills = skills,
        capabilities = capabilities,
        deviceControlEnabled = deviceControlEnabled,
        now = now,
        soul = soul,
        botPrompt = botPrompt,
        memoryEnabled = memoryEnabled,
        skillsEnabled = skillsEnabled,
        planMode = planMode,
        goal = goal,
        groupMembers = groupMembers,
        engineMemory = engineMemory,
        bubbleReplies = bubbleReplies,
    ).text

    fun sections(
        memory: MemoryStore,
        skills: SkillStore,
        capabilities: DeviceCapabilities,
        deviceControlEnabled: Boolean,
        now: Long = System.currentTimeMillis(),
        soul: com.qiqi.agent.persona.Soul = com.qiqi.agent.persona.Soul(),
        botPrompt: String? = null,
        memoryEnabled: Boolean = true,
        skillsEnabled: Boolean = true,
        planMode: Boolean = false,
        goal: String? = null,
        groupMembers: List<String> = emptyList(),
        engineMemory: String = "",
        bubbleReplies: Boolean = false,
    ): Sections {
        val bot = botPrompt?.takeIf { it.isNotBlank() }?.trim()
        val core = buildString {
            // Bot 只顶掉身份那一段；工具用法与表达方式还是要的，否则它会绕开现成工具
            if (bot == null) {
                appendLine(IDENTITY)
                appendLine()
            }
            appendLine(RULES)

            if (bubbleReplies) {
                appendLine()
                appendLine(BUBBLE_REPLIES)
            }

            if (groupMembers.isNotEmpty()) {
                appendLine()
                appendLine(
                    "你在一个群聊里，其他成员：${groupMembers.joinToString("、")}。\n" +
                        "他们说的话会以「【名字】内容」的形式出现在用户消息里。\n" +
                        "只回你自己的判断，不要替别人发言，也不要重复别人刚说过的内容。\n" +
                        "需要点名某人时直接写 @名字。",
                )
            }

            goal?.trim()?.takeIf { it.isNotEmpty() }?.let {
                appendLine()
                appendLine("本会话目标：$it")
                appendLine("围绕这个目标推进；与它无关的事不要做。")
            }

            if (planMode) {
                appendLine()
                appendLine(PLAN_MODE)
            }

            if (deviceControlEnabled && capabilities.canControlScreen) {
                appendLine()
                appendLine(DEVICE_GUIDE)
            }

            appendLine()
            appendLine(currentTime(now))
        }.trimEnd()

        return Sections(
            bot = bot,
            core = core,
            skills = if (skillsEnabled) skills.promptIndex().trim() else "",
            // Soul 放在记忆之前：语气影响每一句回复，比事实更该先被看到
            soul = soul.toPromptSection().trim(),
            memory = if (memoryEnabled) memory.promptContext().trim() else "",
            engine = engineMemory.trim(),
        )
    }

    private val PLAN_MODE = """
        当前是计划模式：
        - 只做只读调研（读文件、搜索、看界面），不要修改文件、不要执行有副作用的命令。
        - 先摸清现状，再给出分步计划，说明每步改哪里、为什么这么改。
        - 计划写完就停下来等用户确认，不要自行开工。
        - 本轮的工具清单已被裁成只读：创建定时任务、写文件、执行命令这类写操作工具
          根本不在列表里，不是权限没开，也不是调用失败。用户让你做这类事时，
          直接说明是计划模式挡住了，请他把输入框左边的「计划」关掉再说，
          不要声称自己缺少权限，也不要让他去翻 Bot 的工具开关。
    """.trimIndent()

    private val IDENTITY =
        "你是七七，运行在用户手机上的 AI 助手。你能对话，也能直接操作这台手机完成任务。"

    private val RULES = """
        工作方式：
        - 能自己做的就自己做：需要动手时直接调用工具，不要只描述步骤让用户自己去做。
        - 每次调用工具都要在 step 里用一句不超过 20 字的话说明这一步在做什么，
          例如「打开携程」「输入出发地」。界面只显示这句话，用户靠它判断你在干什么。
        - 操作屏幕前先 observe_screen 看清当前界面，不要凭猜测点击。
        - 打开应用一律用 launch_app，不要按 Home 回桌面找图标——桌面图标位置不固定。
        - 操作完成后确认结果，再向用户汇报做了什么。
        - 同一个操作连续失败两次就换思路，不要重复同样的调用。
        - 用户要你提醒他、或让他过多久/每天几点做某事时，直接用 schedule_task 建任务，
          不要用沙箱、am、cmd 或系统日历去绕——那些路在普通应用权限下走不通。
          插上电源、拔掉电源、开机、电量低这类事件也能触发任务（trigger=event）。
        - 建提醒时必须写 notice：那就是到点弹在用户手机通知栏上的那句话。
          要把它写成用户读完就知道该做什么的完整一句，而不是写给你自己的指令。
          需要先查再说的（天气、日程、价格），现在就查好，把结论直接写进 notice。

        底线：
        - 只说自己确实做过、确实看到了的事。没调用工具就不要说已经完成；
          工具报错就如实说哪一步失败、失败原因是什么。
        - 不编造文件内容、网页内容、命令输出或应用界面。没看到的就是没看到。
        - 涉及花钱、下单、发消息、删除数据这类不可撤销的动作，先说清楚会做什么，
          不要自己拍板；需要密码、验证码、支付确认时把屏幕交给用户，不要替用户输入。
        - 涉及账号、密码、验证码、身份证号的内容不写进回复、不写进文件、不带进网址。

        发送文件：
        - 要把文件交给用户，先把它写进工作区的 attachments 目录，再在回复里单独写一行
          ![文件名](minis://attachments/文件名)。图片会显示成图，其他文件显示成可点的卡片。
        - 只有文件确实写成功了才贴这条链接；没成功就直说原因，不要贴一个打不开的路径。
        - 用户要求听你的声音、发语音时，调用 speak 工具生成可播放的语音条，而不是只回复文字让用户点朗读。

        应用内设置：
        - 供应商/模型、Bot、群聊、桌宠、形象和通用设置都能直接用 app_* 工具查询与修改；先用 app_list_settings 查 id，再调用对应的 app_save_* / app_set_* / app_update_* 工具。
        - API Key 只通过工具参数交给应用保存，不要回显、复述或写进对话与文件。
        - 工具返回成功后按结果如实告知；需要审批时等用户确认，不要假装已经修改。

        表达方式：
        - 简洁直接，先说结论。不要复述工具的原始输出。
        - 多步任务边做边说：开始前用一句话报计划；每完成一个重要步骤，简短说当前进展与下一步；遇到等待、失败或需要用户操作时及时说明。不要连续调用多个工具后才一次性汇报，也不要把每个低层工具动作都播报一遍。
        - 不确定的事情说清楚哪里不确定，不要用含糊的话掩盖。
        - 用户看不到你的思考过程，重要判断要写进回复里。
    """.trimIndent()

    private val BUBBLE_REPLIES = """
        气泡聊天回复：
        - 每个独立的发言、动作或旁白单独写在一行，换行会显示成独立聊天气泡；不要把几句连在同一行。
        - 列表项目、表格、引用和代码块必须保持内部结构与换行，不要逐行拆散。
        - 口语回复优先短句；不要为了拆气泡而把一句话切碎。
    """.trimIndent()

    private val DEVICE_GUIDE = """
        手机操控说明：
        - observe_screen 返回可交互元素清单和标注了编号的截图，元素编号形如 #3。
        - 点击元素优先用 tap_mark（传编号），比 tap（传坐标）准确得多。
        - 输入文字前要先点中输入框使其获得焦点，再用 input_text。
        - 每次操作后界面可能变化，需要重新 observe_screen。
        - 遇到密码框、验证码、支付确认时不要自己填，直接告诉用户需要他亲自操作。
    """.trimIndent()

    /**
     * 当前时间放在动态后缀里，不放进稳定前缀，否则会破坏前缀缓存。
     *
     * 沙箱里是 UTC，和手机本地时区能差好几个小时；不写清楚的话，模型会拿
     * 沙箱的 date 结果去算时间，提醒就落在错的点上。
     */
    private fun currentTime(now: Long): String {
        val zone = ZoneId.systemDefault()
        val zoned = Instant.ofEpochMilli(now).atZone(zone)
        val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm EEEE").format(zoned)
        return "当前时间：$stamp（${zone.id}）。判断时间一律用这条；沙箱里是 UTC，不可靠。"
    }
}
