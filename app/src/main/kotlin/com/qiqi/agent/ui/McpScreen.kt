package com.qiqi.agent.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.mcp.McpServerConfig
import java.util.UUID
import com.qiqi.agent.ui.theme.AppRadius

// ---------- 添加面板（底部弹出） ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddMcpSheet(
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
    val isHttp = transport == "http"
    val ready = name.isNotBlank() && (if (isHttp) url.isNotBlank() else command.isNotBlank())

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 720.dp)
                .verticalScroll(screenScroll("McpScreen:add-sheet"))
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
        ) {
            Text("添加 MCP", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                if (isHttp) "连接一个远程 HTTP 服务" else "在手机里启动一个本地命令行服务",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))

            // 传输类型：两段式选择，选中后立即切到对应字段
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                McpTypeChip("远程 HTTP", isHttp) { transport = "http" }
                McpTypeChip("本地命令", !isHttp) { transport = "stdio" }
            }
            Spacer(Modifier.height(16.dp))

            McpField("名称", name, { name = it }, "例如：DeepWiki")
            Spacer(Modifier.height(10.dp))

            if (isHttp) {
                McpField("服务器地址", url, { url = it }, "https://mcp.example.com/mcp")
                Spacer(Modifier.height(10.dp))

                McpNote("自定义请求头 · 一行一个「Key: 值」，例如 X-Api-Key: xxx")
                McpMultiline("请求头", headers, { headers = it }, "X-Api-Key: xxx", 56.dp)
                Spacer(Modifier.height(10.dp))

                McpField("Token（可选）", token, { token = it }, "会作为 Authorization: Bearer 发送", secret = true)
                Spacer(Modifier.height(14.dp))

                McpSwitchRow("OAuth 认证", "用于需要浏览器登录授权的远程服务", useOAuth) { useOAuth = it }
                if (useOAuth) {
                    Spacer(Modifier.height(8.dp))
                    McpField("授权地址", authUrl, { authUrl = it }, "https://auth.example.com/authorize")
                    Spacer(Modifier.height(8.dp))
                    McpField("Token 地址", tokenUrl, { tokenUrl = it }, "https://auth.example.com/token")
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            McpField("Client ID", clientId, { clientId = it }, "")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            McpField("Client Secret", clientSecret, { clientSecret = it }, "", secret = true)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    McpField("Scope（可选）", scope, { scope = it }, "")
                    Spacer(Modifier.height(6.dp))
                    McpNote("回调地址固定为 qiqi://mcp/callback。授权时浏览器会打开，授权完成后自动回来。")
                }
            } else {
                McpField("启动命令", command, { command = it }, "npx -y @modelcontextprotocol/server-filesystem /data")
                Spacer(Modifier.height(10.dp))
                McpNote("环境变量 · 一行一个 KEY=VALUE")
                McpMultiline("环境变量", env, { env = it }, "KEY=VALUE", 56.dp)
                Spacer(Modifier.height(6.dp))
                McpNote("本地命令会在手机上直接启动进程，只添加你信任的服务。")
            }

            Spacer(Modifier.height(20.dp))
            Surface(
                color = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(AppRadius.Medium),
                modifier = Modifier.fillMaxWidth().height(46.dp)
                    .clickable(enabled = ready) {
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
                        val config = if (isHttp) {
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
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        "保存",
                        fontSize = 15.sp,
                        color = if (ready) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun McpTypeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(50),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            label,
            fontSize = 13.sp,
            color = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
        )
    }
}

@Composable
private fun McpNote(text: String) {
    Text(text, fontSize = 11.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun McpSwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun McpField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    secret: Boolean = false,
) {
    // 切换传输方式后字段占位复用；按字段名重建本地缓冲，避免 URL 与命令互相顶值。
    var buffer by remember(label) { mutableStateOf(value) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        OutlinedTextField(
            value = buffer,
            onValueChange = {
                buffer = it
                onChange(it)
            },
            placeholder = { if (buffer.isEmpty() && placeholder.isNotBlank()) Text(placeholder, fontSize = 12.sp) },
            singleLine = true,
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun McpMultiline(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    minHeight: androidx.compose.ui.unit.Dp,
) {
    var buffer by remember(label) { mutableStateOf(value) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        OutlinedTextField(
            value = buffer,
            onValueChange = {
                buffer = it
                onChange(it)
            },
            placeholder = { if (buffer.isEmpty()) Text(placeholder, fontSize = 12.sp) },
            modifier = Modifier.fillMaxWidth().heightIn(min = minHeight),
        )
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
