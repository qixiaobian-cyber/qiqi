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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.voice.SpeechApiProtocol
import com.qiqi.agent.voice.SpeechEngine
import com.qiqi.agent.voice.SpeechProviderProfile
import com.qiqi.agent.voice.VoiceSettings
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/** 语音识别设置：独立页面，识别供应商与模型的选择方式和语音合成保持一致。 */
@Composable
fun SpeechScreen(
    settings: VoiceSettings,
    catalogBusy: String?,
    catalogMessage: String?,
    onChange: ((VoiceSettings) -> VoiceSettings) -> Unit,
    onProviderField: (String, (SpeechProviderProfile) -> SpeechProviderProfile) -> Unit,
    onAddProvider: () -> Unit,
    onAddTeleAiShortProvider: () -> Unit,
    onAddTeleAiXingProvider: () -> Unit,
    onAddXingPreviewProvider: () -> Unit,
    onRemoveProvider: (String) -> Unit,
    onRefreshModels: () -> Unit,
    onBack: () -> Unit,
) {
    val provider = settings.activeSpeechProvider
    val providerId = provider.id

    Column(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding(),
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
                Text("语音识别", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text("把你说的话转成文字", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(screenScroll("SpeechScreen.kt:0"))
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(AppRadius.Large),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text("识别引擎", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.surface)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "默认使用设备自带的语音识别，说完自动结束。也可以换成第三方转写服务：同样可以保存多家，模型可以拉取。",
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                    )
                }
            }

            SpeechCard {
                SpeechSectionTitle("识别方式", "系统识别不产生费用，第三方识别按服务计费")
                Row(
                    modifier = Modifier.horizontalScroll(screenScroll("SpeechScreen.kt:1")),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SpeechChoice("系统识别（默认）", settings.asrEngine == SpeechEngine.SYSTEM) {
                        onChange { it.copy(asrEngine = SpeechEngine.SYSTEM) }
                    }
                    SpeechChoice("第三方转写", settings.asrEngine == SpeechEngine.OPENAI) {
                        onChange { it.copy(asrEngine = SpeechEngine.OPENAI) }
                    }
                }
            }

            if (settings.asrEngine == SpeechEngine.OPENAI) {
                SpeechCard {
                    SpeechSectionTitle("第三方转写服务", "可以同时保存多家，当前只使用高亮的这一家")
                    Row(
                        modifier = Modifier.horizontalScroll(screenScroll("SpeechScreen.kt:2")),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        settings.speechProviders.forEach { item ->
                            SpeechChoice(item.name.ifBlank { "未命名服务" }, item.id == provider.id) {
                                onChange { it.copy(activeSpeechProviderId = item.id) }
                            }
                        }
                        SpeechChoice("＋ OpenAI 兼容", false, onAddProvider)
                        SpeechChoice("＋ 天翼短语音", false, onAddTeleAiShortProvider)
                        SpeechChoice("＋ Xing 实时", false, onAddTeleAiXingProvider)
                        SpeechChoice("＋ Xing Preview", false, onAddXingPreviewProvider)
                    }
                    Spacer(Modifier.height(14.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(provider.name.ifBlank { "未命名服务" }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text("${provider.protocol.label} · 独立保存地址、Key、模型和语言", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (settings.speechProviders.size > 1) {
                            SpeechSmallAction("删除") { onRemoveProvider(provider.id) }
                        }
                    }
                    Spacer(Modifier.height(12.dp))

                    SpeechLabel("服务名称")
                    SpeechField(provider.name, { onProviderField(providerId) { p -> p.copy(name = it) } }, "例如：硅基流动", resetKey = "${provider.id}:${provider.protocol.id}")
                    Spacer(Modifier.height(10.dp))
                    SpeechLabel("识别协议")
                    Row(modifier = Modifier.horizontalScroll(screenScroll("SpeechScreen.kt:4")), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SpeechApiProtocol.entries.forEach { protocol ->
                            SpeechChoice(protocol.label, provider.protocol == protocol) {
                                onProviderField(providerId) { p -> p.withProtocol(protocol) }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    SpeechLabel("识别服务地址")
                    SpeechField(provider.baseUrl, { onProviderField(providerId) { p -> p.copy(baseUrl = it) } }, "https://api-maas.teleai.com.cn", resetKey = "${provider.id}:${provider.protocol.id}")
                    Spacer(Modifier.height(10.dp))
                    SpeechLabel("识别 API Key")
                    SpeechField(provider.apiKey, { onProviderField(providerId) { p -> p.copy(apiKey = it) } }, "sk-…", secret = true, resetKey = "${provider.id}:${provider.protocol.id}")
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            SpeechLabel("Key 请求头")
                            SpeechField(provider.apiKeyHeader, { onProviderField(providerId) { p -> p.copy(apiKeyHeader = it) } }, "Authorization", resetKey = "${provider.id}:${provider.protocol.id}")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            SpeechLabel("Key 前缀")
                            SpeechField(provider.apiKeyPrefix, { onProviderField(providerId) { p -> p.copy(apiKeyPrefix = it) } }, "Bearer ", resetKey = "${provider.id}:${provider.protocol.id}")
                        }
                    }
                    Spacer(Modifier.height(14.dp))

                    SpeechLabel("识别模型")
                    SpeechCatalogField(
                        providerId = "${provider.id}:${provider.protocol.id}",
                        value = provider.model,
                        placeholder = "输入模型 ID 或从目录选择",
                        options = provider.models.map { it.id to it.label },
                        busy = catalogBusy == "speech-models",
                        onValue = { onProviderField(providerId) { p -> p.copy(model = it) } },
                        onRefresh = onRefreshModels,
                    )
                    Spacer(Modifier.height(10.dp))
                    SpeechLabel("识别语言（ISO 639-1，可留空）")
                    SpeechField(provider.language, { onProviderField(providerId) { p -> p.copy(language = it) } }, "zh", resetKey = "${provider.id}:${provider.protocol.id}")

                    Spacer(Modifier.height(14.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        shape = RoundedCornerShape(AppRadius.Medium),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("目录与接口", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                when (provider.protocol) {
                                    SpeechApiProtocol.OPENAI -> "OpenAI 兼容：WAV 录音上传到 /audio/transcriptions（multipart 的 file + model）。Xing Preview 预设可在硅基流动调用。"
                                    SpeechApiProtocol.TELEAI_SHORT -> "天翼短语音：16 kHz 单声道 PCM Base64，POST /aipaas/voice/v1/asr/short；60 秒以内。"
                                    SpeechApiProtocol.TELEAI_XING_STREAM -> "天翼 Xing 实时：WebSocket 按 200 ms PCM 分片发送，结束后合并识别文本。"
                                },
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(10.dp))
                            SpeechLabel("模型目录路径")
                            SpeechField(provider.modelsPath, { onProviderField(providerId) { p -> p.copy(modelsPath = it) } }, "/models", resetKey = "${provider.id}:${provider.protocol.id}")
                            Spacer(Modifier.height(8.dp))
                            SpeechLabel(if (provider.protocol == SpeechApiProtocol.TELEAI_XING_STREAM) "WebSocket 接口路径" else "转写接口路径")
                            SpeechField(provider.transcribePath, { onProviderField(providerId) { p -> p.copy(transcribePath = it) } }, "/audio/transcriptions", resetKey = "${provider.id}:${provider.protocol.id}")
                        }
                    }
                    catalogMessage?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            SpeechCard {
                SpeechSectionTitle("怎么用", "识别结果先填进输入框，确认后再发")
                Text(
                    "聊天页输入栏空着时会显示麦克风按钮，点一下开始听写。\n「+」菜单里的「语音通话」会连续听写、自动发送并朗读回答。",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SpeechCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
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
private fun SpeechSectionTitle(title: String, subtitle: String) {
    Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(3.dp))
    Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun SpeechChoice(label: String, selected: Boolean, onClick: () -> Unit) {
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
private fun SpeechSmallAction(label: String, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(50),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
    }
}

@Composable
private fun SpeechLabel(text: String) = Text(text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun SpeechCatalogField(
    providerId: String,
    value: String,
    placeholder: String,
    options: List<Pair<String, String>>,
    busy: Boolean,
    onValue: (String) -> Unit,
    onRefresh: () -> Unit,
) {
    var query by remember(providerId) { mutableStateOf("") }
    // 点选目录项是程序性改值，抬一下 resetKey 让输入框接住新值
    var pickToken by remember(providerId) { mutableStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SpeechField(value, onValue, placeholder, modifier = Modifier.weight(1f), resetKey = pickToken)
            Spacer(Modifier.width(8.dp))
            SpeechSmallAction(if (busy) "拉取中" else "拉取", onClick = onRefresh)
        }
        if (options.isNotEmpty()) {
            SpeechField(query, { query = it }, "在已拉取目录中搜索", modifier = Modifier.fillMaxWidth(), resetKey = providerId)
            val filtered = options.filter { (id, label) ->
                query.isBlank() || id.contains(query, ignoreCase = true) || label.contains(query, ignoreCase = true)
            }
            if (filtered.isEmpty()) {
                Text("没有匹配项；仍可在上方手动填写 ID。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(modifier = Modifier.horizontalScroll(screenScroll("SpeechScreen.kt:3")), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                filtered.take(24).forEach { (id, label) ->
                    Surface(
                        color = if (id == value) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.background,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.clickable { pickToken += 1; onValue(id) },
                    ) {
                        Text(
                            label,
                            fontSize = 11.sp,
                            color = if (id == value) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeechField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    secret: Boolean = false,
    modifier: Modifier = Modifier,
    resetKey: Any? = Unit,
) {
    // 本地缓冲是唯一真相：每敲一个字都要经 ViewModel → StateFlow → 加密存储往返，
    // 迟到的旧值回写会覆盖刚输入的字符（表现为地址少一个字母、接口解析失败）。
    var buffer by remember(resetKey) { mutableStateOf(value) }
    Box(
        modifier = modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.background, RoundedCornerShape(AppRadius.Medium))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (buffer.isEmpty()) Text(placeholder, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.foundation.text.BasicTextField(
            value = buffer,
            onValueChange = {
                buffer = it
                onChange(it)
            },
            singleLine = true,
            visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
