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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/**
 * 记忆引擎。
 *
 * 按层摊开：本对话 → 这个 Bot / 群 → 全局。同 Bot 其它对话的记忆不在这里，
 * 它们属于各自的对话层——想看只能让模型去检索。
 */
@Composable
fun MemoryEngineScreen(
    groups: List<EngineGroup>,
    query: String,
    addText: String,
    onAddText: (String) -> Unit,
    editText: String,
    onEditText: (String) -> Unit,
    onQuery: (String) -> Unit,
    onAdd: (String, String) -> Unit,
    onEdit: (String, String, String) -> Unit,
    onGraph: () -> Unit,
    onForget: (String, String) -> Unit,
    onPin: (String, String, Boolean) -> Unit,
    onBack: () -> Unit,
) {
    var addingScope by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Triple<String, String, String>?>(null) }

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
                "记忆引擎",
                fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.Center),
            )
            TextButton(onClick = onGraph, modifier = Modifier.align(Alignment.CenterEnd)) {
                Text("图谱", fontSize = 13.sp)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(screenScroll("MemoryEngineScreen.kt:0"))
                .navigationBarsPadding()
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
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                    decorationBox = { inner ->
                        if (query.isEmpty()) {
                            Text(
                                "在各层里筛选",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        inner()
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }

            Text(
                "记久了会变淡：重要的会被固定（固定后永不衰减），没人再提的会自己掉分。",
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            groups.forEach { group ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 4.dp, top = 6.dp),
                ) {
                    Text(
                        "${group.label}（${group.items.size}）",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        onAddText("")
                        addingScope = group.key
                    }) {
                        Text("新增", fontSize = 12.sp)
                    }
                }
                if (group.items.isEmpty()) {
                    EmptyState(
                        icon = QiIcon.Layers,
                        title = "这一层还没有记忆",
                        hint = "聊够几轮后，值得记住的事会自动留在这里。",
                    )
                    return@forEach
                }
                group.items.forEach { item ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(AppRadius.Medium),
                        border = cardBorderStroke(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (item.pinned) {
                                    Text(
                                        "固定",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(
                                    item.kind,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = { onPin(group.key, item.id, !item.pinned) }) {
                                    Text(
                                        if (item.pinned) "取消固定" else "固定",
                                        fontSize = 12.sp,
                                    )
                                }
                                TextButton(onClick = { onForget(group.key, item.id) }) {
                                    Text("忘记", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                                }
                            }
                            Text(
                                item.text,
                                fontSize = 14.sp,
                                lineHeight = 21.sp,
                                maxLines = 6,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable {
                                    onEditText(item.text)
                                    editing = Triple(group.key, item.id, item.text)
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    editing?.let { (scopeKey, id, _) ->
        AlertDialog(
            onDismissRequest = { editing = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("修改记忆", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(AppRadius.Small),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    BasicTextField(
                        value = editText,
                        onValueChange = { onEditText(it.take(300)) },
                        textStyle = TextStyle(
                            fontSize = 14.sp,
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
                    onEdit(scopeKey, id, editText)
                    editing = null
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editing = null }) { Text("取消") }
            },
        )
    }

    addingScope?.let { scopeKey ->
        AlertDialog(
            onDismissRequest = { addingScope = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("新增记忆", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(AppRadius.Small),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    BasicTextField(
                        value = addText,
                        onValueChange = { onAddText(it.take(300)) },
                        textStyle = TextStyle(
                            fontSize = 14.sp,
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
                    onAdd(scopeKey, addText)
                    addingScope = null
                }) { Text("记住") }
            },
            dismissButton = {
                TextButton(onClick = { addingScope = null }) { Text("取消") }
            },
        )
    }
}
