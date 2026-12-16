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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/**
 * 沙箱终端。
 *
 * 每条命令单独起一个 proot 进程，不是交互式 shell——所以没有 cd 的持久状态。
 * 这一页的价值是「不用问模型也能确认沙箱里到底有什么」。
 */
@Composable
fun TerminalScreen(
    lines: List<TerminalLine>,
    input: String,
    running: Boolean,
    sandboxReady: Boolean,
    onInput: (String) -> Unit,
    onRun: () -> Unit,
    onClear: () -> Unit,
    onInstall: () -> Unit,
    onBack: () -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) listState.scrollToItem(lines.lastIndex)
    }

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
                "终端",
                fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.Center),
            )
            TextButton(onClick = onClear, modifier = Modifier.align(Alignment.CenterEnd)) {
                Text("清空", fontSize = 13.sp)
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(AppRadius.Medium),
            border = cardBorderStroke(),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            if (lines.isEmpty()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        if (sandboxReady) {
                            "在沙箱里执行一条命令，比如 ls -la、apk list、df -h。"
                        } else {
                            "沙箱还没装好，先安装 Linux 环境才能跑命令。"
                        },
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!sandboxReady) {
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = onInstall) { Text("去安装沙箱") }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(lines) { line ->
                        Text(
                            line.text,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            color = when (line.kind) {
                                TerminalLine.Kind.COMMAND -> MaterialTheme.colorScheme.primary
                                TerminalLine.Kind.ERROR -> MaterialTheme.colorScheme.error
                                TerminalLine.Kind.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
                                TerminalLine.Kind.OUTPUT -> MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(AppRadius.Medium),
                border = cardBorderStroke(),
                modifier = Modifier.weight(1f),
            ) {
                BasicTextField(
                    value = input,
                    onValueChange = onInput,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(
                        MaterialTheme.colorScheme.onSurface,
                    ),
                    decorationBox = { inner ->
                        if (input.isEmpty()) {
                            Text(
                                "输入命令",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        inner()
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Surface(
                color = if (running) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.primary,
                shape = CircleShape,
                modifier = Modifier.size(44.dp).clickable(enabled = !running, onClick = onRun),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    QiIcon(
                        QiIcon.Play,
                        size = 18.dp,
                        color = if (running) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}
