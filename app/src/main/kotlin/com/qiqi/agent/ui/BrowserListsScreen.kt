package com.qiqi.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.browser.Bookmark
import com.qiqi.agent.browser.BrowserTabInfo
import com.qiqi.agent.browser.HistoryEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.qiqi.agent.ui.theme.AppRadius

/** 标签页列表。当前标签页高亮，右侧 ✕ 关闭。 */
@Composable
fun BrowserTabsScreen(
    tabs: List<BrowserTabInfo>,
    activeId: String,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit,
    onNew: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        BrowserListHeader(title = "标签页", action = "新建", onAction = onNew, onBack = onBack)

        if (tabs.isEmpty()) {
            EmptyState(
                icon = QiIcon.Grid,
                title = "还没有标签页",
                hint = "打开一个页面后，这里会留下它的位置。",
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            LazyColumn(
                state = screenListScroll("browser-tabs"),
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = 4.dp,
                    bottom = 14.dp,
                ),
            ) {
                items(tabs, key = { it.id }) { tab ->
                    BrowserListRow(
                        title = tab.title.ifBlank { tab.url },
                        subtitle = tab.url,
                        active = tab.id == activeId,
                        onClick = { onSelect(tab.id) },
                        onDelete = { onClose(tab.id) },
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(AppRadius.Medium))
                .clickable(onClick = onNew)
                .padding(vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "＋  新建标签页",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** 书签列表。点一行打开，右侧 ✕ 删除。 */
@Composable
fun BrowserBookmarksScreen(
    bookmarks: List<Bookmark>,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        BrowserListHeader(title = "书签", onBack = onBack)

        if (bookmarks.isEmpty()) {
            EmptyState(
                icon = QiIcon.Flag,
                title = "还没有书签",
                hint = "浏览页面时点右下角「⋯ → 添加书签」收藏。",
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            LazyColumn(
                state = screenListScroll("browser-bookmarks"),
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = 4.dp,
                    bottom = 14.dp,
                ),
            ) {
                items(bookmarks, key = { it.url }) { bookmark ->
                    BrowserListRow(
                        title = bookmark.title.ifBlank { bookmark.url },
                        subtitle = bookmark.url,
                        onClick = { onOpen(bookmark.url) },
                        onDelete = { onDelete(bookmark.url) },
                    )
                }
            }
        }
    }
}

/** 浏览记录。点一行打开，右侧 ✕ 删掉这一条，右上角清空全部。 */
@Composable
fun BrowserHistoryScreen(
    entries: List<HistoryEntry>,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        BrowserListHeader(
            title = "历史记录",
            action = if (entries.isEmpty()) null else "清空",
            onAction = onClear,
            onBack = onBack,
        )

        if (entries.isEmpty()) {
            EmptyState(
                icon = QiIcon.Clock,
                title = "还没有浏览记录",
                hint = "打开过的页面会按时间排在这里。",
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            LazyColumn(
                state = screenListScroll("browser-history"),
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = 4.dp,
                    bottom = 14.dp,
                ),
            ) {
                items(entries, key = { it.url }) { entry ->
                    BrowserListRow(
                        title = entry.title.ifBlank { entry.url },
                        subtitle = "${formatTime(entry.visitedAt)}  ${entry.url}",
                        onClick = { onOpen(entry.url) },
                        onDelete = { onDelete(entry.url) },
                    )
                }
            }
        }
    }
}

@Composable
private fun BrowserListHeader(
    title: String,
    action: String? = null,
    onAction: () -> Unit = {},
    onBack: () -> Unit,
) {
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
            title, fontWeight = FontWeight.Medium, modifier = Modifier.align(Alignment.Center),
        )
        if (action != null) {
            Text(
                text = action,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun BrowserListRow(
    title: String,
    subtitle: String,
    active: Boolean = false,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        color = if (active) {
            MaterialTheme.colorScheme.surfaceVariant
        } else {
            MaterialTheme.colorScheme.surface
        },
        shape = RoundedCornerShape(AppRadius.Medium),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier.size(36.dp).clickable(onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                QiIcon(QiIcon.Close, size = 14.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private val timeFormat = SimpleDateFormat("MM-dd HH:mm", Locale.US)

private fun formatTime(millis: Long): String =
    if (millis <= 0) "" else timeFormat.format(Date(millis))
