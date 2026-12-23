package com.qiqi.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.browser.SearchApiProtocol
import com.qiqi.agent.browser.SearchConfig
import com.qiqi.agent.browser.SearchProviderProfile
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/**
 * 搜索服务设置。
 *
 * 和语音识别、朗读一样可以同时保存多家：内置 Bing、Keenable、Tavily、自建 SearXNG，
 * 或任意 JSON 搜索接口。只使用当前高亮的那一家。
 */
@Composable
fun SearchServiceScreen(
    config: SearchConfig,
    message: String?,
    onSelect: (String) -> Unit,
    onProviderField: (String, (SearchProviderProfile) -> SearchProviderProfile) -> Unit,
    onAddCustom: () -> Unit,
    onAddKeenable: () -> Unit,
    onAddTavily: () -> Unit,
    onAddSearxng: () -> Unit,
    onRemove: (String) -> Unit,
    onChangeLimit: (Int) -> Unit,
    onBack: () -> Unit,
    onTest: () -> Unit,
) {
    val provider = config.activeProvider
    val providerId = provider.id

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(50),
                modifier = Modifier.size(40.dp).clickable(onClick = onBack),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    QiIcon(QiIcon.Back, size = 18.dp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("搜索服务", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text("给模型调 web_search 用的搜索后端", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(screenScroll("SearchServiceScreen.kt:0"))
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(AppRadius.Large),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        "搜索后端",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.surface,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "可以同时保存多家，只使用高亮的那一家。内置 Bing 开箱可用；Keenable 无 Key 也能走公开接口；" +
                            "SearXNG 需要自建实例并打开 JSON 输出。",
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                    )
                }
            }

            SearchCard {
                Text("当前使用的搜索服务", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(3.dp))
                Text(
                    "点一下切换；至少保留一家",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.horizontalScroll(screenScroll("SearchServiceScreen.kt:1")),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    config.providers.forEach { item ->
                        SearchChip(
                            label = item.name.ifBlank { "未命名服务" },
                            selected = item.id == providerId,
                            onClick = { onSelect(item.id) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.horizontalScroll(screenScroll("SearchServiceScreen.kt:2")),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SearchChip("＋ Keenable", false, onAddKeenable)
                    SearchChip("＋ Tavily", false, onAddTavily)
                    SearchChip("＋ SearXNG", false, onAddSearxng)
                    SearchChip("＋ 自定义", false, onAddCustom)
                }
            }

            SearchCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            provider.name.ifBlank { "未命名服务" },
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            provider.protocol.label,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (config.providers.size > 1) {
                        SearchSmallAction("删除") { onRemove(providerId) }
                    }
                }
                Spacer(Modifier.height(12.dp))

                SearchLabel("服务名称")
                SearchField(
                    value = provider.name,
                    onChange = { onProviderField(providerId) { p -> p.copy(name = it) } },
                    placeholder = "例如：Keenable",
                    resetKey = "${provider.id}:${provider.protocol.id}",
                )
                Spacer(Modifier.height(10.dp))

                SearchLabel("接口类型")
                Row(
                    modifier = Modifier.horizontalScroll(screenScroll("SearchServiceScreen.kt:3")),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SearchApiProtocol.entries.forEach { protocol ->
                        SearchChip(protocol.label, provider.protocol == protocol) {
                            onProviderField(providerId) { p -> p.withProtocol(protocol) }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))

                if (provider.protocol == SearchApiProtocol.BING_HTML) {
                    Text(
                        "内置 Bing 走公开结果页，不需要任何配置，开箱可用。如果经常搜不到结果，" +
                            "可以换成 Keenable、自建 SearXNG 或 Tavily。",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    SearchLabel("服务地址")
                    SearchField(
                        value = provider.baseUrl,
                        onChange = { onProviderField(providerId) { p -> p.copy(baseUrl = it) } },
                        placeholder = if (provider.protocol == SearchApiProtocol.SEARXNG) "https://searx.example.com"
                        else "https://api.keenable.ai",
                        resetKey = "${provider.id}:${provider.protocol.id}",
                    )
                    Spacer(Modifier.height(10.dp))

                    SearchLabel("搜索接口路径")
                    SearchField(
                        value = provider.searchPath,
                        onChange = { onProviderField(providerId) { p -> p.copy(searchPath = it) } },
                        placeholder = if (provider.protocol == SearchApiProtocol.SEARXNG) "/search" else "/v1/search",
                        resetKey = "${provider.id}:${provider.protocol.id}",
                    )
                    Spacer(Modifier.height(10.dp))

                    SearchLabel("API Key（可留空）")
                    SearchField(
                        value = provider.apiKey,
                        onChange = { onProviderField(providerId) { p -> p.copy(apiKey = it) } },
                        placeholder = if (provider.name.contains("Keenable", ignoreCase = true)) "keen_..." else "sk-...",
                        secret = true,
                        resetKey = "${provider.id}:${provider.protocol.id}",
                    )
                    Spacer(Modifier.height(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            SearchLabel("Key 请求头")
                            SearchField(
                                value = provider.apiKeyHeader,
                                onChange = { onProviderField(providerId) { p -> p.copy(apiKeyHeader = it) } },
                                placeholder = "X-API-Key",
                                resetKey = "${provider.id}:${provider.protocol.id}",
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            SearchLabel("Key 前缀")
                            SearchField(
                                value = provider.apiKeyPrefix,
                                onChange = { onProviderField(providerId) { p -> p.copy(apiKeyPrefix = it) } },
                                placeholder = "Bearer ",
                                resetKey = "${provider.id}:${provider.protocol.id}",
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SearchChip(
                            label = if (provider.method.equals("GET", true)) "GET 请求" else "POST JSON",
                            selected = true,
                        ) {
                            onProviderField(providerId) { p ->
                                p.copy(method = if (p.method.equals("GET", true)) "POST" else "GET")
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        when (provider.protocol) {
                            SearchApiProtocol.SEARXNG ->
                                "自建实例需要在 settings.yml 里打开 JSON 输出（search.formats 加 json），否则会返回 403。"
                            SearchApiProtocol.JSON ->
                                "POST 请求体为 {\"query\":\"…\",\"max_results\":N}，返回 {\"results\":[{title,url,snippet}]}。" +
                                    "Keenable 无 Key 时自动改走 /v1/search/public，并带上 X-Keenable-Title 头。"
                            SearchApiProtocol.BING_HTML -> ""
                        },
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SearchCard {
                Text("每次返回条数：${config.limit}", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(3, 6, 10).forEach { count ->
                        SearchChip("$count 条", config.limit == count) { onChangeLimit(count) }
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth().clickable(onClick = onTest),
            ) {
                Box(modifier = Modifier.padding(vertical = 15.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "测试搜索",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.surface,
                    )
                }
            }

            message?.let { Notice(it) }

            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun SearchCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Large),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

@Composable
private fun SearchChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(50),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            label,
            fontSize = 12.sp,
            color = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
        )
    }
}

@Composable
private fun SearchSmallAction(label: String, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(50),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun SearchLabel(text: String) = Text(
    text,
    fontSize = 12.sp,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun SearchField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    secret: Boolean = false,
    modifier: Modifier = Modifier,
    resetKey: Any? = Unit,
) {
    var buffer by remember(resetKey) { mutableStateOf(value) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background, RoundedCornerShape(AppRadius.Medium))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (buffer.isEmpty()) {
            Text(placeholder, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        BasicTextField(
            value = buffer,
            onValueChange = {
                buffer = it
                onChange(it)
            },
            singleLine = true,
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            textStyle = TextStyle(fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.fillMaxWidth(),
        )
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
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}
