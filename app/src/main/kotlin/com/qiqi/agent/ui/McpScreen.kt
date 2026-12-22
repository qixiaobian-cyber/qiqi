package com.qiqi.agent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
