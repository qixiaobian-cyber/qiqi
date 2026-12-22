package com.qiqi.agent.ui

import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.qiqi.agent.data.Bot
import com.qiqi.agent.data.BotFiles
import com.qiqi.agent.data.BotMood
import java.io.File

/**
 * 形象的当前状态。
 *
 * 不新造一套状态：干活中来自是否在跑，等你回复来自审批队列，
 * 搞定 / 出问题来自这一轮的结果，其余时候是待命。
 */
enum class FaceMood { IDLE, WORKING, WAITING, HAPPY, ERROR }

internal fun FaceMood.toBotMood(): BotMood = when (this) {
    FaceMood.IDLE -> BotMood.IDLE
    FaceMood.WORKING -> BotMood.WORKING
    FaceMood.WAITING -> BotMood.WAITING
    FaceMood.HAPPY -> BotMood.HAPPY
    FaceMood.ERROR -> BotMood.ERROR
}

/**
 * 会动的 Bot 形象。
 *
 * 三层叠出来：静态图打底，该状态有视频就盖一段静音循环视频，
 * 再整体套一层呼吸 / 点头 / 倾斜的变换。没画过形象时退回 emoji，
 * 老 Bot 不会突然变成空白。
 */
@Composable
fun BotFace(
    bot: Bot,
    mood: FaceMood,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    // 文件时间进 key：换图时路径不变，不带时间会一直显示旧图
    val stamps = remember(bot.id, bot.faceUpdatedAt, bot.avatarImage) {
        BotMood.entries.associateWith { m ->
            BotFiles.moodImage(context, bot.id, m).let { f ->
                if (f.exists()) f.lastModified() else 0L
            }
        }
    }
    val bitmaps = remember(bot.id, stamps) {
        BotMood.entries.associateWith { m ->
            val file = BotFiles.moodImage(context, bot.id, m)
            runCatching {
                android.graphics.BitmapFactory.decodeFile(file.path)?.let(FaceCrop::trim)?.asImageBitmap()
            }.getOrNull()
        }
    }
    val clips = remember(bot.id, stamps) {
        BotMood.entries.associateWith { m ->
            BotFiles.moodClip(context, bot.id, m).takeIf { it.exists() && it.length() > 0 }
        }
    }
    val moodPosters = remember(bot.id, stamps) {
        BotMood.entries.associateWith { m ->
            val file = BotFiles.moodPoster(context, bot.id, m)
            if (!file.exists()) null
            else runCatching {
                android.graphics.BitmapFactory.decodeFile(file.path)?.let(FaceCrop::trim)?.asImageBitmap()
            }.getOrNull()
        }
    }
    val ownClip = remember(bot.id, stamps) {
        BotFiles.ownClip(context, bot.id).takeIf { it.exists() && it.length() > 0 }
    }
    // 只选了自选视频、没画过形象时，用它自己的首帧当静态图
    val ownPoster = remember(bot.id, stamps) {
        val file = BotFiles.ownClipPoster(context, bot.id)
        if (!file.exists()) null
        else runCatching {
            android.graphics.BitmapFactory.decodeFile(file.path)?.let(FaceCrop::trim)?.asImageBitmap()
        }.getOrNull()
    }
    val avatarImage = remember(bot.avatarImage) {
        bot.avatarImage?.let { path ->
            runCatching {
                android.graphics.BitmapFactory.decodeFile(path)?.let(FaceCrop::trim)?.asImageBitmap()
            }.getOrNull()
        }
    }

    val motion = rememberInfiniteTransition(label = "faceMotion")
    // 待命慢呼吸；干活中快一倍，并轻微上下浮动
    val breath by motion.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(
                durationMillis = if (mood == FaceMood.WORKING) 700 else 2600,
                easing = FastOutSlowInEasing,
            ),
            RepeatMode.Reverse,
        ),
        label = "breath",
    )
    // 等你回复时轻轻歪头
    val tilt by motion.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            RepeatMode.Reverse,
        ),
        label = "tilt",
    )
    // 搞定弹一下、出问题抖一下，都只放一次
    val pop = remember { Animatable(1f) }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(mood) {
        when (mood) {
            FaceMood.HAPPY -> {
                pop.snapTo(1f)
                pop.animateTo(1.14f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium))
                pop.animateTo(1f, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow))
            }

            FaceMood.ERROR -> {
                shake.snapTo(0f)
                shake.animateTo(
                    0f,
                    keyframes {
                        durationMillis = 420
                        -1f at 60 using LinearEasing
                        1f at 140 using LinearEasing
                        -0.6f at 220 using LinearEasing
                        0.6f at 300 using LinearEasing
                        0f at 420
                    },
                )
            }

            else -> {
                pop.snapTo(1f)
                shake.snapTo(0f)
            }
        }
    }

    val scale = when (mood) {
        FaceMood.WORKING -> 1f + 0.045f * breath
        FaceMood.HAPPY -> pop.value
        else -> 1f + 0.018f * breath
    }
    val bobPx = if (mood == FaceMood.WORKING) with(density) { (-2.5).dp.toPx() } * breath else 0f
    val shakePx = with(density) { 3.dp.toPx() } * shake.value
    val rotation = if (mood == FaceMood.WAITING) 4f * tilt else 0f

    val shape = modifier
        .size(size)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            translationY = bobPx
            translationX = shakePx
            rotationZ = rotation
        }
        .clip(CircleShape)

    Box(shape) {
        Crossfade(targetState = mood, animationSpec = tween(260), label = "faceMood") { current ->
            val currentMood = current.toBotMood()
            val still = bitmaps[currentMood] ?: moodPosters[currentMood] ?: ownPoster ?: avatarImage
            if (still != null) {
                Image(
                    bitmap = still,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(size),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(size)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(bot.avatar, fontSize = (size.value * 0.5f).sp)
                }
            }
            // 某个状态自己的视频：自选视频在时不用它，避免两层视频叠在一起
            val moodClip = clips[currentMood]
            if (ownClip == null && moodClip != null) {
                androidx.compose.runtime.key(moodClip.path, moodClip.lastModified()) {
                    LoopingClip(clipKey = "${moodClip.path}:${moodClip.lastModified()}", size = size) { player ->
                        player.setDataSource(moodClip.path)
                    }
                }
            }
        }
        // 自选视频一条对所有状态生效，放在状态淡入淡出外面，切状态时不断流
        if (ownClip != null) {
            androidx.compose.runtime.key(ownClip.path, ownClip.lastModified()) {
                LoopingClip(clipKey = "${ownClip.path}:${ownClip.lastModified()}", size = size) { player ->
                    player.setDataSource(ownClip.path)
                }
            }
        }
    }
}

/**
 * 静音循环播放一段本地视频。
 *
 * 用平台的 MediaPlayer + TextureView，不引额外播放器依赖。
 * 首帧渲染前整层透明；应用退到后台自动暂停，回来接着放。
 */
@Composable
internal fun LoopingClip(
    clipKey: String,
    size: Dp,
    open: (MediaPlayer) -> Unit,
) {
    var ready by remember(clipKey) { mutableStateOf(false) }
    val player = remember(clipKey) { MediaPlayer() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    DisposableEffect(clipKey) {
        val observer = LifecycleEventObserver { _, event ->
            runCatching {
                when (event) {
                    Lifecycle.Event.ON_PAUSE -> if (player.isPlaying) player.pause()
                    Lifecycle.Event.ON_RESUME -> if (ready && !player.isPlaying) player.start()
                    else -> Unit
                }
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            runCatching { player.release() }
        }
    }

    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                isOpaque = false
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(
                        surface: android.graphics.SurfaceTexture,
                        width: Int,
                        height: Int,
                    ) {
                        runCatching {
                            player.reset()
                            open(player)
                            player.setSurface(Surface(surface))
                            player.isLooping = true
                            player.setVolume(0f, 0f)
                            player.setVideoScalingMode(
                                MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING,
                            )
                            player.setOnPreparedListener { it.start() }
                            player.setOnInfoListener { _, what, _ ->
                                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) ready = true
                                false
                            }
                            player.setOnErrorListener { _, _, _ -> true }
                            player.prepareAsync()
                        }
                    }

                    override fun onSurfaceTextureSizeChanged(
                        surface: android.graphics.SurfaceTexture,
                        width: Int,
                        height: Int,
                    ) = Unit

                    override fun onSurfaceTextureUpdated(surface: android.graphics.SurfaceTexture) = Unit

                    override fun onSurfaceTextureDestroyed(surface: android.graphics.SurfaceTexture): Boolean {
                        runCatching { player.setSurface(null) }
                        return true
                    }
                }
            }
        },
        modifier = Modifier
            .size(size)
            .graphicsLayer { alpha = if (ready) 1f else 0f },
    )
}

/** 从对话状态推出形象该是什么表情。 */
fun faceMoodOf(
    isRunning: Boolean,
    waitingForUser: Boolean,
    lastFailed: Boolean,
    lastDone: Boolean,
): FaceMood = when {
    waitingForUser -> FaceMood.WAITING
    isRunning -> FaceMood.WORKING
    lastFailed -> FaceMood.ERROR
    lastDone -> FaceMood.HAPPY
    else -> FaceMood.IDLE
}

/** 形象目录下有没有任何一张画出来的图或视频；没有就说明还在用 emoji。 */
fun hasDrawnFace(bot: Bot, context: android.content.Context): Boolean {
    val dir = File(BotFiles.dir(context, bot.id), "face")
    return dir.exists() && dir.listFiles()?.isNotEmpty() == true
}
