package com.qiqi.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.voice.VoiceCallPhase

@Composable
internal fun VoiceStatusBar(
    active: Boolean,
    listening: Boolean,
    phase: VoiceCallPhase,
    partial: String,
    message: String?,
    error: String?,
    recording: Boolean,
    uploading: Boolean,
    onRetry: () -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit,
    onFinishSpeaking: () -> Unit,
) {
    val title = when {
        error != null -> "语音通话暂停"
        active && listening -> "正在听你说"
        active && phase == VoiceCallPhase.THINKING -> "七七正在思考"
        active && phase == VoiceCallPhase.SPEAKING -> "七七正在回答"
        listening -> "正在听写"
        else -> "语音输入"
    }
    val body = when {
        uploading -> "正在把录音发给识别服务…"
        recording -> partial.ifBlank { "正在录音，说完点「说完了」" }
        error != null -> error
        message != null -> message
        partial.isNotBlank() -> partial
        active -> "说完停一下，七七会自动回答"
        else -> "说话后会填入输入框"
    }
    val titleText = when {
        uploading -> "正在识别"
        recording -> "正在录音"
        else -> title
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shadowElevation = 5.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(38.dp).background(
                    if (error != null) MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                    RoundedCornerShape(14.dp),
                ),
                contentAlignment = Alignment.Center,
            ) {
                QiIcon(
                    if (active && phase == VoiceCallPhase.SPEAKING) QiIcon.Speaker else QiIcon.Mic,
                    size = 18.dp,
                    color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(titleText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(body, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
            if (recording) {
                SmallVoiceAction("说完了", onFinishSpeaking)
                Spacer(Modifier.width(6.dp))
            }
            if (error != null && active) {
                SmallVoiceAction("重试", onRetry)
                Spacer(Modifier.width(6.dp))
            }
            SmallVoiceAction(if (active) "结束" else "收起", if (active) onStop else onDismiss)
        }
    }
}

@Composable
private fun SmallVoiceAction(label: String, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(50),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
    }
}
