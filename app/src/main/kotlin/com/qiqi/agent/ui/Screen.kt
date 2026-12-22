package com.qiqi.agent.ui

/**
 * 页面栈。栈底永远是 [Chat]，返回即 pop。
 *
 * 会话列表不在这里——它是聊天页左侧滑出的抽屉，不是独立页面。
 */
sealed interface Screen {
    /** 聊天页，应用主界面。会话列表是它左侧滑出的抽屉，不是独立页面。 */
    data object Chat : Screen

    data object Settings : Screen

    data object AccountCenter : Screen

    data object ProfileInfo : Screen

    /** 搜索对话与消息。从抽屉右上角进入。 */
    data object Search : Screen

    /** 收藏的消息。 */
    data object Favorites : Screen

    /** 沙箱终端：逐条执行命令并看输出。 */
    data object Terminal : Screen

    /** 记忆引擎：按层查看与删除记忆。 */
    data object MemoryEngine : Screen

    /** 记忆图谱：按层分环的同心圆视图。 */
    data object MemoryGraph : Screen

    /** 备份与恢复。 */
    data object Backup : Screen

    /** 云端同步：账号 + 备份上云。 */
    data object CloudSync : Screen

    /** 内置文件阅读器。 */
    data object FileViewer : Screen

    data object Providers : Screen

    data object Mcp : Screen

    /** MCP 应用详情：说明、文档、登录方式与输入框。 */
    data class McpApp(val appId: String) : Screen

    /** 定时任务管理。 */
    data object Tasks : Screen

    /** 语音播报设置。 */
    data object Voice : Screen

    /** 语音识别（听写）设置。 */
    data object Speech : Screen

    /** 技能管理。 */
    data object Skills : Screen

    /** 选择模型。从输入栏点模型名进入。 */

    /** 默认模型：按用途分工的模型列表。 */
    data object ModelRoles : Screen

    /** Bots 管理：多个人格的列表。 */
    data object Bots : Screen

    /** 群聊管理：邀请多个 Bot 进同一个对话。 */
    data object Groups : Screen

    /** Bot 基础设置。[botId] 为空表示新建。 */
    data class BotEditor(val botId: String?) : Screen

    /** Bot 设置总页：基础设置、进化、记忆、Soul、语音、工具、MCP、技能、分享。 */
    data class BotSettings(val botId: String) : Screen

    /** Bot 详情页：头像、动态、审批、定时、记忆四个页签。 */
    data class BotProfile(val botId: String) : Screen

    /** 形象：换头像、画新形象、绑定视频。 */
    data class BotLook(val botId: String) : Screen

    /** 为某个 Bot 选主对话。 */
    data class BotMainSession(val botId: String) : Screen

    data class BotEvolve(val botId: String) : Screen

    data class BotMemory(val botId: String) : Screen

    data class BotSoul(val botId: String) : Screen

    data class BotVoice(val botId: String) : Screen

    data class BotTools(val botId: String) : Screen

    data class BotMcp(val botId: String) : Screen

    data class BotSkills(val botId: String) : Screen

    /** 生命：主动消息的时间与次数。 */
    data class BotLife(val botId: String) : Screen

    /** 为某个用途挑模型。 */
    data class ModelRolePicker(val role: com.qiqi.agent.data.ModelRole) : Screen

    /** 工作区文件浏览。 */
    data object Workspace : Screen

    /** 音频播放页。 */
    data object AudioPlayer : Screen

    /** 人格画像。 */
    data object Soul : Screen

    /** 搜索服务配置。 */
    data object SearchService : Screen

    /** 长期记忆管理。 */
    data object Memory : Screen

    /** 使用统计。 */
    data object Stats : Screen

    /** 环境变量配置。 */
    data object Env : Screen

    /** 外观设置。 */
    data object Appearance : Screen

    /** 通用设置：上下文长度、预算与交互开关。 */
    data object General : Screen

    /** 浏览器设置：搜索引擎与用户代理。 */
    data object BrowserSettings : Screen

    /** 内置浏览器面板：显示模型打开的网页，也可以自己输网址。 */
    data object Browser : Screen

    /** 浏览器的标签页列表。 */
    data object BrowserTabs : Screen

    /** 浏览器书签。 */
    data object BrowserBookmarks : Screen

    /** 浏览器历史记录。 */
    data object BrowserHistory : Screen

    /** 关于与反馈。 */
    data object About : Screen

    /** 聊天背景设置。 */
    data object ChatBackground : Screen

    /** 后台运行诊断：通知、精确定时、电池优化与厂商自启动入口。 */
    data object BackgroundRun : Screen

    /** 手机控制：无障碍、副屏与 Bot 工具开关。 */
    data object PhoneControl : Screen

    /** 桌宠配置。 */
    data object Pet : Screen

    /** IM 接入：Telegram / QQ 等渠道的配置入口。 */
    data object Im : Screen

    /** 单个 IM 渠道的配置。 */
    data class ImChannel(val channelId: String) : Screen

    /** QQ 扫码绑定等待页。 */
    data object QqScan : Screen

    /** 微信扫码绑定页。 */
    data object WeChatScan : Screen
}
