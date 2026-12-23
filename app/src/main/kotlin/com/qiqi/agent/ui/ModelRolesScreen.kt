package com.qiqi.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.data.ModelRole
import com.qiqi.agent.data.ModelRoles
import com.qiqi.agent.provider.ProviderCatalogState
import com.qiqi.agent.provider.ProviderProfile
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/** 某个用途当前用的模型，直接显示模型名；没配时显示该用途的空状态说明。 */
internal fun roleModelLabel(
    role: ModelRole,
    roles: ModelRoles,
    providers: ProviderCatalogState,
): String {
    val providerId = roles.providerId(role) ?: return role.emptyLabel
    val model = roles.model(role) ?: return role.emptyLabel
    if (providers.profiles.none { it.id == providerId }) {
        return if (role.fallsBackToChat) "供应商已删除，跟随主对话" else "供应商已删除"
    }
    return model
}

/** 默认模型：按用途分工。 */
@Composable
fun ModelRolesScreen(
    roles: ModelRoles,
    providers: ProviderCatalogState,
    onOpen: (ModelRole) -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = CircleShape,
                modifier = Modifier.size(48.dp).clickable(onClick = onBack),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    QiIcon(QiIcon.Back, size = 20.dp)
                }
            }
            Text(
                "默认模型", fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.Center),
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        ) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(AppRadius.Large),
                    border = cardBorderStroke(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        ModelRole.entries.forEachIndexed { index, role ->
                            if (index > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 52.dp),
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpen(role) }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(role.icon, fontSize = 19.sp, modifier = Modifier.width(28.dp))
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(role.label, fontSize = 15.sp)
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        roleModelLabel(role, roles, providers),
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    "快速模型用于会话标题与人格提炼；生图模型用于形象候选图，视频模型用于形象动作视频，其余用途按各自开关使用。",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
                )
            }
        }
    }
}

/** 为某个用途挑模型。 */
@Composable
fun ModelRolePickerScreen(
    role: ModelRole,
    roles: ModelRoles,
    providers: ProviderCatalogState,
    onSelect: (String?, String?) -> Unit,
    onBack: () -> Unit,
) {
    val profiles = providers.profiles.map { provider ->
        provider.copy(
            modelProfiles = provider.modelProfiles.filter { model ->
                role.accepts(model) && (role != ModelRole.VIDEO || FaceMotionGen.supports(provider))
            },
        )
    }.filter { it.modelProfiles.isNotEmpty() }
    val currentProvider = roles.providerId(role)
    val currentModel = roles.model(role)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = CircleShape,
                modifier = Modifier.size(48.dp).clickable(onClick = onBack),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    QiIcon(QiIcon.Back, size = 20.dp)
                }
            }
            Text(
                role.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.Center),
            )
        }

        LazyColumn(
            state = screenListScroll("model-role-picker:${role.label}"),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    role.hint,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }

            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(AppRadius.Large),
                    border = cardBorderStroke(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(null, null) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(role.emptyLabel, fontSize = 14.sp)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                if (role.fallsBackToChat) "与聊天使用同一个模型" else "不使用这个用途",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (currentProvider == null || currentModel == null) {
                            QiIcon(QiIcon.Check, size = 13.dp, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            if (profiles.isEmpty()) {
                item {
                    EmptyState(
                        icon = QiIcon.Bolt,
                        title = "还没有可用的模型",
                        hint = when (role) {
                            ModelRole.IMAGE -> "只有「输出模态」包含图片的模型会显示。请到模型服务获取或编辑模型设置并保存。"
                            ModelRole.VIDEO -> "当前形象视频仅支持百炼 DashScope 的 Wan I2V 模型；请先获取 Wan 视频模型并保存。"
                            else -> "请到模型服务获取模型，确认对应能力后保存。"
                        },
                    )
                }
            }

            items(profiles, key = { it.id }) { profile ->
                RoleModelGroup(
                    profile = profile,
                    selectedProviderId = currentProvider,
                    selectedModel = currentModel,
                    onSelect = { model -> onSelect(profile.id, model) },
                )
            }
        }
    }
}

@Composable
private fun RoleModelGroup(
    profile: ProviderProfile,
    selectedProviderId: String?,
    selectedModel: String?,
    onSelect: (String) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Large),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    profile.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (!profile.isUsable) {
                    Text(
                        if (profile.enabled) "缺少 Key" else "已停用",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            profile.modelProfiles.forEach { model ->
                val selected = selectedProviderId == profile.id && selectedModel == model.name
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(model.name) }
                        .padding(vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = model.name,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        QiIcon(QiIcon.Check, size = 13.dp, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
