package com.qiqi.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.mcp.McpServerConfig
import java.util.UUID
import com.qiqi.agent.ui.theme.AppRadius

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun McpScreen(
    servers: List<McpServerConfig>,
    status: Map<String, String>,
    onBack: () -> Unit,
    onAdd: (McpServerConfig) -> Unit,
    onRemove: (String) -> Unit,
    onConnect: (String) -> Unit,
) {
    var tab by remember { mutableStateOf(0) }
    var showAdd by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = androidx.compose.foundation.shape.CircleShape,
                    modifier = Modifier.size(38.dp).clickable(onClick = onBack),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        QiIcon(QiIcon.Back, size = 17.dp, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
                Text(
                    "MCP 服务器",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.width(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    listOf("服务器" to 0, "市场" to 1).forEach { (label, index) ->
                        FilterChip(
                            selected = tab == index,
                            onClick = { tab = index },
                            label = { Text(label, fontSize = 12.sp) },
                            modifier = Modifier.padding(end = 4.dp),
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = androidx.compose.foundation.shape.CircleShape,
                    modifier = Modifier.size(38.dp).clickable { showAdd = true },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        QiIcon(QiIcon.Plus, size = 20.dp)
                    }
                }
            }
        },
    ) { padding ->
        when (tab) {
            0 -> ServerList(
                servers = servers,
                status = status,
                padding = padding,
                onConnect = onConnect,
                onRemove = onRemove,
            )
            1 -> MarketScreen(
                onAdd = { config -> onAdd(config) },
                onConnect = onConnect,
                onSystemClick = { tab = 0 },
                padding = padding,
            )
        }
    }

    if (showAdd) {
        AddMcpSheet(
            onDismiss = { showAdd = false },
            onConfirm = { config ->
                onAdd(config)
                showAdd = false
            },
        )
    }
}

@Composable
private fun ServerList(
    servers: List<McpServerConfig>,
    status: Map<String, String>,
    padding: androidx.compose.foundation.layout.PaddingValues,
    onConnect: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    if (servers.isEmpty()) {
        EmptyState(
            icon = QiIcon.Cloud,
            title = "还没有 MCP 服务器",
            hint = "接入 MCP 后，七七能调用外部工具，比如查资料、读文档、操作第三方服务。",
            modifier = Modifier.fillMaxSize().padding(padding),
        )
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(servers, key = { it.id }) { server ->
                McpCard(
                    server = server,
                    status = status[server.id],
                    onConnect = { onConnect(server.id) },
                    onRemove = { onRemove(server.id) },
                )
            }
        }
    }
}

@Composable
private fun McpCard(
    server: McpServerConfig,
    status: String?,
    onConnect: () -> Unit,
    onRemove: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(AppRadius.Medium),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(server.name, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = if (server.isHttp) server.url else server.command.joinToString(" "),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                TextButton(onClick = onConnect) { Text("连接", fontSize = 12.sp) }
                TextButton(onClick = onRemove) {
                    Text("删除", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
            }
            status?.let {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = it,
                    color = if (it.startsWith("已连接") || it.startsWith("等待")) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error,
                )
            }
            if (server.authType == "oauth") {
                Spacer(Modifier.height(4.dp))
                Text(
                    "OAuth 认证",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

// ---------- 市场 ----------

/** 市场条目：名称、描述、连接方式。 */
data class MarketEntry(
    val id: String,
    val name: String,
    val description: String,
    /** none / system / token / apikey / oauth */
    val authType: String,
    /** 直接生成的配置，token/apikey 类用。 */
    val config: McpServerConfig? = null,
    /** 系统权限类：连接时触发权限请求。 */
    val systemAction: (() -> Unit)? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MarketScreen(
    onAdd: (McpServerConfig) -> Unit,
    onConnect: (String) -> Unit,
    onSystemClick: () -> Unit,
    padding: androidx.compose.foundation.layout.PaddingValues,
) {
    val entries = remember {
        listOf(
            // ── 安卓系统工具 ──
            MarketEntry("android_alarm", "闹钟和计时器", "设置闹钟、倒计时、秒表", "system"),
            MarketEntry("android_usage", "安卓使用时间", "查看各应用使用时长", "system"),
            MarketEntry("android_calendar", "安卓日历", "读写系统日历事件", "system"),
            MarketEntry("android_contacts", "通讯录", "搜索联系人、拨打电话", "system"),
            MarketEntry("android_files", "安卓文件系统", "读写本机文件", "system"),
            // ── 魔搭 MCP 广场（Hosted，HTTP 远程）──
            MarketEntry(
                "amap", "高德地图", "地理编码、路径规划、POI 搜索",
                "token",
                McpServerConfig(
                    id = "mkt_amap", name = "高德地图",
                    url = "https://mcp.modelscope.cn/mcp/amap/mcp",
                ),
            ),
            MarketEntry(
                "12306", "12306 车票查询", "查火车票余票与时刻表",
                "token",
                McpServerConfig(
                    id = "mkt_12306", name = "12306 车票查询",
                    url = "https://mcp.modelscope.cn/mcp/Joooook/12306-mcp/mcp",
                ),
            ),
            MarketEntry(
                "mcpon McD", "麦当劳 MCP", "麦乐送点餐、积分兑换、活动日历",
                "token",
                McpServerConfig(
                    id = "mkt_mcd", name = "麦当劳 MCP",
                    url = "https://mcp.modelscope.cn/mcp/mcd/mcp",
                ),
            ),
            MarketEntry(
                "bing_search", "必应搜索中文", "通过必应获取搜索结果",
                "token",
                McpServerConfig(
                    id = "mkt_bing", name = "必应搜索中文",
                    url = "https://mcp.modelscope.cn/mcp/slcatwujian/bing-search/mcp",
                ),
            ),
            MarketEntry(
                "didi_flights", "飞常准 Aviation", "航班信息、天气、航班舒适度",
                "token",
                McpServerConfig(
                    id = "mkt_variflight", name = "飞常准 Aviation",
                    url = "https://mcp.modelscope.cn/mcp/variflight-ai/aviation/mcp",
                ),
            ),
            MarketEntry(
                "chatppt", "ChatPPT", "智能 PPT 生成与编辑",
                "token",
                McpServerConfig(
                    id = "mkt_chatppt", name = "ChatPPT",
                    url = "https://mcp.modelscope.cn/mcp/BIYOO/chatppt-mcp/mcp",
                ),
            ),
            MarketEntry(
                "douyin", "抖音小助手", "抖音无水印视频、文案提取",
                "token",
                McpServerConfig(
                    id = "mkt_douyin", name = "抖音小助手",
                    url = "https://mcp.modelscope.cn/mcp/zephyr/douyin-mcp-server/mcp",
                ),
            ),
            MarketEntry(
                "antv_chart", "可视化图表", "用 @antvis 生成 25+ 种图表",
                "token",
                McpServerConfig(
                    id = "mkt_antv", name = "可视化图表",
                    url = "https://mcp.modelscope.cn/mcp/antvis/chart/mcp",
                ),
            ),
            MarketEntry(
                "jina_ai", "Jina AI 搜索", "Jina AI 搜索基础 API",
                "token",
                McpServerConfig(
                    id = "mkt_jina", name = "Jina AI 搜索",
                    url = "https://mcp.modelscope.cn/mcp/PsychArch/jina-ai-mcp/mcp",
                ),
            ),
            MarketEntry(
                "supabase", "Supabase", "连接 Supabase 项目到 MCP 客户端",
                "token",
                McpServerConfig(
                    id = "mkt_supabase", name = "Supabase",
                    url = "https://mcp.modelscope.cn/mcp/supabase-community/supabase-mcp/mcp",
                ),
            ),
            MarketEntry(
                "memos", "MemOS 记忆操作系统", "AI 长期记忆管理",
                "token",
                McpServerConfig(
                    id = "mkt_memos", name = "MemOS 记忆操作系统",
                    url = "https://mcp.modelscope.cn/mcp/MemTensor/memos/mcp",
                ),
            ),
            MarketEntry(
                "modelscope_img", "ModelScope 图像生成", "用 ModelScope 模型做文本到图像",
                "token",
                McpServerConfig(
                    id = "mkt_ms_img", name = "ModelScope 图像生成",
                    url = "https://mcp.modelscope.cn/mcp/modelscope/image-generation/mcp",
                ),
            ),
            MarketEntry(
                "tianyancha", "天眼查", "企业工商、股权穿透、风险诉讼",
                "token",
                McpServerConfig(
                    id = "mkt_tyc", name = "天眼查",
                    url = "https://mcp.modelscope.cn/mcp/TianYanCha/tianyancha/mcp",
                ),
            ),
            MarketEntry(
                "ths_legal", "同花顺法律 AI", "法律法规、案例文书、法条检索",
                "token",
                McpServerConfig(
                    id = "mkt_ths_legal", name = "同花顺法律 AI",
                    url = "https://mcp.modelscope.cn/mcp/ths/legal/mcp",
                ),
            ),
            MarketEntry(
                "dingtalk_ms", "钉钉 MCP", "钉钉官方 MCP，消息与审批",
                "token",
                McpServerConfig(
                    id = "mkt_dingtalk", name = "钉钉 MCP",
                    url = "https://mcp.modelscope.cn/mcp/open-dingtalk/dingtalk/mcp",
                ),
            ),
            // ── 阿里云百炼（One Key，需要百炼 API Key）──
            MarketEntry(
                "bailian_cue", "Cue 全能解析助手", "URL 与多格式文件解析为 Markdown/JSON",
                "apikey",
                McpServerConfig(
                    id = "mkt_cue", name = "Cue 全能解析助手",
                    url = "https://dashscope.aliyuncs.com/api/v1/mcp/cue/stream",
                ),
            ),
            MarketEntry(
                "bailian_hk_stock", "慧选牛牛 · 港股", "港股日线、财报比率、公司事件",
                "apikey",
                McpServerConfig(
                    id = "mkt_hk_stock", name = "慧选牛牛 · 港股",
                    url = "https://dashscope.aliyuncs.com/api/v1/mcp/hk-stock/stream",
                ),
            ),
            MarketEntry(
                "bailian_us_stock", "慧选牛牛 · 美股", "美股日线、财报比率",
                "apikey",
                McpServerConfig(
                    id = "mkt_us_stock", name = "慧选牛牛 · 美股",
                    url = "https://dashscope.aliyuncs.com/api/v1/mcp/us-stock/stream",
                ),
            ),
            MarketEntry(
                "bailian_music", "音乐搜索服务", "正版音乐播放资源获取",
                "apikey",
                McpServerConfig(
                    id = "mkt_music", name = "音乐搜索服务",
                    url = "https://dashscope.aliyuncs.com/api/v1/mcp/music/stream",
                ),
            ),
            MarketEntry(
                "bailian_trademark", "中知标源 · 商标检索", "中国商标、国际商标、以图搜图",
                "apikey",
                McpServerConfig(
                    id = "mkt_trademark", name = "中知标源 · 商标检索",
                    url = "https://dashscope.aliyuncs.com/api/v1/mcp/trademark/stream",
                ),
            ),
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(entries, key = { it.id }) { entry ->
            MarketCard(
                entry = entry,
                onConnect = {
                    when (entry.authType) {
                        "system" -> onSystemClick()
                        else -> {
                            entry.config?.let { config ->
                                onAdd(config)
                                onConnect(config.id)
                            }
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun MarketCard(
    entry: MarketEntry,
    onConnect: () -> Unit,
) {
    val authLabel = when (entry.authType) {
        "system" -> "系统权限"
        "token" -> "Token"
        "apikey" -> "API Key"
        "oauth" -> "OAuth 登录"
        else -> "无需认证"
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(AppRadius.Medium),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(AppRadius.Small)),
                contentAlignment = Alignment.Center,
            ) {
                QiIcon(
                    icon = when (entry.authType) {
                        "system" -> QiIcon.Gear
                        "oauth" -> QiIcon.Shield
                        else -> QiIcon.Cloud
                    },
                    size = 20.dp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.name, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                Spacer(Modifier.height(2.dp))
                Text(
                    entry.description,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    authLabel,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = RoundedCornerShape(AppRadius.Small),
                modifier = Modifier.height(32.dp),
            ) {
                TextButton(onClick = onConnect) {
                    Text("连接", fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
    }
}

// ---------- 添加面板（底部弹出） ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddMcpSheet(
    onDismiss: () -> Unit,
    onConfirm: (McpServerConfig) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var transport by remember { mutableStateOf("http") }
    var url by remember { mutableStateOf("") }
    var command by remember { mutableStateOf("") }
    var env by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var headers by remember { mutableStateOf("") }
    var useOAuth by remember { mutableStateOf(false) }
    var authUrl by remember { mutableStateOf("") }
    var tokenUrl by remember { mutableStateOf("") }
    var clientId by remember { mutableStateOf("") }
    var clientSecret by remember { mutableStateOf("") }
    var scope by remember { mutableStateOf("") }

    val sheetState = rememberModalBottomSheetState()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
        ) {
            Text("添加 MCP", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))

            // 传输方式
            Text("传输类型", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                listOf("http" to "远程 HTTP", "stdio" to "本地命令").forEach { (value, label) ->
                    FilterChip(
                        selected = transport == value,
                        onClick = { transport = value },
                        label = { Text(label, fontSize = 12.sp) },
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))

            // 名称
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text("名称") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))

            if (transport == "http") {
                OutlinedTextField(
                    value = url, onValueChange = { url = it },
                    label = { Text("服务器地址") },
                    placeholder = { Text("https://mcp.example.com/mcp") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
            } else {
                OutlinedTextField(
                    value = command, onValueChange = { command = it },
                    label = { Text("启动命令") },
                    placeholder = { Text("npx -y @modelcontextprotocol/server-filesystem /data") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = env, onValueChange = { env = it },
                    label = { Text("环境变量（可选）") },
                    placeholder = { Text("一行一个 KEY=VALUE") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                )
            }
            Spacer(Modifier.height(8.dp))

            // 自定义请求头
            Text("自定义请求头", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(
                "一行一个「Key: 值」，例如 X-Api-Key: xxx、Cookie: session=...",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = headers, onValueChange = { headers = it },
                placeholder = { Text("X-Api-Key: xxx") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            )
            Spacer(Modifier.height(8.dp))

            // OAuth
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("OAuth 认证", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "用于需要浏览器登录授权的远程 MCP 服务",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = useOAuth, onCheckedChange = { useOAuth = it })
            }

            if (useOAuth) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = authUrl, onValueChange = { authUrl = it },
                    label = { Text("授权地址") },
                    placeholder = { Text("https://auth.example.com/authorize") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = tokenUrl, onValueChange = { tokenUrl = it },
                    label = { Text("Token 地址") },
                    placeholder = { Text("https://auth.example.com/token") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = clientId, onValueChange = { clientId = it },
                        label = { Text("Client ID") },
                        singleLine = true, modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = clientSecret, onValueChange = { clientSecret = it },
                        label = { Text("Client Secret") },
                        singleLine = true, modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = scope, onValueChange = { scope = it },
                    label = { Text("Scope（可选）") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "回调地址固定为 qiqi://mcp/callback。授权时浏览器会打开，授权完成后自动回来。",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (!useOAuth && token.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = token, onValueChange = { token = it },
                    label = { Text("Token（可选）") },
                    placeholder = { Text("会作为 Authorization: Bearer 发送") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(20.dp))
            Surface(
                color = if (name.isNotBlank() && (url.isNotBlank() || command.isNotBlank())) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(AppRadius.Medium),
                modifier = Modifier.fillMaxWidth().height(44.dp),
            ) {
                TextButton(
                    onClick = {
                        val headersMap = parseHeaders(headers)
                        if (token.isNotBlank() && !useOAuth) {
                            headersMap["Authorization"] = "Bearer $token"
                        }
                        val envMap = env.lineSequence().map { line ->
                            val t = line.trim()
                            if (t.isEmpty()) return@map null
                            val i = t.indexOf('=')
                            if (i <= 0) return@map null
                            t.substring(0, i).trim() to t.substring(i + 1).trim()
                        }.filterNotNull().toMap()
                        val config = if (transport == "http") {
                            McpServerConfig(
                                id = UUID.randomUUID().toString(),
                                name = name.ifBlank { "MCP 服务器" },
                                url = url.trim(),
                                headers = headersMap,
                                authType = if (useOAuth) "oauth" else "none",
                                authUrl = authUrl.trim(),
                                tokenUrl = tokenUrl.trim(),
                                clientId = clientId.trim(),
                                clientSecret = clientSecret.trim(),
                                scope = scope.trim(),
                            )
                        } else {
                            McpServerConfig(
                                id = UUID.randomUUID().toString(),
                                name = name.ifBlank { "MCP 服务器" },
                                command = command.trim().split(Regex("\\s+")).filter { it.isNotEmpty() },
                                env = envMap,
                            )
                        }
                        onConfirm(config)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "保存",
                        fontSize = 15.sp,
                        color = if (name.isNotBlank() && (url.isNotBlank() || command.isNotBlank())) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,

                    )
                }
            }
        }
    }
}

private fun parseHeaders(raw: String): LinkedHashMap<String, String> {
    if (raw.isBlank()) return linkedMapOf()
    val result = linkedMapOf<String, String>()
    raw.lineSequence().forEach { line ->
        val t = line.trim()
        if (t.isEmpty()) return@forEach
        val i = t.indexOf(':')
        if (i <= 0) return@forEach
        val k = t.substring(0, i).trim()
        val v = t.substring(i + 1).trim()
        if (k.isNotEmpty()) result[k] = v
    }
    return result
}
