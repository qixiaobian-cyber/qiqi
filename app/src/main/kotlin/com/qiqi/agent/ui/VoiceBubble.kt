package com.qiqi.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.ui.theme.ScrimNone
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/**
 * 语音条。宽窄跟时长走，点一下播放，长按可以转文字。
 *
 * 不复用 [AudioPlayerBar]：那个是音乐卡片，有封面位和拖动条，用在语音上太重。
 * 语音条要的是一眼看出「这是段话、多长」，所以做成气泡。
 */
@Composable
fun VoiceBubble(
    clip: AudioClip,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    /** 取这条语音的文字稿。语音是合成出来的，文字稿直接存着，不用跑识别。 */
    transcript: () -> String? = { null },
) {
    val playback by AudioPlayer.state.collectAsState()
    val isCurrent = playback.clip?.source == clip.source
    val playing = isCurrent && playback.playing

    var menuOpen by remember { mutableStateOf(false) }
    // 转出来的文字。null 表示还没转，空串表示转过了但没文字。
    var shownText by remember(clip.source) { mutableStateOf<String?>(null) }

    // 时长从文件名里的标记读，读不到按 1 秒算，只影响宽度
    val seconds = clip.seconds.coerceIn(1, 60)

    // 波形跟着播放位置跳。用进度而不是当前时间：Compose 不会因为时间流逝
    // 而重组，直接读 currentTimeMillis 的话波形永远是静止的。
    val progress = if (isCurrent && playback.durationMs > 0) {
        playback.positionMs.toFloat() / playback.durationMs
    } else 0f

    Column(modifier = modifier, horizontalAlignment = Alignment.Start) {
        Surface(
            color = if (playing) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(AppRadius.Medium),
            modifier = Modifier
                .widthIn(min = 108.dp, max = 240.dp)
                .pointerInput(clip.source) {
                    detectTapGestures(
                        onTap = { onToggle() },
                        onLongPress = { menuOpen = true },
                    )
                },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(
                            if (playing) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.primary
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (playing) "❚❚" else "▶",
                        fontSize = 12.sp,
                        color = if (playing) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onPrimary,
                    )
                }

                Spacer(Modifier.width(10.dp))

                Waveform(
                    playing = playing,
                    progress = progress,
                    color = if (playing) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.primary,
                )

                Spacer(Modifier.width(10.dp))

                Text(
                    text = "${seconds}\"",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (playing) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }

        // 转出来的文字接在语音条下方，样式与普通文字消息一致
        shownText?.let { text ->
            Spacer(Modifier.height(6.dp))
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(AppRadius.Medium),
                border = cardBorderStroke(),
                modifier = Modifier.widthIn(max = 300.dp),
            ) {
                Text(
                    text = text.ifBlank { "（这条语音没有文字稿）" },
                    fontSize = 16.sp,
                    lineHeight = 26.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
    }

    if (menuOpen) {
        VoiceActionSheet(
            onTranscribe = {
                menuOpen = false
                shownText = transcript()
            },
            onDismiss = { menuOpen = false },
        )
    }
}

/** 长按语音条弹的底部面板，样式与消息菜单一致。 */
@Composable
private fun VoiceActionSheet(onTranscribe: () -> Unit, onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimNone)
            .clickable(onClick = onDismiss),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = AppRadius.Large, topEnd = AppRadius.Large),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(vertical = 10.dp)) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(36.dp)
                        .height(4.dp)
                        .background(
                            MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(50),
                        ),
                )
                Spacer(Modifier.height(8.dp))
                VoiceSheetItem("转文字", onTranscribe)
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun VoiceSheetItem(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        fontSize = 16.sp,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
    )
}

/**
 * 几根高度不一的竖条，播放时随进度点亮。
 *
 * 不做真实波形分析：语音条很短，用户要的是「在响」这个反馈，
 * 真解音频算振幅反而拖慢渲染。
 */
@Composable
private fun Waveform(
    playing: Boolean,
    progress: Float,
    color: androidx.compose.ui.graphics.Color,
) {
    val bars = listOf(0.4f, 0.7f, 1f, 0.6f, 0.9f, 0.5f, 0.8f, 0.45f)
    val litCount = if (playing) (progress * bars.size).toInt() else -1
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        bars.forEachIndexed { index, ratio ->
            val lit = index <= litCount
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height((16 * ratio).dp)
                    .clip(CircleShape)
                    .background(
                        if (lit) color
                        else color.copy(alpha = if (playing) 0.35f else 0.55f)
                    ),
            )
        }
    }
}
