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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.im.ImAccount
import com.qiqi.agent.im.ImChannel
import com.qiqi.agent.im.ImState
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/**
 * IM 接入总览。
 *
 * 只列渠道与状态，具体配置进二级页。未实现的渠道仍然显示，但点进去只有说明，
 * 不做成假开关——假装能连比直接说不支持更糟。
 */
@Composable
fun ImScreen(
    state: ImState,
    cloudImOn: Boolean,
    cloudImBusy: Boolean,
    cloudImMessage: String?,
    onEnableCloud: () -> Unit,
    onDisableCloud: () -> Unit,
    onOpen: (ImChannel) -> Unit,
    onBack: () -> Unit,
) {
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
                modifier = Modifier.size(38.dp).plainClick(onBack),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    QiIcon(QiIcon.Back, size = 17.dp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            Text("IM 接入", fontWeight = FontWeight.Medium, modifier = Modifier.align(Alignment.Center))
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 4.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(AppRadius.Large),
                border = cardBorderStroke(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    ImChannel.entries.forEachIndexed { index, channel ->
                        if (index > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 64.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            )
                        }
                        ImChannelRow(
                            channel = channel,
                            account = state.account(channel.id),
                            onClick = { onOpen(channel) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "接入后，别人在 IM 里发来的消息会交给绑定的 Bot 处理，回复发回原会话。" +
                    "聊天记录会同步到 App，可以正常翻看与搜索。",
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            Spacer(Modifier.height(16.dp))
            Text(
                "云端托管",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
            )
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(AppRadius.Large),
                border = cardBorderStroke(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Telegram 云端托管", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                if (cloudImOn) "服务器替你保持连接，手机锁屏也能回"
                                else "交给服务器长轮询，不用一直开着 App",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = cloudImOn,
                            enabled = !cloudImBusy,
                            onCheckedChange = { on -> if (on) onEnableCloud() else onDisableCloud() },
                        )
                    }
                    cloudImMessage?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "开启前需要：①「云端同步」已登录；② Telegram 渠道已填 Bot Token；③ 配置好可用模型。",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun ImChannelRow(
    channel: ImChannel,
    account: ImAccount?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .plainClick(onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(44.dp), contentAlignment = Alignment.CenterStart) {
            ImChannelGlyph(channel, connected = account?.enabled == true)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(channel.displayName, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(3.dp))
            Text(
                subtitleFor(channel, account),
                fontSize = 13.sp,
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

private fun subtitleFor(channel: ImChannel, account: ImAccount?): String = when {
    !channel.available -> "暂不支持"
    account == null || !account.enabled -> "未配置"
    else -> account.status.ifBlank { "已启用" }
}

/** 无波纹点击。 */
@Composable
private fun Modifier.plainClick(onClick: () -> Unit): Modifier = this.rowPress(onClick)

/** 渠道标识。用简单几何图形拼出可辨认的轮廓，不引第三方图标资源。 */
@Composable
private fun ImChannelGlyph(channel: ImChannel, connected: Boolean) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val icon = when (channel) {
        ImChannel.TELEGRAM -> QiIcon.Mic
        ImChannel.QQ -> QiIcon.Chat
        ImChannel.WECHAT -> QiIcon.Heart
        ImChannel.FEISHU -> QiIcon.Cloud
    }
    Box(contentAlignment = Alignment.Center) {
        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape) {
            Box(modifier = Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                QiIcon(icon, size = 18.dp, color = color)
            }
        }
        // 右下角状态点：已启用才点亮，避免"未配置"被误看成已连接
        Box(
            modifier = Modifier
                .size(34.dp)
                .padding(2.dp),
            contentAlignment = Alignment.BottomEnd,
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(
                        color = when {
                            !channel.available -> MaterialTheme.colorScheme.outlineVariant
                            connected -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.outline
                        },
                        shape = CircleShape,
                    ),
            )
        }
    }
}
