# 七七

本地运行的 AI 智能体 Android 客户端。模型直连你自己的 API Key，数据全在手机上，
不依赖任何官方服务器。

## 功能

**对话**
- 多供应商接入：OpenAI / Anthropic / Gemini 兼容协议，可自填 baseUrl 与接口路径
- 备用 Key 轮换：主 Key 遇到 401/403/429 自动切下一把
- 流式输出、思考过程展示、tok/s 与上下文用量
- 上下文超限拦截：先压缩、仍然发送、或取消
- 行内 Markdown（粗体、行内代码）
- 消息收藏、会话内查找、消息分支、会话重命名

**Bot 与群聊**
- 多个 Bot，各自独立的人格（Soul）、记忆、模型、语音、工具开关
- 每个 Bot 一条固定的「主对话」
- 群聊：把多个 Bot 拉进同一个会话，支持全员发言 / @指定 / 轮流三种编排
- 群聊里每个 Bot 按自己的模型和人设发言

**记忆**
- 分层记忆引擎：对话 / Bot / 群 / 全局四层，指数衰减 + 二元组去重检索
- 记忆图谱：同心圆分层可视化，可导出为单文件 HTML
- 旧 `MEMORY.md` 自动导入

**工具与扩展**
- MCP 接入：HTTP / stdio 两种传输，支持 OAuth 浏览器授权，内置市场
- 技能系统：`SKILL.md` 规范，模型按需加载
- 内置工具：文件读写、shell、浏览器、搜索、日程、日历、设备控制

**设备能力**
- 无障碍服务：读取界面、点击滑动输入（AI 副屏）
- 悬浮窗审批：模型操控其他 App 时在当前界面弹确认卡片
- 定时任务：一次性 / 每天 / 间隔 / 设备事件触发
- 桌宠、后台常驻、前台服务保活

**IM 接入**
- Telegram（Bot Token 长轮询）
- QQ（官方 WebSocket，支持扫码绑定）
- 微信（iLink Bot 扫码登录）
- 每个渠道可绑定不同 Bot 身份

**其他**
- 内置浏览器、文件阅读器（文本 / HTML / 图片）
- 沙箱终端：proot + Alpine，可跑 shell 与常用命令
- 本地备份与恢复（zip，含会话 / Bot / 记忆 / 工作区）
- 云端同步：可对接自建服务端，备份上云、跨设备恢复
- 语音播报（系统 TTS）
- 梦境复盘：每日按 Bot 分组自动整理 Soul 与记忆
- 深色模式、暖色主题、自绘图标

## 构建

需要 JDK 21、Android SDK（compileSdk 36）。

```bash
# 1. 配好 SDK 路径
echo "sdk.dir=/path/to/android-sdk" > local.properties

# 2. 编译
./gradlew :app:assembleDebug
```

产物在 `app/build/outputs/apk/debug/app-debug.apk`。

Release 包需要自己配签名：

```bash
./gradlew :app:assembleRelease
```

## 工程结构

```
app/          UI（Compose）、页面、ViewModel、IM 接入、任务调度
agent-core/   智能体循环、消息模型、工具注册表（纯 JVM）
provider/     OpenAI / Anthropic / Gemini 客户端与协议实现
tools/        内置工具实现
device/       无障碍服务、设备控制、日历、使用统计
mcp/          MCP 客户端、传输层、工具适配
skill/        技能加载
memory/       分层记忆引擎与图谱
sandbox/      proot 沙箱
```

`agent-core` 与 `provider` 是纯 JVM 模块，可以直接跑单元测试，不依赖 Android。

## 测试

```bash
./gradlew test
```

当前 952 个用例，覆盖消息排版、协议编解码、记忆检索、备份路径白名单、群聊编排、
MCP 事件解析等纯逻辑部分。UI 与设备能力无法在容器内验证。

## 隐私

- API Key 存在 Android EncryptedSharedPreferences，不进备份文件
- 对话、记忆、工作区都在应用私有目录，不上传
- 云端同步是可选功能，需要自己部署服务端（见 [qiqi-cloud](https://github.com/qixiaobian-cyber/qiqi-cloud)）
- 模型请求直接发给你配置的供应商，没有中间层

## 已知限制

- 群成员删到只剩一个时没有补人引导
- 微信 iLink 受官方账号级下行限制，部分回复可能送不达
- 阅读器不支持 Markdown 富文本渲染、PDF、代码高亮
- 云端 IM 托管目前只支持 Telegram

## 许可

MIT
