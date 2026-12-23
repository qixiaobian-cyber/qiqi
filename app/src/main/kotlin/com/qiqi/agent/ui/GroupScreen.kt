package com.qiqi.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.data.Bot
import com.qiqi.agent.data.Group
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/**
 * 群聊管理页。
 *
 * 群聊和 Bot 一样是「所有者」：每个群有自己的对话列表，成员与发言方式只在设置里改。
 */
@Composable
fun GroupsScreen(
    groups: List<Group>,
    bots: List<Bot>,
    onOpen: (String) -> Unit,
    onEdit: (String) -> Unit,
    onNew: () -> Unit,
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
                modifier = Modifier.size(38.dp).clickable(onClick = onBack),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    QiIcon(QiIcon.Back, size = 17.dp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            Text(
                "群聊",
                fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.Center),
            )
            Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = CircleShape,
                modifier = Modifier.align(Alignment.CenterEnd).size(40.dp).clickable(onClick = onNew),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    QiIcon(QiIcon.Plus, size = 18.dp, color = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(screenScroll("GroupScreen.kt:0"))
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (groups.isEmpty()) {
                EmptyState(
                    icon = QiIcon.Chat,
                    title = "还没有群聊",
                    hint = "点右上角把几个 Bot 拉进同一个群，每个群都会有自己的对话列表。",
                )
            }

            groups.forEach { group ->
                GroupRow(
                    group = group,
                    members = group.memberIds.mapNotNull { id -> bots.firstOrNull { it.id == id } },
                    onOpen = { onOpen(group.id) },
                    onEdit = { onEdit(group.id) },
                )
            }
        }
    }
}

@Composable
private fun GroupRow(
    group: Group,
    members: List<Bot>,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Medium),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MemberStack(members)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    group.name.ifBlank { "群聊" },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    members.joinToString("、") { it.name.ifBlank { "未命名" } }
                        .ifBlank { "没有可用成员" },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    group.mode.label,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            TextButton(onClick = onEdit) { Text("编辑", fontSize = 13.sp) }
        }
    }
}

/** 成员头像叠一层，最多显示四个。 */
@Composable
private fun MemberStack(members: List<Bot>) {
    Row(modifier = Modifier.width((members.take(4).size * 22 + 14).dp.coerceAtLeast(36.dp))) {
        members.take(4).forEachIndexed { index, bot ->
            Box(
                modifier = Modifier
                    .padding(start = (index * 16).dp)
                    .clip(CircleShape)
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
            ) {
                BotAvatar(bot, 32.dp)
            }
        }
    }
}

/** 建群 / 改群：标题、成员、发言方式。 */
@Composable
fun GroupEditorScreen(
    draft: GroupDraft,
    bots: List<Bot>,
    onTitle: (String) -> Unit,
    onToggleMember: (String) -> Unit,
    onMode: (GroupReplyMode) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
            var confirmingDelete by remember { mutableStateOf(false) }
    val canSave = draft.memberIds.size >= 2

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .imePadding()
            .navigationBarsPadding(),
    ) {
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = CircleShape,
                modifier = Modifier.size(38.dp).clickable(onClick = onBack),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    QiIcon(QiIcon.Back, size = 17.dp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            Text(
                if (draft.groupId == null) "新建群聊" else "群聊设置",
                fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.Center),
            )
            TextButton(
                onClick = onSave,
                enabled = canSave,
                modifier = Modifier.align(Alignment.CenterEnd),
            ) {
                Text("保存", fontSize = 14.sp)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(screenScroll("GroupScreen.kt:1"))
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(AppRadius.Medium),
                border = cardBorderStroke(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Text(
                        "群名",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    BasicTextField(
                        value = draft.title,
                        onValueChange = onTitle,
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(
                            MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            SectionLabel("成员（至少两个）")
            bots.forEach { bot ->
                val selected = bot.id in draft.memberIds
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(AppRadius.Medium))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(
                            width = if (selected) 1.5.dp else 0.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else androidx.compose.ui.graphics.Color.Transparent,
                            shape = RoundedCornerShape(AppRadius.Medium),
                        )
                        .clickable { onToggleMember(bot.id) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BotAvatar(bot, 34.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            bot.name.ifBlank { "未命名" },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            bot.signature,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.secondaryContainer,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            QiIcon(
                                QiIcon.Check,
                                size = 13.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
            }

            SectionLabel("发言方式")
            GroupReplyMode.entries.forEach { mode ->
                val selected = draft.mode == mode
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(AppRadius.Medium))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(
                            width = if (selected) 1.5.dp else 0.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else androidx.compose.ui.graphics.Color.Transparent,
                            shape = RoundedCornerShape(AppRadius.Medium),
                        )
                        .clickable { onMode(mode) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Text(mode.label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        mode.hint,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (draft.groupId != null) {
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = { confirmingDelete = true }) {
                    Text("解散这个群聊", fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (confirmingDelete) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text("解散群聊") },
            text = { Text("群里的对话记录会一起删掉，不能恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmingDelete = false
                    onDelete()
                }) { Text("解散") }
            },
            dismissButton = {
                TextButton(onClick = { confirmingDelete = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp),
    )
}
