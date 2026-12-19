package com.qiqi.agent.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.data.StoredSession
import com.qiqi.agent.data.group
import com.qiqi.agent.ui.theme.AppRadius

/**
 * 会话抽屉，从聊天页左侧滑出。
 *
 * 不占满屏幕：右侧留出约 17%，后面能看到聊天页，滑动或点空白处关闭。
 * 结构对齐 rikkahub：标题 + 齿轮、功能入口、按时间分组的会话、底部头像与新对话。
 */
@Composable
fun SessionDrawer(
    state: ChatUiState,
    onOpen: (String) -> Unit,
    onNew: () -> Unit,
    onDelete: (String) -> Unit,
    onPin: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onWorkspace: () -> Unit = {},
    onSchedule: () -> Unit = {},
    onDesktop: () -> Unit = {},
    onEditProfile: () -> Unit = {},
    onPickAvatar: () -> Unit = {},
) {
    var menuTarget by remember { mutableStateOf<StoredSession?>(null) }
    var renameTarget by remember { mutableStateOf<StoredSession?>(null) }
    var renameText by remember { mutableStateOf("") }

    val grouped = remember(state.botSessions) {
        state.botSessions
            .groupBy { it.group() }
            .toList()
            .sortedBy { (group, _) -> group.ordinal }
    }

    Column(
        modifier = Modifier
            .fillMaxHeight()
            .fillMaxWidth(0.84f)
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // 身份：大头像 + 名字 + 签名
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 22.dp, end = 18.dp, top = 20.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                ProfileAvatar(state.profile, 64.dp)
                // 头像右下角的小铅笔：点它直接换图，不用先进设置
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .plainClick(onPickAvatar),
                    contentAlignment = Alignment.Center,
                ) {
                    QiIcon(QiIcon.Pencil, size = 13.dp, color = MaterialTheme.colorScheme.onSurface)
                }
            }

            Spacer(Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = state.appName,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier.size(26.dp).plainClick(onEditProfile),
                        contentAlignment = Alignment.Center,
                    ) {
                        QiIcon(QiIcon.Pencil, size = 15.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = state.profile.displaySignature,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.width(8.dp))

            Box(
                modifier = Modifier.size(34.dp).plainClick(onSearch),
                contentAlignment = Alignment.Center,
            ) {
                QiIcon(QiIcon.Search, size = 20.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 18.dp),
        ) {
            item { EntryRow(QiIcon.Folder, "工作区", onWorkspace) }
            item { EntryRow(QiIcon.Clock, "定时任务", onSchedule) }
            item { EntryRow(QiIcon.Terminal, "电脑", onDesktop) }

            grouped.forEach { (group, sessions) ->
                item(key = "header-${group.name}") {
                    Text(
                        text = group.label,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 24.dp, bottom = 10.dp),
                    )
                }
                items(sessions, key = { it.id }) { session ->
                    SessionRow(
                        session = session,
                        isCurrent = session.id == state.currentSessionId,
                        onClick = { onOpen(session.id) },
                        onLongClick = { menuTarget = session },
                    )
                }
            }

            if (grouped.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(top = 50.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "还没有对话",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }

        // 底部：头像 + 新对话
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(48.dp).plainClick(onSettings),
                contentAlignment = Alignment.Center,
            ) {
                ProfileAvatar(state.profile, 52.dp)
            }

            Spacer(Modifier.weight(1f))

            Surface(
                color = MaterialTheme.colorScheme.onSurface,
                shape = CircleShape,
                modifier = Modifier.plainClick(onNew),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QiIcon(QiIcon.Pencil, size = 16.dp, color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "新对话",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }

    menuTarget?.let { session ->
        AlertDialog(
            onDismissRequest = { menuTarget = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    session.title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Column {
                    // 主对话的名字固定，不给改
                    if (state.bots.none { it.mainSessionId == session.id }) {
                        MenuAction("重命名") {
                            renameText = session.title
                            renameTarget = session
                            menuTarget = null
                        }
                    }
                    MenuAction(if (session.pinned) "取消置顶" else "置顶") {
                        onPin(session.id)
                        menuTarget = null
                    }
                    MenuAction("删除", isDestructive = true) {
                        onDelete(session.id)
                        menuTarget = null
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { menuTarget = null }) { Text("取消") }
            },
        )
    }

    renameTarget?.let { session ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("重命名", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(AppRadius.Small),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    BasicTextField(
                        value = renameText,
                        onValueChange = { renameText = it.take(40) },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onRename(session.id, renameText)
                    renameTarget = null
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun EntryRow(icon: QiIcon, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .plainClick(onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(38.dp), contentAlignment = Alignment.CenterStart) {
            QiIcon(icon, size = 19.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionRow(
    session: StoredSession,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.985f else 1f,
        animationSpec = tween(100),
        label = "sessionPressScale",
    )
    val containerColor by animateColorAsState(
        targetValue = if (isCurrent) MaterialTheme.colorScheme.secondaryContainer
        else MaterialTheme.colorScheme.background,
        animationSpec = tween(180),
        label = "sessionSelectionColor",
    )
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(AppRadius.Medium),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(6.dp)
                    .background(
                        if (isCurrent) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.background,
                        CircleShape,
                    ),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = session.title,
                fontSize = 15.sp,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (session.unread) {
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier
                        .size(8.dp)
                        .background(MaterialTheme.colorScheme.onSurface, CircleShape),
                )
            }
        }
    }
}

@Composable
private fun MenuAction(label: String, isDestructive: Boolean = false, onClick: () -> Unit) {
    Text(
        text = label,
        fontSize = 15.sp,
        color = if (isDestructive) MaterialTheme.colorScheme.error
        else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .plainClick(onClick)
            .padding(vertical = 14.dp),
    )
}

/** 无波纹点击。 */
@Composable
private fun Modifier.plainClick(onClick: () -> Unit): Modifier = this.rowPress(onClick)
