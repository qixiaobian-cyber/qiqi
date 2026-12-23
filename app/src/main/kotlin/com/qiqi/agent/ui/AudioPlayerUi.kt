package com.qiqi.agent.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.controlSurface

/**
 * 播放页，按网易云的样式做。
 *
 * 上半部分是黑胶唱片 + 唱臂，下半部分是进度条与播放控制，
 * 点唱片切到歌词视图（沉浸式，当前行高亮居中）。
 */
@Composable
fun AudioPlayerScreen(onBack: () -> Unit, onToggle: () -> Unit, onSeek: (Float) -> Unit) {
    val playback by AudioPlayer.state.collectAsState()
    var showLyrics by remember { mutableStateOf(false) }
    val clip = playback.clip

    // 网易云的底色是深色渐变，与 App 其它页面不同；这里保持同样的沉浸感
    val backdrop = Brush.verticalGradient(
        listOf(Color(0xFF2A2A2E), Color(0xFF161618)),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(backdrop)
            .statusBarsPadding(),
    ) {
        // 顶栏：收起箭头 + 标题 + 右侧按钮
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
            Surface(
                color = Color.White.copy(alpha = 0.10f),
                shape = CircleShape,
                modifier = Modifier.size(38.dp).clickable(onClick = onBack),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    QiIcon(QiIcon.ChevronDown, size = 17.dp, color = Color.White)
                }
            }
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = if (showLyrics) "歌词" else (clip?.label ?: "正在播放"),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (showLyrics && clip != null) {
                    Text(
                        text = clip.label,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.55f),
                        maxLines = 1,
                    )
                }
            }
            Surface(
                color = Color.White.copy(alpha = 0.10f),
                shape = CircleShape,
                modifier = Modifier.align(Alignment.CenterEnd).size(38.dp)
                    .clickable { showLyrics = !showLyrics },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = if (showLyrics) "◎" else "≡",
                        fontSize = 15.sp,
                        color = Color.White,
                    )
                }
            }
        }

        if (clip == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("没有正在播放的音频", fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f))
            }
            return@Column
        }

        if (showLyrics && playback.hasLyrics) {
            LyricsView(
                lyrics = playback.lyrics,
                plain = playback.plainLyrics,
                currentIndex = playback.currentLyricIndex,
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(Modifier.height(6.dp))
            VinylView(
                playing = playback.playing,
                cover = playback.cover,
                onClick = { if (playback.hasLyrics) showLyrics = true },
                modifier = Modifier.weight(1f),
            )
        }

        // 进度
        Column(modifier = Modifier.padding(horizontal = 22.dp)) {
            Slider(
                value = playback.progress,
                onValueChange = onSeek,
                enabled = playback.durationMs > 0,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White.copy(alpha = 0.85f),
                    inactiveTrackColor = Color.White.copy(alpha = 0.20f),
                ),
                modifier = Modifier.fillMaxWidth().height(28.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(formatDuration(playback.positionMs), fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f))
                Text(formatDuration(playback.durationMs), fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f))
            }
        }

        // 控制条
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            CircleControl(QiIcon.Refresh, size = 34) { onSeek(0f) }
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(onClick = onToggle),
                contentAlignment = Alignment.Center,
            ) {
                QiIcon(
                    if (playback.playing) QiIcon.Pause else QiIcon.Play,
                    size = 24.dp,
                    color = Color(0xFF1A1A1A),
                    stroke = 2.dp,
                )
            }
            CircleControl(QiIcon.List, size = 34) { showLyrics = !showLyrics }
        }

        playback.error?.let { error ->
            Text(
                text = error,
                fontSize = 12.sp,
                color = Color(0xFFFF8A8A),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 4.dp),
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun CircleControl(icon: QiIcon, size: Int, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(size.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        QiIcon(icon, size = (size / 2f).dp, color = Color.White.copy(alpha = 0.85f))
    }
}

/**
 * 黑胶唱片 + 唱臂。
 *
 * 唱片只在播放时旋转：暂停时停在当前角度，与真实唱机一致。
 */
@Composable
private fun VinylView(
    playing: Boolean,
    cover: ByteArray,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 用一个持续增长的动画值，暂停时停止推进而不是归零
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(playing) {
        if (playing) {
            rotation.animateTo(
                targetValue = rotation.value + 360f * 1000,
                animationSpec = tween(durationMillis = 1_000 * 20_000, easing = LinearEasing),
            )
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // 唱片用边长做正方形，才能裁成圆；直接用 fillMaxWidth 会变成椭圆
        val disc = minOf(maxWidth - 60.dp, maxHeight - 40.dp).coerceAtLeast(180.dp)

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            // 黑胶盘体
            Box(
                modifier = Modifier
                    .size(disc)
                    .clip(CircleShape)
                    .background(Color(0xFF0E0E10))
                    .clickable(onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                // 内圈封面（跟着旋转）。mp3 里有 APIC 就用真封面，没有才用渐变占位。
                val bitmap = remember(cover) { decodeCover(cover) }
                Box(
                    modifier = Modifier
                        .size(disc * 0.62f)
                        .rotate(rotation.value)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF8E7CE0), Color(0xFFB9C6F5), Color(0xFF7E6BD8)),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (bitmap != null) {
                        androidx.compose.foundation.Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "封面",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        QiIcon(QiIcon.Music, size = 42.dp, color = Color.White.copy(alpha = 0.9f), stroke = 1.4.dp)
                    }
                }
            }

            // 唱臂：播放时压向唱片，暂停时抬起
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 8.dp, end = 4.dp)
                    .rotate(if (playing) 26f else 8f)
                    .width(5.dp)
                    .height(disc * 0.45f)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.White, Color.White.copy(alpha = 0.30f)),
                        ),
                        RoundedCornerShape(50),
                    ),
            )
            // 转轴
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 0.dp)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.92f)),
            )
        }
    }
}

/**
 * 沉浸式歌词。
 *
 * 有时间轴时按行高亮并自动滚到中间；没有时间轴就整段滚动显示。
 */
@Composable
private fun LyricsView(
    lyrics: List<LyricLine>,
    plain: String,
    currentIndex: Int,
    modifier: Modifier = Modifier,
) {
    if (lyrics.isEmpty()) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .verticalScroll(screenScroll("AudioPlayerUi.kt:0"))
                .padding(horizontal = 28.dp, vertical = 12.dp),
        ) {
            Text(
                text = plain,
                fontSize = 15.sp,
                lineHeight = 30.sp,
                color = Color.White.copy(alpha = 0.85f),
            )
            Spacer(Modifier.height(40.dp))
        }
        return
    }

    val listState: LazyListState = rememberLazyListState()

    // 当前行滚到中间。歌词越往后，前面留白越多，所以直接算目标位置。
    LaunchedEffect(currentIndex) {
        if (currentIndex >= 0 && currentIndex < lyrics.size) {
            val target = (currentIndex - 3).coerceAtLeast(0)
            listState.animateScrollToItem(target)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = 28.dp,
            vertical = 80.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        itemsIndexed(lyrics) { index, line ->
            val active = index == currentIndex
            Text(
                text = line.text,
                fontSize = if (active) 17.sp else 15.sp,
                lineHeight = 26.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                color = if (active) Color.White else Color.White.copy(alpha = 0.42f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * 消息里的播放条。
 *
 * 状态来自全局 [AudioPlayer]，所以滚出屏幕再滚回来时进度和播放状态都还在。
 * 点播放按钮切换播放，点其它区域进入播放页。
 */
@Composable
fun AudioPlayerBar(
    clip: AudioClip,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onSeek: (Float) -> Unit,
) {
    val playback by AudioPlayer.state.collectAsState()
    val isCurrent = playback.clip?.source == clip.source
    val playing = isCurrent && playback.playing
    val progress = if (isCurrent) playback.progress else 0f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .controlSurface(corner = AppRadius.Medium, alpha = 0.9f, elevation = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .clickable(onClick = onOpen)
                .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable(onClick = onToggle),
                    contentAlignment = Alignment.Center,
                ) {
                    QiIcon(
                        if (playing) QiIcon.Pause else QiIcon.Play,
                        size = 17.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                        stroke = 2.dp,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = clip.label,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = when {
                            playback.error != null && isCurrent -> playback.error.orEmpty()
                            isCurrent && playback.durationMs > 0 ->
                                "${formatDuration(playback.positionMs)} / ${formatDuration(playback.durationMs)}"
                            else -> "点播放"
                        },
                        fontSize = 12.sp,
                        color = if (playback.error != null && isCurrent) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            // 用真正的 Slider 才能拖动；之前只是一根装饰性的横线
            Slider(
                value = progress,
                onValueChange = onSeek,
                enabled = isCurrent && playback.durationMs > 0,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier.fillMaxWidth().height(24.dp),
            )
        }
    }
}

/** 把 APIC 的原始字节解成位图。解不出来返回 null，界面退回渐变占位。 */
private fun decodeCover(bytes: ByteArray): android.graphics.Bitmap? {
    if (bytes.isEmpty()) return null
    return runCatching {
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()
}
