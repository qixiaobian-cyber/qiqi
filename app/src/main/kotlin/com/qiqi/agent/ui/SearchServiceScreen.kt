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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.browser.SearchConfig
import com.qiqi.agent.browser.SearchProvider
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/**
 * 搜索服务设置。
 *
 * 之前这一行是「尚未接入」的占位，现在能真的选后端、填地址和 Key。
 * 内置 Bing 开箱可用，另外两个给需要更高质量或自建的用户。
 */
@Composable
fun SearchServiceScreen(
    config: SearchConfig,
    message: String?,
    onChange: (SearchConfig) -> Unit,
    onBack: () -> Unit,
    onTest: () -> Unit,
) {
    var keyVisible by remember { mutableStateOf(false) }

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
                "搜索服务", fontWeight = FontWeight.Medium, modifier = Modifier.align(Alignment.Center),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(screenScroll("SearchServiceScreen.kt:0"))
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            message?.let { Notice(it) }

            Card {
                Label("后端")
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SearchProvider.entries.forEach { provider ->
                        val selected = config.provider == provider
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onChange(config.copy(provider = provider)) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    provider.label,
                                    fontSize = 14.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    provider.hint,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (selected) {
                                QiIcon(QiIcon.Check, size = 13.dp, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }

            when (config.provider) {
                SearchProvider.BING -> Card {
                    Text(
                        "内置 Bing 走公开结果页，不需要任何配置，开箱可用。" +
                            "如果经常搜不到结果，可以换成自建 SearXNG 或 Tavily。",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                SearchProvider.SEARXNG -> Card {
                    Label("实例地址")
                    Field(
                        value = config.baseUrl, onChange = { onChange(config.copy(baseUrl = it)) },
                        placeholder = "https://searx.example.com",
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "自建实例需要在 settings.yml 里打开 JSON 输出（search.formats 加 json），" +
                            "否则会返回 403。",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                SearchProvider.TAVILY -> Card {
                    Label("API Key")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.weight(1f)) {
                            Field(
                                value = config.apiKey,
                                onChange = { onChange(config.copy(apiKey = it)) },
                                placeholder = "tvly-...",
                                password = !keyVisible,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (keyVisible) "隐藏" else "显示",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.clickable { keyVisible = !keyVisible },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Key 只存在本机，随应用数据一起加密保存。",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Card {
                Label("每次返回条数：${config.limit}")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(3, 6, 10).forEach { count ->
                        val selected = config.limit == count
                        Surface(
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.background,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.clickable { onChange(config.copy(limit = count)) },
                        ) {
                            Text(
                                "$count 条",
                                fontSize = 12.sp,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth().clickable(onClick = onTest),
            ) {
                Box(modifier = Modifier.padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "测试搜索",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }

            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun Card(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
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
private fun Label(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 6.dp),
    )
}

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    password: Boolean = false,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background, RoundedCornerShape(AppRadius.Small))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (value.isEmpty()) {
            Text(placeholder, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            textStyle = TextStyle(
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface,
            ),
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
