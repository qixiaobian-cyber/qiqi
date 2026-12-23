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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.data.AppearanceSettings
import java.io.File
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/**
 * 聊天背景。选一张图，调遮罩与模糊，下面实时预览。
 *
 * 遮罩和模糊都是为了让文字在图片上仍然可读——只换背景不做这两项的话，
 * 图一深一浅正文就看不清了。
 */
@Composable
fun ChatBackgroundScreen(
    settings: AppearanceSettings,
    onChange: (AppearanceSettings) -> Unit,
    onPickImage: () -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
) {
    var dim by remember(settings.backgroundDim) { mutableFloatStateOf(settings.backgroundDim) }
    var blur by remember(settings.backgroundBlur) { mutableFloatStateOf(settings.backgroundBlur) }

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
                "聊天背景", fontWeight = FontWeight.Medium, modifier = Modifier.align(Alignment.Center),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(screenScroll("ChatBackgroundScreen.kt:0"))
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(AppRadius.Large),
                border = cardBorderStroke(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        "聊天背景",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (settings.backgroundImage.isEmpty()) "未选择背景图片" else "已选择背景图片",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.clickable(onClick = onPickImage),
                        ) {
                            Text(
                                "选择图片",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                            )
                        }
                        if (settings.backgroundImage.isNotEmpty()) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.clickable {
                                    dim = 0f
                                    blur = 0f
                                    onClear()
                                },
                            ) {
                                Text(
                                    "清除",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(18.dp))
                    SliderRow(
                        label = "遮罩 ${(dim * 100).toInt()}%",
                        value = dim,
                        range = 0f..1f,
                        onValue = {
                            dim = it
                            onChange(settings.copy(backgroundDim = it))
                        },
                    )
                    Spacer(Modifier.height(14.dp))
                    SliderRow(
                        label = "模糊 ${blur.toInt()} dp",
                        value = blur,
                        range = 0f..AppearanceSettings.MAX_BLUR,
                        onValue = {
                            blur = it
                            onChange(settings.copy(backgroundBlur = it))
                        },
                    )
                }
            }

            Text(
                "预览",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
            )

            PreviewCard(settings = settings, dim = dim, blur = blur)

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValue: (Float) -> Unit,
) {
    Column {
        Text(
            label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Slider(value = value, onValueChange = onValue, valueRange = range)
    }
}

/** 把背景图解码成位图。预览不需要原图尺寸，按预览宽度采样以省内存。 */
private fun decodeBackground(file: File): androidx.compose.ui.graphics.ImageBitmap? =
    runCatching {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(file.absolutePath, bounds)
        val sample = if (bounds.outWidth > 1080) 2 else 1
        val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
        android.graphics.BitmapFactory.decodeFile(file.absolutePath, options)
            ?.asImageBitmap()
    }.getOrNull()

/** 预览：一条用户消息 + 一条 AI 消息，叠在背景图上。 */
@Composable
private fun PreviewCard(settings: AppearanceSettings, dim: Float, blur: Float) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Large),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .padding(14.dp)
                .background(MaterialTheme.colorScheme.background, RoundedCornerShape(AppRadius.Medium)),
        ) {
            val image = remember(settings.backgroundImage) {
                if (settings.backgroundImage.isEmpty()) null
                else File(settings.backgroundImage).takeIf { it.isFile }
                    ?.let { decodeBackground(it) }
            }

            if (image != null) {
                androidx.compose.foundation.Image(
                    bitmap = image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (blur > 0f) Modifier.blur(blur.dp) else Modifier),
                )
                if (dim > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = dim)),
                    )
                }
            }

            Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                Spacer(Modifier.weight(1f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(AppRadius.Medium),
                        modifier = Modifier.width(210.dp),
                    ) {
                        Text(
                            "用一句话证明你比我聪明",
                            fontSize = (15 * settings.fontScale).sp,
                            lineHeight = (22 * settings.fontScale).sp,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "我能在 0.3 秒内算错一道题，还能把每一步错误都写得特别有说服力。",
                    fontSize = (16 * settings.fontScale).sp,
                    lineHeight = (26 * settings.fontScale).sp,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
    }
}
