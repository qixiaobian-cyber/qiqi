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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.voice.EdgeProtocol
import com.qiqi.agent.voice.SpeechEngine
import com.qiqi.agent.voice.VoiceApiProtocol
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
    onChange: ((VoiceSettings) -> VoiceSettings) -> Unit,
    onProviderField: (String, (VoiceProviderProfile) -> VoiceProviderProfile) -> Unit,
    onAddProvider: () -> Unit,
    onAddBreezeProvider: () -> Unit,
    onOpenSpeech: () -> Unit,
    onRemoveProvider: (String) -> Unit,
    onRefreshModels: () -> Unit,
    onRefreshVoices: () -> Unit,
    onBack: () -> Unit,
    onPreview: () -> Unit,
) {
    val provider = settings.activeVoiceProvider
    val providerId = provider.id
    fun updateProvider(next: VoiceProviderProfile) {
        onProviderField(providerId) { if (it.id == next.id) next else it }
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
            modifier = Modifier.fillMaxSize().verticalScroll(screenScroll("VoiceScreen.kt:0"))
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
                    modifier = Modifier.horizontalScroll(screenScroll("VoiceScreen.kt:1")),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChoiceChip("系统语音", settings.engine == VoiceEngine.SYSTEM) {
                        onChange { it.copy(engine = VoiceEngine.SYSTEM) }
                    }
                    ChoiceChip("Edge 在线", settings.engine == VoiceEngine.EDGE) {
                        onChange { it.copy(engine = VoiceEngine.EDGE) }
                    }
                    ChoiceChip("第三方服务", settings.engine == VoiceEngine.OPENAI) {
                        onChange { it.copy(engine = VoiceEngine.OPENAI) }
                    }
                }
            }

            if (settings.engine == VoiceEngine.OPENAI) {
                Card {
                    SectionTitle("第三方服务", "可以同时保存多家，当前只使用高亮的这一家")
                    Row(
                        modifier = Modifier.horizontalScroll(screenScroll("VoiceScreen.kt:2")),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        settings.voiceProviders.forEach { item ->
                            ChoiceChip(item.name.ifBlank { "未命名服务" }, item.id == provider.id) {
                                onChange { it.copy(activeVoiceProviderId = item.id) }
                            }
                        }
                        ChoiceChip("＋ OpenAI 兼容", false, onAddProvider)
                    ChoiceChip("＋ Breeze", false, onAddBreezeProvider)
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

                    FieldLabel("接口协议")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VoiceApiProtocol.entries.forEach { protocol ->
                            ChoiceChip(protocol.label, protocol == provider.protocol) {
                                onProviderField(providerId) { p -> p.withProtocol(protocol) }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    FieldLabel("服务名称")
                    VoiceField(provider.name, { onProviderField(providerId) { p -> p.copy(name = it) } }, "例如：硅基流动", resetKey = provider.id to provider.protocol)
                    Spacer(Modifier.height(10.dp))
                    FieldLabel("服务地址")
                    VoiceField(
                        provider.baseUrl,
                        { onProviderField(providerId) { p -> p.copy(baseUrl = it) } },
                        if (provider.protocol == VoiceApiProtocol.BREEZE) "https://api.breeze.blue" else "https://api.openai.com/v1",
                        resetKey = provider.id to provider.protocol,
                    )
                    Spacer(Modifier.height(10.dp))
                    FieldLabel(if (provider.protocol == VoiceApiProtocol.BREEZE) "API Key（brz_…）" else "API Key")
                    VoiceField(provider.apiKey, { onProviderField(providerId) { p -> p.copy(apiKey = it) } }, if (provider.protocol == VoiceApiProtocol.BREEZE) "brz_…" else "sk-…", secret = true, resetKey = provider.id to provider.protocol)
                    Spacer(Modifier.height(10.dp))
                    if (provider.protocol == VoiceApiProtocol.OPENAI) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                FieldLabel("Key 请求头")
                                VoiceField(provider.apiKeyHeader, { onProviderField(providerId) { p -> p.copy(apiKeyHeader = it) } }, "Authorization", resetKey = provider.id to provider.protocol)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                FieldLabel("Key 前缀")
                                VoiceField(provider.apiKeyPrefix, { onProviderField(providerId) { p -> p.copy(apiKeyPrefix = it) } }, "Bearer ", resetKey = provider.id to provider.protocol)
                            }
                        }
                    } else {
                        Text("鉴权请求头固定为 xi-api-key，前缀留空。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(14.dp))

                    FieldLabel("模型")
                    CatalogField(
                        providerId = provider.id,
                        value = provider.model,
                        placeholder = "输入模型 ID 或从目录选择",
                        options = provider.models.map { it.id to it.label },
                        busy = catalogBusy == "models",
                        onValue = { onProviderField(providerId) { p -> p.copy(model = it) } },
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
                        onValue = { onProviderField(providerId) { p -> p.copy(voice = it) } },
                        onRefresh = onRefreshVoices,
                    )
                    Spacer(Modifier.height(10.dp))
                    FieldLabel("语气指令（可选）")
                    VoiceField(provider.instructions, { onProviderField(providerId) { p -> p.copy(instructions = it) } }, "温柔、自然、语速平稳", resetKey = provider.id to provider.protocol)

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
                                if (provider.protocol == VoiceApiProtocol.BREEZE)
                                    "Breeze 的模型是 GET /v1/models，音色是 GET /v1/voices；音色需拉取后选中 voice_id。朗读使用 /v1/text-to-speech/{voice_id}。"
                                else
                                    "模型默认从 /models 拉取。音色接口不是 OpenAI 标准，按供应商填写路径；留空时仍可手动输入音色。",
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(10.dp))
                            FieldLabel("模型目录路径")
                            VoiceField(provider.modelsPath, { onProviderField(providerId) { p -> p.copy(modelsPath = it) } }, "/models", resetKey = provider.id to provider.protocol)
                            Spacer(Modifier.height(8.dp))
                            FieldLabel("音色目录路径（可选）")
                            VoiceField(provider.voicesPath, { onProviderField(providerId) { p -> p.copy(voicesPath = it) } }, "/voices", resetKey = provider.id to provider.protocol)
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
                            modifier = Modifier.fillMaxWidth().clickable { onChange { it.copy(edgeVoice = voice.id) } }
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
                SectionTitle("语音输入与通话", "识别模型使用上方「语音识别」的设置，朗读继续走当前朗读引擎")
                Text(
                    "聊天页「+」→ 语音通话：识别一句后自动发送，七七朗读回答后继续听。系统识别说完自动结束；第三方识别录音时需要点「说完了」。",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Card {
                SectionTitle("使用方式", "这些开关不影响供应商配置")
                SettingRow("自动朗读回复", "每轮回复结束后自动念一遍", settings.autoSpeak) {
                    onChange { s -> s.copy(autoSpeak = it) }
                }
                Spacer(Modifier.height(12.dp))
                SettingRow("在线失败回退系统语音", "网络失败时仍然可以听到回复", settings.fallbackToSystem) {
                    onChange { s -> s.copy(fallbackToSystem = it) }
                }
                Spacer(Modifier.height(16.dp))
                FieldLabel("语速 ${"%.1f".format(settings.rate)}×")
                Slider(
                    value = settings.rate,
                    onValueChange = { onChange { s -> s.copy(rate = it) } },
                    valueRange = VoiceSettings.MIN_RATE..VoiceSettings.MAX_RATE,
                    colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary),
                )
                FieldLabel("音调 ${"%.1f".format(settings.pitch)}×")
                Slider(
                    value = settings.pitch,
                    onValueChange = { onChange { s -> s.copy(pitch = it) } },
                    valueRange = VoiceSettings.MIN_PITCH..VoiceSettings.MAX_PITCH,
                    colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary),
                )
            }

            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = MaterialTheme.colorScheme.background, shape = RoundedCornerShape(14.dp), modifier = Modifier.size(42.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            QiIcon(QiIcon.Mic, size = 20.dp, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("语音识别", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (settings.asrEngine == SpeechEngine.OPENAI) "第三方转写 · ${settings.activeSpeechProvider.model}" else "系统识别",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.onSurface,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.clickable(onClick = onOpenSpeech),
                    ) {
                        Text("设置", fontSize = 12.sp, color = MaterialTheme.colorScheme.surface, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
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
    // 点选目录项是程序性改值，抬一下 resetKey 让输入框接住新值
    var pickToken by remember(providerId) { mutableStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            VoiceField(value, onValue, placeholder, modifier = Modifier.weight(1f), resetKey = pickToken)
            Spacer(Modifier.width(8.dp))
            SmallAction(if (busy) "拉取中" else "拉取", enabled = !busy, onClick = onRefresh)
        }
        if (options.isNotEmpty()) {
            VoiceField(query, { query = it }, "在已拉取目录中搜索", modifier = Modifier.fillMaxWidth(), resetKey = providerId)
            val filtered = options.filter { (id, label) ->
                query.isBlank() || id.contains(query, ignoreCase = true) || label.contains(query, ignoreCase = true)
            }
            if (filtered.isEmpty()) {
                Text("没有匹配项；仍可在上方手动填写 ID。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(modifier = Modifier.horizontalScroll(screenScroll("VoiceScreen.kt:3")), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                filtered.take(24).forEach { (id, label) ->
                    Surface(
                        color = if (id == value) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.background,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.clickable { pickToken += 1; onValue(id) },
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
    resetKey: Any? = Unit,
) {
    // 本地缓冲是唯一真相：每敲一个字都要经 ViewModel → StateFlow → 加密存储往返，
    // 迟到的旧值回写会覆盖刚输入的字符（表现为地址少一个字母、目录拉取报解析失败）。
    // 只有程序性变更（切换供应商、切换协议、点选目录项）才通过 resetKey 重新取值。
    var buffer by remember(resetKey) { mutableStateOf(value) }
    val latest by rememberUpdatedState(value)
    LaunchedEffect(resetKey) { buffer = latest }
    Box(modifier = modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background, RoundedCornerShape(AppRadius.Medium)).padding(horizontal = 12.dp, vertical = 10.dp)) {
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
