package com.qiqi.agent.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.KeyboardType
import com.qiqi.agent.mcp.McpCatalog
import com.qiqi.agent.mcp.McpCatalogEntry
import com.qiqi.agent.mcp.McpServerConfig
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/**
 * MCP 应用目录：已添加的排在前面，其余按分类列出。
 *
 * 点一行进详情页——那里有完整说明、官方文档、以及该服务要求的登录方式
 * （无需登录直接连 / 填 Key 后验证 / 浏览器授权登录）。
 */
@Composable
fun McpCatalogScreen(
    servers: List<McpServerConfig>,
    status: Map<String, String>,
    onBack: () -> Unit,
    onOpen: (McpCatalogEntry) -> Unit,
    onOpenServer: (String) -> Unit,
    onAdd: (McpServerConfig) -> Unit,
    onRemove: (String) -> Unit,
) {
    var showAdd by remember { mutableStateOf(false) }
    val added = remember(servers) { servers.associateBy { it.id } }
    val catalogIds = remember { McpCatalog.entries.map { it.id }.toSet() }
    // 自己手动添加、不在目录里的服务器也列出来，否则用户找不到删不掉
    val manual = remember(servers) { servers.filter { it.id !in catalogIds } }
    var query by remember { mutableStateOf("") }
    val q = query.trim().lowercase()
    val matches: (McpCatalogEntry) -> Boolean = { entry ->
        q.isEmpty() ||
            entry.name.lowercase().contains(q) ||
            entry.summary.lowercase().contains(q) ||
            entry.about.lowercase().contains(q)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                QiIcon(QiIcon.Back, size = 20.dp, color = MaterialTheme.colorScheme.onSurface)
            }
            Text(
                "应用",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(screenScroll("McpCatalogScreen.kt:0"))
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (servers.isNotEmpty() || manual.isNotEmpty()) {
                SectionLabel("已添加")
                CatalogCard {
                    val rows = servers.mapNotNull { server -> McpCatalog.byId(server.id)?.let { it to server } }
                    rows.forEachIndexed { index, (entry, server) ->
                        if (index > 0) RowDivider()
                        AppRow(
                            entry = entry,
                            subtitle = serverSubtitle(server, status[server.id]),
                            badge = statusBadge(status[server.id]),
                            trailing = {
                                SmallAction("移除", danger = true) { onRemove(server.id) }
                            },
                            onClick = { onOpenServer(server.id) },
                        )
                    }
                    manual.forEach { server ->
                        if (rows.isNotEmpty() || server != manual.first()) RowDivider()
                        ManualRow(
                            server = server,
                            status = status[server.id],
                            onRemove = { onRemove(server.id) },
                        )
                    }
                }
            }

            if (q.isNotEmpty()) {
                val hits = McpCatalog.entries.filter(matches)
                SectionLabel(if (hits.isEmpty()) "没有匹配的应用" else "搜索结果")
                if (hits.isNotEmpty()) {
                    CatalogCard {
                        hits.forEachIndexed { index, entry ->
                            if (index > 0) RowDivider()
                            AppRow(
                                entry = entry,
                                subtitle = entry.summary,
                                badge = if (entry.id in added) "已添加" else null,
                                trailing = null,
                                onClick = { onOpen(entry) },
                            )
                        }
                    }
                }
            } else {
                McpCatalog.categories.forEach { (categoryId, categoryName) ->
                    val entries = McpCatalog.inCategory(categoryId)
                    if (entries.isEmpty()) return@forEach
                    SectionLabel(categoryName)
                    CatalogCard {
                        entries.forEachIndexed { index, entry ->
                            if (index > 0) RowDivider()
                            AppRow(
                                entry = entry,
                                subtitle = entry.summary,
                                badge = if (entry.id in added) "已添加" else null,
                                trailing = null,
                                onClick = { onOpen(entry) },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }

        // 底部搜索 + 自定义添加，位置与截图一致
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(26.dp),
                border = cardBorderStroke(),
                modifier = Modifier.weight(1f).height(52.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QiIcon(QiIcon.Search, size = 18.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                "搜索应用和服务器",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        androidx.compose.foundation.text.BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(MaterialTheme.colorScheme.onSurface)
                    .clickable { showAdd = true },
                contentAlignment = Alignment.Center,
            ) {
                QiIcon(QiIcon.Plus, size = 22.dp, color = MaterialTheme.colorScheme.surface)
            }
        }
    }

    if (showAdd) {
        AddMcpSheet(
            onDismiss = { showAdd = false },
            onConfirm = { config ->
                onAdd(config)
                showAdd = false
            },
        )
    }
}

/** 单个应用的详情页：说明、文档、登录方式与输入框、底部主按钮。 */
@Composable
fun McpAppDetailScreen(
    entry: McpCatalogEntry,
    server: McpServerConfig?,
    status: String?,
    busy: Boolean,
    message: String?,
    onBack: () -> Unit,
    onConnect: (String) -> Unit,
    onSave: (McpCatalogEntry, String) -> Unit,
    onRemove: () -> Unit,
) {
    val context = LocalContext.current
    var key by remember(entry.id, server?.id) {
        mutableStateOf(server?.let { savedKeyOf(entry, it) }.orEmpty())
    }
    val connected = status?.startsWith("已连接") == true

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                QiIcon(QiIcon.Back, size = 20.dp, color = MaterialTheme.colorScheme.onSurface)
            }
            Text(
                entry.name,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(screenScroll("McpCatalogScreen.kt:1"))
                .padding(horizontal = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(entry, 64.dp)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        entry.name,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        categoryName(entry.category),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                entry.about,
                fontSize = 15.sp,
                lineHeight = 23.sp,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (entry.docsUrl.isNotBlank()) {
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(AppRadius.Small))
                        .clickable {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(entry.docsUrl)))
                            }
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QiIcon(QiIcon.Share, size = 16.dp, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "查看官方文档",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            if (entry.signIn == "apiKey") {
                Spacer(Modifier.height(22.dp))
                Text(
                    entry.keyLabel.ifBlank { "Key" },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    placeholder = { Text("请输入 Key / Token", fontSize = 14.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (entry.keyHelp.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        entry.keyHelp,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (entry.keyUrl.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "获取 Key / Token",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .clip(RoundedCornerShape(AppRadius.Small))
                            .clickable {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(entry.keyUrl)))
                                }
                            }
                            .padding(vertical = 4.dp),
                    )
                }
            }

            if (!message.isNullOrBlank()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    message,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            } else if (!status.isNullOrBlank()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    status,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(24.dp))
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when {
                entry.signIn == "oauth" -> {
                    PrimaryAction(
                        text = when {
                            connected -> "已连接"
                            busy -> "正在登录…"
                            else -> "连接并登录"
                        },
                        enabled = !busy && !connected,
                        onClick = { onConnect(entry.id) },
                    )
                }

                entry.signIn == "apiKey" -> {
                    PrimaryAction(
                        text = if (busy) "正在验证…" else "验证并保存",
                        enabled = key.isNotBlank() && !busy,
                        onClick = { onSave(entry, key.trim()) },
                    )
                }

                else -> {
                    PrimaryAction(
                        text = when {
                            connected -> "已连接"
                            busy -> "连接中…"
                            else -> "连接"
                        },
                        enabled = !busy && !connected,
                        onClick = { onConnect(entry.id) },
                    )
                }
            }
            if (server != null) {
                SecondaryAction("移除这个应用", onClick = onRemove)
            }
        }
    }
}

// ---------- 内部小组件 ----------

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 10.dp, bottom = 2.dp),
    )
}

@Composable
private fun CatalogCard(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Large),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column { content() }
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 76.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
private fun AppIcon(entry: McpCatalogEntry, size: androidx.compose.ui.unit.Dp) {
    val resId = remember(entry.icon) { drawableIdOf(entry.icon) }
    if (resId != 0) {
        Image(
            painter = painterResource(resId),
            contentDescription = null,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(14.dp)),
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Text(entry.name.take(1), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** 资源名 → drawable id；找不到返回 0。 */
private fun drawableIdOf(name: String): Int {
    if (name.isBlank()) return 0
    return runCatching {
        val cls = Class.forName("com.qiqi.agent.R\$drawable")
        cls.getField(name).getInt(null)
    }.getOrDefault(0)
}

@Composable
private fun AppRow(
    entry: McpCatalogEntry,
    subtitle: String,
    badge: String?,
    trailing: (@Composable () -> Unit)?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(entry, 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                entry.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
        if (badge != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                badge,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
private fun ManualRow(server: McpServerConfig, status: String?, onRemove: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            QiIcon(QiIcon.Cloud, size = 20.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(server.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(
                status ?: if (server.isHttp) server.url else server.command.joinToString(" "),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        SmallAction("移除", danger = true, onClick = onRemove)
    }
}

@Composable
private fun SmallAction(text: String, danger: Boolean = false, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
    ) {
        Text(
            text,
            fontSize = 12.sp,
            color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun PrimaryAction(text: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (enabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(28.dp))
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SecondaryAction(text: String, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(28.dp),
        border = cardBorderStroke(),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(28.dp))
            .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text, fontSize = 15.sp, color = MaterialTheme.colorScheme.error)
        }
    }
}

private fun categoryName(id: String): String =
    McpCatalog.categories.firstOrNull { it.first == id }?.second.orEmpty()

private fun statusBadge(status: String?): String? = when {
    status == null -> null
    status.startsWith("已连接") -> "已连接"
    status.startsWith("连接") -> "连接中"
    else -> "未连接"
}

private fun serverSubtitle(server: McpServerConfig, status: String?): String =
    when {
        status != null && status.startsWith("已连接") -> status
        server.isHttp -> server.url
        else -> server.command.joinToString(" ")
    }

/** 从已保存的配置里取回用户填过的 Key，进详情页时显示出来。 */
private fun savedKeyOf(entry: McpCatalogEntry, server: McpServerConfig): String {
    if (entry.signIn != "apiKey") return ""
    if (entry.keyIn == "query") return ""
    val raw = server.headers[entry.keyName].orEmpty()
    if (entry.keyPrefix.isNotBlank() && raw.startsWith(entry.keyPrefix)) {
        return raw.removePrefix(entry.keyPrefix)
    }
    return raw
}
