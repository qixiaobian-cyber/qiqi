package com.qiqi.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.qiqi.agent.data.Bot
import com.qiqi.agent.im.ImAccount
import com.qiqi.agent.im.ImChannel
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/**
 * 单个渠道的配置页。
 *
 * 密钥输入框用密码态、不回显已存的值：读出来再填回去等于把它摊在屏幕上，
 * 用户只需要「重新输入」这一条路径。留空表示不改动。
 */
@Composable
fun ImChannelScreen(
    channel: ImChannel,
    account: ImAccount?,
    /** 已存过密钥时为 true：重开页面不必重填也能直接启用。 */
    hasSecret: Boolean,
    bots: List<Bot>,
    token: String,
    secret: String,
    onDrafts: (String, String) -> Unit,
    onSave: (ImAccount, token: String?, secret: String?) -> Unit,
    onDisconnect: () -> Unit,
    /** QQ 支持官方扫码绑定，不用手填 AppID/Secret。 */
    onScan: () -> Unit,
    onBack: () -> Unit,
) {
    var accountId by remember(account?.accountId) { mutableStateOf(account?.accountId.orEmpty()) }
    var botId by remember(account?.botId) { mutableStateOf(account?.botId) }
    var enabled by remember(account?.enabled) { mutableStateOf(account?.enabled ?: false) }

    val needToken = channel == ImChannel.TELEGRAM
    val ready = channel.available && when (channel) {
        ImChannel.TELEGRAM -> token.isNotBlank() || hasSecret
        // 微信没有可手填的凭据：扫码拿到 bot_token 才算绑定完成
        ImChannel.WECHAT -> account?.accountId?.isNotBlank() == true || hasSecret
        else -> accountId.isNotBlank() && (secret.isNotBlank() || hasSecret)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(50),
                modifier = Modifier.size(38.dp).plainClick { onBack() },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    QiIcon(QiIcon.Back, size = 17.dp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            Text(channel.displayName, fontWeight = FontWeight.Medium, modifier = Modifier.align(Alignment.Center))
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(screenScroll("ImChannelScreen.kt:0"))
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!channel.available) {
                ImCard {
                    Text("暂不支持", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        when (channel) {
                            ImChannel.FEISHU ->
                                "飞书自建应用需要先在开发者后台创建应用并申请权限，" +
                                    "这部分还没接。"
                            else -> "这个渠道暂未实现。"
                        },
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                return@Column
            }

            ImCard {
                Text("凭据", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(8.dp))
                if (channel == ImChannel.QQ || channel == ImChannel.WECHAT) {
                    // 官方扫码通道：用户在 QQ 里选机器人，AppID/Secret 自动拿回来，
                    // 比手动去开放平台复制两份凭据稳得多
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                        shape = RoundedCornerShape(AppRadius.Medium),
                        modifier = Modifier
                            .fillMaxWidth()
                            .plainClick { onScan() },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("扫码绑定", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    if (channel == ImChannel.WECHAT) {
                                        "用微信扫一扫，自动填入凭据"
                                    } else {
                                        "用手机 QQ 选择机器人，自动填入凭据"
                                    },
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            QiIcon(
                                QiIcon.ChevronRight,
                                size = 15.dp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    if (channel == ImChannel.QQ) {
                        Text(
                            "或者手动填写",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
                when (channel) {
                    ImChannel.TELEGRAM -> {
                        ImSecretField(
                            value = token,
                            onChange = { onDrafts(it.trim(), secret) },
                            label = "Bot Token",
                            placeholder = "从 @BotFather 获取，如 123456:ABC-DEF…",
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "已保存的 Token 不会显示。要更换就重新输入，留空表示沿用原来的。",
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ImChannel.QQ -> {
                        ImPlainField(
                            value = accountId,
                            onChange = { accountId = it.trim().filter(Char::isDigit) },
                            label = "AppID",
                            placeholder = "QQ 开放平台的 AppID（纯数字）",
                        )
                        Spacer(Modifier.height(8.dp))
                        ImSecretField(
                            value = secret,
                            onChange = { onDrafts(token, it.trim()) },
                            label = "ClientSecret",
                            placeholder = "开放平台管理端生成的密钥",
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "需要在 q.qq.com 创建机器人并开通「群聊与单聊」事件订阅。" +
                                "单聊被动回复 60 分钟内最多 4 次。",
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ImChannel.WECHAT -> {
                        val bound = account?.accountId.orEmpty()
                        Text(
                            if (bound.isNotBlank()) "已绑定：$bound" else "还没有绑定微信",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "走腾讯官方的 iLink 机器人通道，扫码即可，不需要自己搭服务器。" +
                                "只支持单聊文字；微信只在你发消息后的 24 小时内允许回复。" +
                                "如果状态显示「接口接受但没有 message_id」，是腾讯侧的账号级下行限制，与本机无关。",
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> Unit
                }
            }

            ImCard {
                Text("绑定的 Bot", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "这个渠道收到的消息交给哪个身份回复。人格、记忆与 Soul 都跟着它走。",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                BotPicker(bots = bots, selected = botId, onSelect = { botId = it })
            }

            ImCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("启用接入", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            if (enabled) "正在保持连接" else "保存后不会自动连接",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                }
                if (account?.status?.isNotBlank() == true && account.enabled) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        account.status,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (account?.enabled == true) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(AppRadius.Large),
                    border = cardBorderStroke(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .plainClick { onDisconnect() },
                ) {
                    Box(modifier = Modifier.padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                        Text(
                            "断开并清除凭据",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            Surface(
                color = if (ready) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .plainClick(enabled = ready) {
                        onSave(
                            ImAccount(
                                channelId = channel.id,
                                accountId = accountId,
                                botId = botId,
                                enabled = enabled,
                                status = account?.status ?: "未配置",
                                updatedAt = System.currentTimeMillis(),
                            ),
                            token.takeIf { it.isNotBlank() },
                            secret.takeIf { it.isNotBlank() },
                        )
                    },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        "保存",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (ready) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

/** 无波纹点击，可禁用。 */
@Composable
private fun Modifier.plainClick(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier = this.then(
    Modifier.clickable(
        enabled = enabled,
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClick = onClick,
    )
)

@Composable
private fun BotPicker(bots: List<Bot>, selected: String?, onSelect: (String?) -> Unit) {
    Column {
        BotOption(
            title = "跟随当前 Bot",
            hint = "切换 Bot 时一起变",
            selected = selected == null,
            onClick = { onSelect(null) },
        )
        bots.forEach { bot ->
            BotOption(
                title = bot.name,
                hint = bot.signature,
                selected = selected == bot.id,
                onClick = { onSelect(bot.id) },
            )
        }
    }
}

@Composable
private fun BotOption(
    title: String,
    hint: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        color = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        },
        shape = RoundedCornerShape(AppRadius.Medium),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .plainClick(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 14.sp, fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal)
                if (hint.isNotBlank()) {
                    Text(
                        hint,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (selected) {
                QiIcon(QiIcon.Check, size = 15.dp, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun ImCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Large),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) { content() }
    }
}

@Composable
private fun ImSecretField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    placeholder: String,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, fontSize = 12.sp) },
        placeholder = { Text(placeholder, fontSize = 12.sp) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp),
        shape = RoundedCornerShape(AppRadius.Medium),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ImPlainField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    placeholder: String,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, fontSize = 12.sp) },
        placeholder = { Text(placeholder, fontSize = 12.sp) },
        singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp),
        shape = RoundedCornerShape(AppRadius.Medium),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}
