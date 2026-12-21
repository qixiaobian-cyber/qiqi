package com.qiqi.agent.ui

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.qiqi.agent.browser.BrowserPage
import com.qiqi.agent.ui.theme.ScrimNone
import com.qiqi.agent.ui.theme.AppRadius

/**
 * 内置浏览器面板。
 *
 * 显示的就是工具在用的那个 WebView：模型调用 browser_open 打开的页面，
 * 切到这里就能看到，也可以自己输网址或搜索词。
 *
 * 返回键先退网页历史，没有历史才离开面板——和浏览器的直觉一致。
 */
@Composable
fun BrowserScreen(
    page: BrowserPage,
    clearing: Boolean,
    clearResult: String?,
    draft: String,
    onDraft: (String) -> Unit,
    onNavigate: (String) -> Unit,
    onReload: () -> Unit,
    onStop: () -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onAttach: (ViewGroup) -> Unit,
    onDetach: () -> Unit,
    onNewTab: () -> Unit,
    onOpenTabs: () -> Unit,
    onAddBookmark: (String) -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    var menuOpen by remember { mutableStateOf(false) }
    var bookmarkDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .imePadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                if (page.hasPage) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { context ->
                            FrameLayout(context).also { onAttach(it) }
                        },
                    )
                    DisposableEffect(Unit) {
                        onDispose { onDetach() }
                    }
                } else {
                    BrowserEmptyState()
                }
            }

            if (page.loading) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                    trackColor = Color.Transparent,
                )
            }

            val hint = when {
                clearing -> "正在清除站点数据…"
                clearResult != null -> clearResult
                else -> null
            }
            if (hint != null) {
                Text(
                    text = hint,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 6.dp),
                )
            }

            BrowserBar(
                page = page,
                draft = draft,
                onDraft = onDraft,
                onMenuOpen = { menuOpen = true },
                onNavigate = {
                    keyboard?.hide()
                    onNavigate(it)
                },
                onReload = onReload,
                onStop = onStop,
                onBack = onBack,
            )
        }

        if (menuOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ScrimNone)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { menuOpen = false },
            )
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = AppRadius.Large, topEnd = AppRadius.Large),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    BrowserMenuRow("＋", "新建标签页") {
                        menuOpen = false
                        onNewTab()
                    }
                    BrowserMenuRow("▦", "所有标签页 (${page.tabs.size})") {
                        menuOpen = false
                        onOpenTabs()
                    }
                    BrowserMenuRow("⚑", "添加书签", enabled = page.hasPage) {
                        menuOpen = false
                        bookmarkDialog = true
                    }
                    BrowserMenuRow("⚑", "书签") {
                        menuOpen = false
                        onOpenBookmarks()
                    }
                    BrowserMenuRow("◷", "历史记录") {
                        menuOpen = false
                        onOpenHistory()
                    }
                    BrowserMenuRow("⚙", "浏览器设置") {
                        menuOpen = false
                        onOpenSettings()
                    }
                    BrowserMenuRow("✕", "关闭浏览器") {
                        menuOpen = false
                        onClose()
                    }
                }
            }
        }
    }

    if (bookmarkDialog) {
        BookmarkDialog(
            defaultTitle = page.title.ifBlank { page.url },
            url = page.url,
            onConfirm = {
                bookmarkDialog = false
                onAddBookmark(it)
            },
            onDismiss = { bookmarkDialog = false },
        )
    }
}

@Composable
private fun BrowserMenuRow(
    icon: String,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = icon,
            fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.3f),
            modifier = Modifier.width(30.dp),
        )
        Text(
            text = label,
            fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.3f),
        )
    }
}

@Composable
private fun BookmarkDialog(
    defaultTitle: String,
    url: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(defaultTitle) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加书签", fontSize = 15.sp, fontWeight = FontWeight.Medium) },
        text = {
            Column {
                BasicTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(AppRadius.Small),
                        )
                        .padding(12.dp),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = url,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(title.trim()) }) { Text("添加") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun BrowserEmptyState() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 48.dp),
        ) {
            BrowserGlyph(
                size = 44.dp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = "还没有打开任何页面。AI 调用浏览器工具时会显示在这里，你也可以直接输入网址。",
                fontSize = 13.sp,
                lineHeight = 21.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** 浏览器窗口图标。用 Canvas 画，避免为一个小图标打包资源。 */
@Composable
private fun BrowserGlyph(size: androidx.compose.ui.unit.Dp, color: Color) {
    Canvas(modifier = Modifier.size(size)) {
        val stroke = 2.5.dp.toPx()
        val barY = this.size.height * 0.34f
        drawRoundRect(
            color = color,
            cornerRadius = CornerRadius(9.dp.toPx()),
            style = Stroke(width = stroke),
        )
        drawLine(
            color = color,
            start = Offset(stroke, barY),
            end = Offset(this.size.width - stroke, barY),
            strokeWidth = stroke,
        )
        drawCircle(
            color = color,
            radius = 1.8.dp.toPx(),
            center = Offset(this.size.width * 0.18f, this.size.height * 0.17f),
        )
    }
}

@Composable
private fun BrowserBar(
    page: BrowserPage,
    draft: String,
    onDraft: (String) -> Unit,
    onMenuOpen: () -> Unit,
    onNavigate: (String) -> Unit,
    onReload: () -> Unit,
    onStop: () -> Unit,
    onBack: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }

    // 页面自己跳转时（点链接、重定向）要跟着更新地址栏，但用户正在输入时不能抢
    LaunchedEffect(page.url, focused) {
        if (!focused) onDraft(page.url)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = CircleShape,
            modifier = Modifier.size(44.dp).clickable(onClick = onBack),
        ) {
            Box(contentAlignment = Alignment.Center) {
                QiIcon(QiIcon.Back, size = 18.dp, color = MaterialTheme.colorScheme.onSurface)
            }
        }

        Spacer(Modifier.width(10.dp))

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = CircleShape,
            modifier = Modifier.weight(1f).height(44.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(start = 14.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BrowserGlyph(
                    size = 15.dp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))

                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (draft.isEmpty()) {
                        Text(
                            text = "搜索或输入网址",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = onDraft,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(
                            onGo = {
                                if (draft.isNotBlank()) onNavigate(draft)
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focused = it.isFocused },
                    )
                }

                Spacer(Modifier.width(6.dp))

                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clickable {
                            if (page.loading) onStop() else onReload()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (page.loading) "✕" else "⟳",
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(Modifier.width(10.dp))

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = CircleShape,
            modifier = Modifier.size(44.dp).clickable(onClick = onMenuOpen),
        ) {
            Box(contentAlignment = Alignment.Center) {
                QiIcon(QiIcon.More, size = 19.dp, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}
