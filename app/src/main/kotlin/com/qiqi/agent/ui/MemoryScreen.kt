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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/** 记忆文件解析出的结构，供界面分条展示。 */
data class MemoryEntry(
    /** 所在段落标题，例如「核心记忆」「偏好」。 */
    val section: String,
    val text: String,
)

/**
 * 把记忆 Markdown 拆成条目。
 *
 * 只认 `#` 标题与 `-` 列表项：记忆文件是手写友好的，
 * 界面按这个结构分条展示，删除时也能精确删掉一条而不是重写整个文件。
 */
object MemoryParser {

    fun parse(content: String): List<MemoryEntry> {
        if (content.isBlank()) return emptyList()
        val entries = mutableListOf<MemoryEntry>()
        var section = ""
        content.lineSequence().forEach { raw ->
            val line = raw.trim()
            when {
                line.startsWith("#") -> section = line.trimStart('#').trim()
                line.startsWith("- ") || line.startsWith("* ") -> {
                    val text = line.drop(2).trim()
                    if (text.isNotBlank()) entries += MemoryEntry(section, text)
                }
            }
        }
        return entries
    }

    /** 从全文里删掉某一条。只删第一处完全匹配，避免误删重复内容。 */
    fun removeEntry(content: String, entry: MemoryEntry): String {
        val lines = content.lines().toMutableList()
        val index = lines.indexOfFirst {
            val t = it.trim()
            (t.startsWith("- ") || t.startsWith("* ")) && t.drop(2).trim() == entry.text
        }
        if (index < 0) return content
        lines.removeAt(index)
        return lines.joinToString("\n")
    }
}

/**
 * 记忆管理。
 *
 * 之前记忆只能由模型写，用户看不见也改不了。现在能看全文、按条删除、
 * 直接编辑，也能新增一条。
 */
@Composable
fun MemoryScreen(
    content: String,
    message: String?,
    onBack: () -> Unit,
    onSave: (String) -> Unit,
    onDelete: (MemoryEntry) -> Unit,
    onRefresh: () -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    var draft by remember(content) { mutableStateOf(content) }
    val entries = remember(content) { MemoryParser.parse(content) }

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
                modifier = Modifier.size(38.dp).clickable(onClick = onBack),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    QiIcon(QiIcon.Back, size = 17.dp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            Text(
                "记忆", fontWeight = FontWeight.Medium, modifier = Modifier.align(Alignment.Center),
            )
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(50),
                modifier = Modifier.align(Alignment.CenterEnd).clickable {
                    if (editing) {
                        onSave(draft)
                        editing = false
                    } else {
                        draft = content
                        editing = true
                    }
                },
            ) {
                Text(
                    if (editing) "保存" else "编辑",
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(screenScroll("MemoryScreen.kt:0"))
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            message?.let { Notice(it) }

            if (editing) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(AppRadius.Large),
                    border = cardBorderStroke(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(modifier = Modifier.padding(14.dp)) {
                        if (draft.isBlank()) {
                            Text(
                                "用 # 标题分段，用 - 开头逐条写。\n" +
                                    "「# 核心记忆」下的内容会每次注入给模型。",
                                fontSize = 13.sp,
                                lineHeight = 20.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            minLines = 16,
                            textStyle = TextStyle(
                                fontSize = 13.sp,
                                lineHeight = 21.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            } else if (entries.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(AppRadius.Large),
                    border = cardBorderStroke(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text("还没有记忆", fontWeight = FontWeight.Medium, fontSize = 15.sp)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "聊天里告诉七七「记住我不吃香菜」这类事情，它会自己记下来。" +
                                "你也可以点右上角「编辑」手动写。",
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                // 按段落分组显示
                entries.groupBy { it.section }.forEach { (section, items) ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(AppRadius.Large),
                        border = cardBorderStroke(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            if (section.isNotBlank()) {
                                Text(
                                    section,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 8.dp),
                                )
                            }
                            items.forEach { entry ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Text(
                                        "·",
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        entry.text,
                                        fontSize = 14.sp,
                                        lineHeight = 21.sp,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "×",
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.clickable { onDelete(entry) },
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    "「核心记忆」段的内容每次对话都会注入给模型，其它段落按需检索。",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.clickable(onClick = onRefresh),
                ) {
                    Text(
                        "刷新",
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }
            }

            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun Notice(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Medium),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}
