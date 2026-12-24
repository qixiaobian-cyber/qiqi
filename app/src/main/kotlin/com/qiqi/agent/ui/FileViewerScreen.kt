package com.qiqi.agent.ui

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.webkit.WebView
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/**
 * 内置阅读器。
 *
 * 打开文件不再弹「用其它应用打开」：文本、HTML、图片都在这里直接看。
 * 右上角三个点：编辑（仅纯文本）/ 其它应用打开 / 搜索 / 全屏。
 */
@Composable
fun FileViewerScreen(
    viewer: FileViewerState,
    onSave: (String) -> Unit,
    onOpenExternal: () -> Unit,
    onOpenZipEntry: (String) -> Unit,
    onBack: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var editing by remember(viewer.path) { mutableStateOf(false) }
    var draft by remember(viewer.path) { mutableStateOf(viewer.text) }
    var searching by remember(viewer.path) { mutableStateOf(false) }
    var query by remember(viewer.path) { mutableStateOf("") }
    var fullscreen by remember(viewer.path) { mutableStateOf(false) }
    var scrollTo by remember(viewer.path) { mutableStateOf(0) }

    // 全屏只隐藏状态栏与标题栏，不碰用户自己的外观设置
    val view = LocalView.current
    DisposableEffect(fullscreen) {
        val window = (view.context as? android.app.Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (fullscreen) {
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (fullscreen) controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    val matches = remember(viewer.text, query) {
        if (query.isBlank()) emptyList()
        else buildList {
            var index = viewer.text.indexOf(query, ignoreCase = true)
            while (index >= 0 && size < 500) {
                add(index)
                index = viewer.text.indexOf(query, index + query.length.coerceAtLeast(1), true)
            }
        }
    }
    val scrollState = screenScroll("FileViewerScreen.kt:0")
    LaunchedEffect(matches, scrollTo) {
        if (matches.isEmpty()) return@LaunchedEffect
        val target = matches[scrollTo % matches.size]
        val ratio = target.toFloat() / viewer.text.length.coerceAtLeast(1)
        scrollState.scrollTo((scrollState.maxValue * ratio).toInt())
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .then(if (fullscreen) Modifier else Modifier.statusBarsPadding()),
    ) {
        if (!fullscreen) {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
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
                    viewer.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 56.dp),
                )
                Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = CircleShape,
                        modifier = Modifier.size(38.dp).clickable { menuOpen = true },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            QiIcon(QiIcon.More, size = 18.dp, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (editing) "完成编辑" else "编辑", fontSize = 14.sp) },
                            enabled = viewer.editable,
                            onClick = {
                                menuOpen = false
                                if (editing) {
                                    onSave(draft)
                                    editing = false
                                } else {
                                    draft = viewer.text
                                    editing = true
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("其它应用打开", fontSize = 14.sp) },
                            onClick = {
                                menuOpen = false
                                onOpenExternal()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("搜索", fontSize = 14.sp) },
                            enabled = viewer.kind == FileViewerState.Kind.TEXT,
                            onClick = {
                                menuOpen = false
                                searching = !searching
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(if (fullscreen) "退出全屏" else "全屏", fontSize = 14.sp) },
                            onClick = {
                                menuOpen = false
                                fullscreen = !fullscreen
                            },
                        )
                    }
                }
            }
        }

        if (searching) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(AppRadius.Medium),
                    border = cardBorderStroke(),
                    modifier = Modifier.weight(1f),
                ) {
                    BasicTextField(
                        value = query,
                        onValueChange = {
                            query = it
                            scrollTo = 0
                        },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                        decorationBox = { inner ->
                            if (query.isEmpty()) {
                                Text(
                                    "在文件里搜索",
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            inner()
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    if (query.isBlank()) "" else "${matches.size} 处",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { scrollTo++ }, enabled = matches.isNotEmpty()) {
                    Text("下一个", fontSize = 13.sp)
                }
            }
        }

        when {
            viewer.error != null && viewer.kind == FileViewerState.Kind.BINARY -> {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        viewer.error,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = onOpenExternal) { Text("用其它应用打开") }
                }
            }

            viewer.kind == FileViewerState.Kind.ZIP -> {
                if (viewer.error != null) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            viewer.error,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = onOpenExternal) { Text("用其它应用打开") }
                    }
                } else if (viewer.zipEntries.isEmpty()) {
                    Text(
                        "这个压缩包里没有可预览的文件。",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        itemsIndexed(viewer.zipEntries, key = { index, entry -> "$index:${entry.name}" }) { _, entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenZipEntry(entry.name) }
                                    .padding(horizontal = 6.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(AppRadius.Small))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        extensionLabel(entry.name),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        entry.name,
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        if (entry.size > 0) "${entry.size / 1024} KB" else "大小未记录",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                QiIcon(QiIcon.ChevronRight, size = 16.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            viewer.kind == FileViewerState.Kind.IMAGE -> {
                val bitmap = remember(viewer.path) { decodeForViewer(viewer.path) }
                if (bitmap == null) {
                    Text(
                        "这张图打不开（可能已损坏或格式不支持）。",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    Image(
                        bitmap = bitmap,
                        contentDescription = viewer.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(8.dp),
                    )
                }
            }

            viewer.kind == FileViewerState.Kind.HTML && !editing -> {
                // 用文件大小当 key：保存后重建 WebView，否则看到的还是旧页面
                androidx.compose.runtime.key(viewer.sizeBytes) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { context ->
                            @SuppressLint("SetJavaScriptEnabled")
                            WebView(context).apply {
                                settings.javaScriptEnabled = true
                                settings.allowFileAccess = true
                                settings.allowContentAccess = true
                                settings.loadWithOverviewMode = true
                                settings.useWideViewPort = true
                                // 关掉文本自动放大：它会把没有 viewport 的页面按桌面宽度重排
                                @Suppress("DEPRECATION")
                                settings.layoutAlgorithm = android.webkit.WebSettings.LayoutAlgorithm.NORMAL
                                settings.textZoom = 100
                                val file = java.io.File(viewer.path)
                                if (viewer.text.isNotEmpty()) {
                                    // 补 viewport 后用 data 加载，base url 仍指向原目录，相对资源不断
                                    loadDataWithBaseURL(
                                        "file://${file.parent}/",
                                        com.qiqi.agent.data.HtmlViewport.ensureViewport(viewer.text),
                                        "text/html",
                                        "utf-8",
                                        null,
                                    )
                                } else {
                                    loadUrl("file://${viewer.path}")
                                }
                            }
                        },
                    )
                }
            }

            editing -> {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                        modifier = Modifier.fillMaxSize().padding(12.dp),
                    )
                }
            }

            else -> {
                val body = highlight(viewer.text, query, matches)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .navigationBarsPadding(),
                ) {
                    Text(
                        text = body,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(24.dp))
                }
            }
        }

        if (!fullscreen) {
            Text(
                "${viewer.sizeBytes / 1024} KB · ${viewer.kind.name.lowercase()}",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
            )
        }
    }
}

/** 命中处上底色。命中多时只标前 200 个，避免长文件拼 AnnotatedString 卡顿。 */
private fun highlight(text: String, query: String, matches: List<Int>) = buildAnnotatedString {
    if (query.isBlank() || matches.isEmpty()) {
        append(text)
        return@buildAnnotatedString
    }
    var cursor = 0
    matches.take(200).forEach { start ->
        if (start < cursor) return@forEach
        append(text.substring(cursor, start))
        pushStyle(SpanStyle(background = Color(0x66C9BFA2)))
        append(text.substring(start, (start + query.length).coerceAtMost(text.length)))
        pop()
        cursor = start + query.length
    }
    append(text.substring(cursor.coerceAtMost(text.length)))
}

private fun decodeForViewer(path: String) = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    val sample = if (bounds.outWidth > 2048 || bounds.outHeight > 2048) 2 else 1
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
        ?.asImageBitmap()
}.getOrNull()
