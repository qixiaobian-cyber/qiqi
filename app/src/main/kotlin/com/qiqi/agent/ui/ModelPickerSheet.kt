package com.qiqi.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.provider.ModelCapability
import com.qiqi.agent.provider.ModelProfile
import com.qiqi.agent.provider.ProviderProfile
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.ScrimNone

/**
 * 底部弹出的模型选择面板，按供应商折叠。
 *
 * 和 BotHub 一致：每个供应商一行（名字 + 模型数 + 展开箭头），点开才列出它的模型；
 * 当前选中的那个默认展开。模型行里带上能力标签，一眼看出哪些能带工具、能看图。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPickerSheet(
    profiles: List<ProviderProfile>,
    selectedProviderId: String?,
    selectedModel: String?,
    onSelect: (String, String) -> Unit,
    onDismiss: () -> Unit,
    accepts: (com.qiqi.agent.provider.ModelProfile) -> Boolean = { true },
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // 默认展开当前选中的供应商；一个都没选就展开第一个有可用模型的
    var expanded by remember(selectedProviderId, profiles.size) {
        mutableStateOf(
            selectedProviderId
                ?: profiles.firstOrNull { profile -> profile.modelProfiles.any(accepts) }?.id,
        )
    }
    val total = profiles.sumOf { profile -> profile.modelProfiles.count(accepts) }
    val current = profiles.firstOrNull { it.id == selectedProviderId }
        ?: profiles.firstOrNull { it.modelProfiles.any(accepts) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        scrimColor = ScrimNone,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = AppRadius.XLarge, topEnd = AppRadius.XLarge),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 2.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(50)),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .imePadding(),
        ) {
            if (total == 0) {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("还没有可用的模型", fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "先去模型服务里填好地址和 Key，再点「获取模型」",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = 10.dp,
                    ),
                ) {
                    profiles.forEach { profile ->
                        val models = profile.modelProfiles.filter(accepts)
                        if (models.isEmpty()) return@forEach
                        val open = expanded == profile.id
                        item(key = "provider-${profile.id}") {
                            ProviderHeaderRow(
                                profile = profile,
                                count = models.size,
                                expanded = open,
                                selected = profile.id == selectedProviderId,
                                onClick = { expanded = if (open) null else profile.id },
                            )
                        }
                        if (open) {
                            items(models.size, key = { "${profile.id}-${models[it].name}" }) { index ->
                                val model = models[index]
                                val selected =
                                    profile.id == selectedProviderId && model.name == selectedModel
                                ModelSheetRow(
                                    model = model,
                                    selected = selected,
                                    onClick = { onSelect(profile.id, model.name) },
                                )
                            }
                            item(key = "divider-${profile.id}") {
                                Spacer(Modifier.height(6.dp))
                                androidx.compose.material3.HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 2.dp),
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                        }
                    }
                }
            }

            // 底部：当前选中的模型，让人一眼确认自己正在用哪个
            if (current != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QiIcon(QiIcon.Check, size = 14.dp, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "当前：${current.name} · ${selectedModel ?: "未选模型"}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "关闭",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .clip(RoundedCornerShape(AppRadius.Small))
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderHeaderRow(
    profile: ProviderProfile,
    count: Int,
    expanded: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val usable = profile.enabled && profile.isUsable
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppRadius.Medium))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(
                    MaterialTheme.colorScheme.secondaryContainer,
                    RoundedCornerShape(AppRadius.Small),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = profile.name.take(1).uppercase(),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = profile.name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (selected) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape),
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = when {
                    !profile.enabled -> "已停用"
                    !profile.isUsable -> "缺少 Key"
                    else -> "$count 个模型"
                },
                fontSize = 12.sp,
                color = if (usable) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.error,
            )
        }
        QiIcon(
            icon = QiIcon.ChevronDown,
            size = 18.dp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.rotate(if (expanded) 0f else -90f),
        )
    }
}

@Composable
private fun ModelSheetRow(
    model: ModelProfile,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(AppRadius.Medium),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = model.name,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "✓",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            val tags = sheetTags(model)
            if (tags.isNotEmpty()) {
                Spacer(Modifier.height(5.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    tags.forEach { tag -> SheetTag(tag) }
                }
            }
        }
    }
}

private fun sheetTags(model: ModelProfile): List<String> {
    val tags = mutableListOf<String>()
    if (ModelCapability.TOOLS in model.capabilities) tags += "工具"
    if (ModelCapability.REASONING in model.capabilities) tags += "推理"
    if (model.acceptsImage) tags += "视觉"
    model.contextWindow?.let { tags += contextLabel(it) }
    return tags
}

@Composable
private fun SheetTag(text: String) {
    Box(
        modifier = Modifier
            .background(
                MaterialTheme.colorScheme.surfaceVariant,
                RoundedCornerShape(AppRadius.Tiny),
            )
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
