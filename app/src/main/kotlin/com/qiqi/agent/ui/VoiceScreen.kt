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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import com.qiqi.agent.voice.EdgeProtocol
import com.qiqi.agent.voice.VoiceEngine
import com.qiqi.agent.voice.VoiceProviderProfile
import com.qiqi.agent.voice.VoiceSettings
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

@Composable
fun VoiceScreen(
    settings: VoiceSettings,
    catalogBusy: String?,
    catalogMessage: String?,
    onChange: (VoiceSettings) -> Unit,
    onAddProvider: () -> Unit,
    onRemoveProvider: (String) -> Unit,
    onRefreshModels: () -> Unit,
    onRefreshVoices: () -> Unit,
    onBack: () -> Unit,
    onPreview: () -> Unit,
) {
    val provider = settings.activeVoiceProvider
    fun updateProvider(next: VoiceProviderProfile) {
        onChange(settings.copy(voiceProviders = settings.voiceProviders.map { if (it.id == next.id) next else it }))
    }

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
                Text("语音", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text("朗读、听写和通话", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Surface(
                color = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(50),
                modifier = Modifier.clickable(onClick = onPreview),
            ) {
                Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    QiIcon(QiIcon.Play, size = 14.dp, color = MaterialTheme.colorScheme.surface)
                    Spacer(Modifier.width(6.dp))
                    Text("试听", fontSize = 13.sp, color = MaterialTheme.colorScheme.surface)
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(AppRadius.Large),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text("让七七开口，也听得见你", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.surface)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "朗读负责回答，语音输入负责听写。聊天页的「+」菜单里可以随时进入语音通话模式。",
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                    )
                }
            }

            Card {
                SectionTitle("朗读引擎", "先选来源，再配置具体服务")
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChoiceChip("系统语音", settings.engine == VoiceEngine.SYSTEM) {
                        onChange(settings.copy(engine = VoiceEngine.SYSTEM))
                    }
                    ChoiceChip("Edge 在线", settings.engine == VoiceEngine.EDGE) {
                        onChange(settings.copy(engine = VoiceEngine.EDGE))
                    }
                    ChoiceChip("第三方服务", settings.engine == VoiceEngine.OPENAI) {
                        onChange(settings.copy(engine = VoiceEngine.OPENAI))
                    }
                }
            }

            if (settings.engine == VoiceEngine.OPENAI) {
                Card {
                    SectionTitle("第三方服务", "可以同时保存多家，当前只使用高亮的这一家")
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        settings.voiceProviders.forEach { item ->
                            ChoiceChip(item.name.ifBlank { "未命名服务" }, item.id == provider.id) {
                                onChange(settings.copy(activeVoiceProviderId = item.id))
                            }
                        }
                        ChoiceChip("＋ 添加服务", false, onAddProvider)
                    }
                    Spacer(Modifier.height(14.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(provider.name.ifBlank { "未命名服务" }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text("独立保存地址、Key、模型和音色", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (settings.voiceProviders.size > 1) {
                            SmallAction("删除", enabled = true) { onRemoveProvider(provider.id) }
                        }
                    }
                    Spacer(Modifier.height(12.dp))

                    FieldLabel("服务名称")
                    VoiceField(provider.name, { updateProvider(provider.copy(name = it)) }, "例如：硅基流动")
                    Spacer(Modifier.height(10.dp))
                    FieldLabel("服务地址")
                    VoiceField(provider.baseUrl, { updateProvider(provider.copy(baseUrl = it)) }, "https://api.openai.com/v1")
                    Spacer(Modifier.height(10.dp))
                    FieldLabel("API Key")
                    VoiceField(provider.apiKey, { updateProvider(provider.copy(apiKey = it)) }, "sk-…", secret = true)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            FieldLabel("Key 请求头")
                            VoiceField(provider.apiKeyHeader, { updateProvider(provider.copy(apiKeyHeader = it)) }, "Authorization")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            FieldLabel("Key 前缀")
                            VoiceField(provider.apiKeyPrefix, { updateProvider(provider.copy(apiKeyPrefix = it)) }, "Bearer ")
                        }
                    }
                    Spacer(Modifier.height(14.dp))

                    FieldLabel("模型")
                    CatalogField(
                        providerId = provider.id,
                        value = provider.model,
                        placeholder = "输入模型 ID 或从目录选择",
                        options = provider.models.map { it.id to it.label },
                        busy = catalogBusy == "models",
                        onValue = { updateProvider(provider.copy(model = it)) },
                        onRefresh = onRefreshModels,
                    )
                    Spacer(Modifier.height(10.dp))
                    FieldLabel("音色")
                    CatalogField(
                        providerId = provider.id,
                        value = provider.voice,
                        placeholder = "输入音色 ID 或从目录选择",
                        options = provider.voices.map { it.id to listOfNotNull(it.label, it.locale.takeIf(String::isNotBlank)).joinToString(" · ") },
                        busy = catalogBusy == "voices",
                        onValue = { updateProvider(provider.copy(voice = it)) },
                        onRefresh = onRefreshVoices,
                    )
                    Spacer(Modifier.height(10.dp))
                    FieldLabel("语气指令（可选）")
                    VoiceField(provider.instructions, { updateProvider(provider.copy(instructions = it)) }, "温柔、自然、语速平稳")

                    Spacer(Modifier.height(14.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        shape = RoundedCornerShape(AppRadius.Medium),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("目录发现", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "模型默认从 /models 拉取。音色接口不是 OpenAI 标准，按供应商填写路径；留空时仍可手动输入音色。",
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(10.dp))
                            FieldLabel("模型目录路径")
                            VoiceField(provider.modelsPath, { updateProvider(provider.copy(modelsPath = it)) }, "/models")
                            Spacer(Modifier.height(8.dp))
                            FieldLabel("音色目录路径（可选）")
                            VoiceField(provider.voicesPath, { updateProvider(provider.copy(voicesPath = it)) }, "/voices")
                        }
                    }
                    catalogMessage?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            if (settings.engine == VoiceEngine.EDGE) {
                Card {
                    SectionTitle("Edge 音色", "内置微软公开音色目录")
                    val current = EdgeProtocol.VOICES.firstOrNull { it.id == settings.edgeVoice }
                    Text(current?.let { "${it.label} · ${it.hint}" } ?: settings.edgeVoice, fontSize = 14.sp)
                    Spacer(Modifier.height(8.dp))
                    EdgeProtocol.VOICES.forEach { voice ->
                        val selected = voice.id == settings.edgeVoice
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { onChange(settings.copy(edgeVoice = voice.id)) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(voice.label, fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                                Text(voice.hint, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (selected) QiIcon(QiIcon.Check, size = 15.dp, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            Card {
                SectionTitle("使用方式", "这些开关不影响供应商配置")
                SettingRow("自动朗读回复", "每轮回复结束后自动念一遍", settings.autoSpeak) {
                    onChange(settings.copy(autoSpeak = it))
                }
                Spacer(Modifier.height(12.dp))
                SettingRow("在线失败回退系统语音", "网络失败时仍然可以听到回复", settings.fallbackToSystem) {
                    onChange(settings.copy(fallbackToSystem = it))
                }
                Spacer(Modifier.height(16.dp))
                FieldLabel("语速 ${"%.1f".format(settings.rate)}×")
                Slider(
                    value = settings.rate,
                    onValueChange = { onChange(settings.copy(rate = it)) },
                    valueRange = VoiceSettings.MIN_RATE..VoiceSettings.MAX_RATE,
                    colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary),
                )
                FieldLabel("音调 ${"%.1f".format(settings.pitch)}×")
                Slider(
                    value = settings.pitch,
                    onValueChange = { onChange(settings.copy(pitch = it)) },
                    valueRange = VoiceSettings.MIN_PITCH..VoiceSettings.MAX_PITCH,
                    colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary),
                )
            }

            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = MaterialTheme.colorScheme.background, shape = RoundedCornerShape(14.dp), modifier = Modifier.size(42.dp)) {
                        Box(contentAlignment = Alignment.Center) { QiIcon(QiIcon.Mic, size = 20.dp, color = MaterialTheme.colorScheme.onSurface) }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("语音输入与通话", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "聊天页「+」→ 语音通话：识别一句后自动发送，七七朗读回答后继续听。语音转写由设备当前的识别服务处理。",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Card(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(AppRadius.Large), border = cardBorderStroke(), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String) {
    Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(3.dp))
    Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.background, shape = RoundedCornerShape(50), modifier = Modifier.clickable(onClick = onClick)) {
        Text(label, fontSize = 12.sp, color = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
    }
}

@Composable
private fun SmallAction(label: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background, shape = RoundedCornerShape(50), modifier = Modifier.clickable(enabled = enabled, onClick = onClick)) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
    }
}

@Composable
private fun SettingRow(title: String, subtitle: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp)
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChecked, colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary))
    }
}

@Composable
private fun CatalogField(
    providerId: String,
    value: String,
    placeholder: String,
    options: List<Pair<String, String>>,
    busy: Boolean,
    onValue: (String) -> Unit,
    onRefresh: () -> Unit,
) {
    var query by remember(providerId) { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            VoiceField(value, onValue, placeholder, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            SmallAction(if (busy) "拉取中" else "拉取", enabled = !busy, onClick = onRefresh)
        }
        if (options.isNotEmpty()) {
            VoiceField(query, { query = it }, "在已拉取目录中搜索", modifier = Modifier.fillMaxWidth())
            val filtered = options.filter { (id, label) ->
                query.isBlank() || id.contains(query, ignoreCase = true) || label.contains(query, ignoreCase = true)
            }
            if (filtered.isEmpty()) {
                Text("没有匹配项；仍可在上方手动填写 ID。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                filtered.take(24).forEach { (id, label) ->
                    Surface(
                        color = if (id == value) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.background,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.clickable { onValue(id) },
                    ) {
                        Text(label, fontSize = 11.sp, color = if (id == value) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun FieldLabel(text: String) = Text(text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun VoiceField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    secret: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background, RoundedCornerShape(AppRadius.Medium)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        if (value.isEmpty()) Text(placeholder, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.foundation.text.BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
