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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.data.CloudAccount
import com.qiqi.agent.data.CloudSyncMeta
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/**
 * 云端同步：账号 + 备份上云。
 *
 * 服务器地址由用户自己填（自己的云主机），不预置任何官方域名。
 */
@Composable
fun CloudSyncScreen(
    account: CloudAccount?,
    meta: CloudSyncMeta?,
    busy: Boolean,
    message: String?,
    email: String,
    password: String,
    code: String,
    onDrafts: (String, String, String) -> Unit,
    onSendCode: (String) -> Unit,
    onRegister: (String, String, String) -> Unit,
    onLogin: (String, String) -> Unit,
    onLogout: () -> Unit,
    onPush: () -> Unit,
    onPull: () -> Unit,
    onBack: () -> Unit,
) {
    // 发码后 60 秒冷却
    var cooldown by remember { mutableStateOf(0) }

    LaunchedEffect(cooldown) {
        if (cooldown > 0) {
            kotlinx.coroutines.delay(1_000)
            cooldown -= 1
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        BotHubPageHeader(title = "云备份", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(screenScroll("CloudSyncScreen.kt:0"))
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (account == null) {
                Text(
                    "云备份需要登录账号，登录后名字与头像也会跟着账号走。",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { onDrafts(it, password, code) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(AppRadius.Medium),
                    placeholder = { Text("邮箱", fontSize = 14.sp) },
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { onDrafts(email, it, code) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(AppRadius.Medium),
                    placeholder = { Text("密码（至少 6 位）", fontSize = 14.sp) },
                    visualTransformation = PasswordVisualTransformation(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { onDrafts(email, password, it.trim()) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        enabled = !busy,
                        shape = RoundedCornerShape(AppRadius.Medium),
                        placeholder = { Text("邮箱验证码（注册用）", fontSize = 14.sp) },
                    )
                    TextButton(
                        onClick = { onSendCode(email); cooldown = 60 },
                        enabled = !busy && email.isNotBlank() && cooldown == 0,
                    ) {
                        Text(if (cooldown > 0) "${cooldown}s" else "发送", fontSize = 13.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.onSurface,
                        shape = RoundedCornerShape(AppRadius.Large),
                        modifier = Modifier.weight(1f),
                    ) {
                        TextButton(
                            onClick = { onLogin(email, password) },
                            enabled = !busy && email.isNotBlank() && password.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("登录", color = MaterialTheme.colorScheme.surface, fontSize = 14.sp)
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(AppRadius.Large),
                        border = cardBorderStroke(),
                        modifier = Modifier.weight(1f),
                    ) {
                        TextButton(
                            onClick = { onRegister(email, password, code) },
                            enabled = !busy && email.isNotBlank() && password.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("注册", fontSize = 14.sp)
                        }
                    }
                }
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(AppRadius.Large),
                    border = cardBorderStroke(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(account.email, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "已登录 · ID ${account.userId.take(8)}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        val metaText = if (meta == null) "云端还没有备份"
                        else "云端版本 v${meta.version} · ${formatCloudSize(meta.size)}"
                        Text(metaText, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (account.quotaBytes > 0) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "已用 ${formatCloudSize(account.usedBytes)} / " +
                                    "${formatCloudSize(account.quotaBytes)}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.onSurface,
                        shape = RoundedCornerShape(AppRadius.Large),
                        modifier = Modifier.weight(1f),
                    ) {
                        TextButton(
                            onClick = onPush,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("上传备份", color = MaterialTheme.colorScheme.surface, fontSize = 14.sp)
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(AppRadius.Large),
                        border = cardBorderStroke(),
                        modifier = Modifier.weight(1f),
                    ) {
                        TextButton(
                            onClick = onPull,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("从云端恢复", fontSize = 14.sp)
                        }
                    }
                }
                TextButton(onClick = onLogout, enabled = !busy) {
                    Text("退出登录", fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
                }
            }

            message?.let {
                Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                "上传的是「备份与恢复」里同一份 zip：会话、Bot 配置、记忆、工作区。API Key 不进备份。",
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun formatCloudSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
    bytes >= 1024 -> "%.1f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}
