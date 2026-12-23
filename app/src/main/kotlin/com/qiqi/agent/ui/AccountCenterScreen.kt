package com.qiqi.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.data.AppProfile
import com.qiqi.agent.data.CloudAccount
import com.qiqi.agent.data.CloudSyncMeta
import com.qiqi.agent.data.QizhanProvider
import com.qiqi.agent.provider.ProviderCatalogState

@Composable
fun AccountCenterScreen(
    profile: AppProfile,
    account: CloudAccount?,
    cloudMeta: CloudSyncMeta?,
    cloudBusy: Boolean,
    cloudMessage: String?,
    providers: ProviderCatalogState,
    qizhanQuota: Long,
    qizhanUsedQuota: Long,
    qizhanMessage: String?,
    onBack: () -> Unit,
    onEditProfile: () -> Unit,
    onCloudSync: () -> Unit,
    onCloudPush: () -> Unit,
    onCloudPull: () -> Unit,
    onProviders: () -> Unit,
    onRefreshQizhan: () -> Unit,
) {
    val qizhan = providers.profiles.firstOrNull { it.id == QizhanProvider.ID }
    val used = qizhanUsedQuota.coerceAtLeast(0)
    val total = qizhanQuota.coerceAtLeast(0)
    val remaining = (total - used).coerceAtLeast(0)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        BotHubPageHeader(title = "账号资料", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(screenScroll("AccountCenterScreen.kt:0"))
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            BotHubCard(contentPadding = 20.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProfileAvatar(profile, 68.dp)
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                profile.displayName,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Spacer(Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clickable(onClick = onEditProfile),
                                contentAlignment = Alignment.Center,
                            ) {
                                QiIcon(
                                    QiIcon.Pencil,
                                    size = 15.dp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            account?.email ?: "",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        // 签名放在邮箱下面，点它也能进编辑页
                        if (profile.displaySignature.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                profile.displaySignature,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable(onClick = onEditProfile),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotHubStatusPill(
                        label = if (account == null) "未登录云账号" else "云账号已登录",
                    )
                    if (qizhan != null && total > 0) {
                        BotHubStatusPill(label = "七站额度 $remaining")
                    }
                }
            }

            BotHubCard(contentPadding = 0.dp) {
                BotHubRow(
                    title = "账号信息",
                    subtitle = account?.email ?: "编辑本地用户名、头像与签名",
                    icon = QiIcon.Mask,
                    onClick = onEditProfile,
                )
                BotHubDivider()
                BotHubRow(
                    title = "云备份",
                    subtitle = when {
                        account == null -> "登录账号后管理备份"
                        cloudMeta == null -> "查看云备份状态"
                        else -> "最近备份 · ${formatAccountSize(cloudMeta.size)}"
                    },
                    icon = QiIcon.Cloud,
                    onClick = onCloudSync,
                )
                if (account != null && account.quotaBytes > 0) {
                    BotHubDivider()
                    Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                        Text(
                            "已用 ${formatAccountSize(account.usedBytes)} / ${formatAccountSize(account.quotaBytes)}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BotHubPrimaryButton(
                                text = if (cloudBusy) "处理中…" else "上传备份",
                                onClick = onCloudPush,
                                enabled = !cloudBusy,
                                modifier = Modifier.weight(1f),
                            )
                            BotHubSecondaryButton(
                                text = "恢复备份",
                                onClick = onCloudPull,
                                enabled = !cloudBusy && cloudMeta != null,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                cloudMessage?.let {
                    Text(
                        it,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                    )
                }
            }

            BotHubCard(contentPadding = 0.dp) {
                BotHubRow(
                    title = "七站模型供应商",
                    subtitle = when {
                        qizhan != null && total > 0 -> "额度剩余 $remaining · 已用 $used"
                        qizhan != null -> "已连接 · ${qizhan.modelProfiles.size} 个模型"
                        account == null -> "登录云账号后自动连接"
                        else -> "正在同步模型与额度"
                    },
                    icon = QiIcon.Sparkle,
                    trailing = {
                        if (qizhan == null && account != null) {
                            Text(
                                "刷新",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.clickable(onClick = onRefreshQizhan),
                            )
                        }
                    },
                    onClick = onProviders,
                )
                qizhanMessage?.let {
                    BotHubDivider()
                    Text(
                        it,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    )
                }
            }

            if (account != null) {
                BotHubCard(contentPadding = 0.dp) {
                    BotHubRow(
                        title = "云账号与备份设置",
                        subtitle = "同步状态、恢复备份与退出登录",
                        icon = QiIcon.Gear,
                        onClick = onCloudSync,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun BotHubStatusPill(label: String) {
    androidx.compose.material3.Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = androidx.compose.foundation.shape.CircleShape,
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}

private fun formatAccountSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
    bytes >= 1024 -> "%.1f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}
