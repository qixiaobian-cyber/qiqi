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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.voice.EdgeProtocol
import com.qiqi.agent.voice.VoiceEngine
import com.qiqi.agent.voice.VoiceSettings
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/** 语音播报设置。开关只控制「自动念新回复」，单条朗读由消息旁的按钮负责。 */
@Composable
fun VoiceScreen(
    settings: VoiceSettings,
    onChange: (VoiceSettings) -> Unit,
    onBack: () -> Unit,
    onPreview: () -> Unit,
) {
    var voicePickerOpen by remember { mutableStateOf(false) }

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
                "语音播报", fontWeight = FontWeight.Medium, modifier = Modifier.align(Alignment.Center),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Card {
                Label("朗读引擎")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("系统语音", settings.engine == VoiceEngine.SYSTEM) {
                        onChange(settings.copy(engine = VoiceEngine.SYSTEM))
                    }
                    Chip("Edge 在线", settings.engine == VoiceEngine.EDGE) {
                        onChange(settings.copy(engine = VoiceEngine.EDGE))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (settings.engine == VoiceEngine.EDGE) {
                        "微软 Edge 的神经语音，中文自然很多，需要联网。"
                    } else {
                        "系统自带引擎，离线可用，音质取决于系统装的语音包。"
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (settings.engine == VoiceEngine.EDGE) {
                Card {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { voicePickerOpen = !voicePickerOpen },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Label("音色")
                            val current = EdgeProtocol.VOICES.firstOrNull { it.id == settings.edgeVoice }
                            Text(
                                current?.let { "${it.label} · ${it.hint}" } ?: settings.edgeVoice,
                                fontSize = 14.sp,
                            )
                        }
                        QiIcon(QiIcon.ChevronDown, size = 15.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    if (voicePickerOpen) {
                        Spacer(Modifier.height(10.dp))
                        EdgeProtocol.VOICES.forEach { voice ->
                            val selected = voice.id == settings.edgeVoice
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onChange(settings.copy(edgeVoice = voice.id))
                                        voicePickerOpen = false
                                    }
                                    .padding(vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        voice.label,
                                        fontSize = 14.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                    Text(
                                        voice.hint,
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

                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("失败时改用系统语音", fontSize = 13.sp)
                            Text(
                                "断网或服务端改动时至少还能出声",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.fallbackToSystem,
                            onCheckedChange = { onChange(settings.copy(fallbackToSystem = it)) },
                            colors = SwitchDefaults.colors(
                                checkedTrackColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                }
            }

            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("自动朗读回复", fontSize = 14.sp)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "每轮回复生成后自动念一遍",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.autoSpeak,
                        onCheckedChange = { onChange(settings.copy(autoSpeak = it)) },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                }

                Spacer(Modifier.height(18.dp))
                Label("语速 ${"%.1f".format(settings.rate)}×")
                Slider(
                    value = settings.rate,
                    onValueChange = { onChange(settings.copy(rate = it)) },
                    valueRange = VoiceSettings.MIN_RATE..VoiceSettings.MAX_RATE,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                    ),
                )

                Spacer(Modifier.height(6.dp))
                Label("音调 ${"%.1f".format(settings.pitch)}×")
                Slider(
                    value = settings.pitch,
                    onValueChange = { onChange(settings.copy(pitch = it)) },
                    valueRange = VoiceSettings.MIN_PITCH..VoiceSettings.MAX_PITCH,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                    ),
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth().clickable(onClick = onPreview),
            ) {
                Box(
                    modifier = Modifier.padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "试听",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
            Text(
                if (settings.engine == VoiceEngine.EDGE) {
                    "Edge 在线朗读调用微软的公开朗读通道，不需要填 API Key，" +
                        "但要把文本发到微软的服务器。代码块会被跳过并念一句提示。"
                } else {
                    "用系统自带的语音引擎，不需要联网。代码块会被跳过并念一句提示，" +
                        "Markdown 符号不会念出来。"
                },
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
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
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(50),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            label,
            fontSize = 12.sp,
            color = if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun Label(text: String) {
    Text(text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
