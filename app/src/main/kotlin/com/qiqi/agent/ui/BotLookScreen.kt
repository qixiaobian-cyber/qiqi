package com.qiqi.agent.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.R
import com.qiqi.agent.data.Bot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke
import com.qiqi.agent.ui.theme.controlSurface

private val LOOK_STYLES = FaceStyle.entries.map { it.label }

private val LOOK_STATES = listOf(
    "待命" to FaceMood.IDLE,
    "干活中" to FaceMood.WORKING,
    "出了点问题" to FaceMood.ERROR,
    "搞定" to FaceMood.HAPPY,
    "等你回复" to FaceMood.WAITING,
)

private data class LookSample(
    val name: String,
    val style: String,
    val prompt: String,
    val image: Int,
)

private val LOOK_SAMPLES = listOf(
    LookSample(
        "苔邮使", "3D 玩偶",
        "一只原创的苔藓邮差小生物，圆润的梨形身体覆着鼠尾草绿软苔，短短的深青色叶片耳朵，琥珀色眼睛，斜挎奶油色帆布邮差包，亲切专注。",
        R.drawable.face_sample_moss,
    ),
    LookSample(
        "潮汐巧匠", "3D 黏土",
        "一只海沫绿色的小六角恐龙巧匠，圆滚滚的身体，六片柔软的珊瑚粉外鳃，深海军蓝眼睛，浅棕色工具小包，灵巧又好奇。",
        R.drawable.face_sample_tide,
    ),
    LookSample(
        "暮光蛾", "水彩",
        "一只靛蓝色绒毛小飞蛾，四片圆润翅膀上有桃色和灰紫色斑点，戴着朴素圆眼镜，奶油色绒领，安静而敏锐。",
        R.drawable.face_sample_dusk,
    ),
    LookSample(
        "铜果", "线条",
        "一只橡果造型的原创小帮手机器人，圆润铜色身体和深色橡果帽，鼠尾草绿侧板，暖白圆眼睛，系一条低饱和蓝色围巾，友善实用。",
        R.drawable.face_sample_copper,
    ),
)

/** 形象页：描述一个新形象、挑风格、画四张，再给它配一段待机视频。 */
@Composable
fun BotLookScreen(
    bot: Bot,
    prompt: String,
    onPrompt: (String) -> Unit,
    style: String,
    onStyle: (String) -> Unit,
    customStyle: String,
    onCustomStyle: (String) -> Unit,
    slots: List<FaceSlot>,
    drawing: Boolean,
    moodDone: Int,
    moodTotal: Int,
    currentMood: FaceMood,
    modelOptions: List<FaceModelOption>,
    selectedModel: FaceModelOption?,
    faceMessage: String?,
    ownClipExists: Boolean,
    clipMessage: String?,
    clipStage: com.qiqi.agent.data.BotFaces.ClipStage?,
    motionBusy: Boolean,
    motionProgress: String?,
    videoModelLabel: String?,
    onDraw: () -> Unit,
    onAdopt: (Int) -> Unit,
    onSelectModel: (FaceModelOption?) -> Unit,
    onManageProviders: () -> Unit,
    onDismissMessage: () -> Unit,
    onPickVideo: () -> Unit,
    onPickStateVideo: (FaceMood) -> Unit,
    onClearVideo: () -> Unit,
    onConfirmClip: () -> Unit,
    onDiscardClip: () -> Unit,
    onExportGallery: () -> Unit,
    onGenerateMotions: () -> Unit,
    onCancelMotions: () -> Unit,
    onSelectVideoModel: () -> Unit,
    onBack: () -> Unit,
    onPickAvatar: () -> Unit,
) {
    var modelMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var shareOpen by remember { mutableStateOf(false) }
    var sharePaletteIndex by remember { mutableIntStateOf(0) }
    var sharePreview by remember { mutableStateOf<ImageBitmap?>(null) }
    var previewIndex by remember { mutableStateOf<Int?>(null) }
    var previewBotFace by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(shareOpen, sharePaletteIndex, bot.id, bot.faceUpdatedAt) {
        sharePreview = if (!shareOpen) null else withContext(Dispatchers.IO) {
            FaceShare.render(context, bot, FaceShare.palettes[sharePaletteIndex], 0.42f).asImageBitmap()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        BotHubPageHeader(
            title = "形象",
            onBack = onBack,
            action = {
                Box {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = CircleShape,
                        modifier = Modifier.size(48.dp).clickable { moreMenu = true },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            QiIcon(QiIcon.More, size = 20.dp, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("分享形象卡片") },
                            onClick = { moreMenu = false; shareOpen = true },
                        )
                        DropdownMenuItem(
                            text = { Text("设置视频模型") },
                            onClick = { moreMenu = false; onSelectVideoModel() },
                        )
                        DropdownMenuItem(
                            text = { Text("生成动作视频") },
                            onClick = { moreMenu = false; onGenerateMotions() },
                        )
                        DropdownMenuItem(
                            text = { Text("保存形象到相册") },
                            onClick = { moreMenu = false; onExportGallery() },
                        )
                    }
                }
            },
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(screenScroll("BotLookScreen.kt:0"))
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BotFace(
                    bot = bot,
                    mood = currentMood,
                    size = 160.dp,
                    modifier = Modifier.clickable { previewBotFace = true },
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    bot.name.ifBlank { "这个 Bot" },
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "已就绪",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            BotHubCard(contentPadding = 18.dp) {
                Text(
                    "描述一个新形象",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "一句话就够：它是什么、穿什么、什么气质。风格可以不选（由 AI 根据描述自行判断），也可以选一种或自定义。你的图像模型会画四张让你挑。",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(14.dp))
                Text("图像模型", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Box {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(AppRadius.Medium),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { modelMenu = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                selectedModel?.label ?: "自动选择图像模型",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            QiIcon(QiIcon.ChevronDown, size = 17.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("自动选择") },
                            onClick = { modelMenu = false; onSelectModel(null) },
                        )
                        modelOptions.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = { modelMenu = false; onSelectModel(option) },
                            )
                        }
                        if (modelOptions.isEmpty()) {
                            DropdownMenuItem(
                                text = { Text("前往供应商设置") },
                                onClick = { modelMenu = false; onManageProviders() },
                            )
                        }
                    }
                }
                Text(
                    if (modelOptions.isEmpty()) "还没有可用的图像模型，请先在供应商设置中添加。"
                    else "使用你已配置的图像模型；画候选图与姿势图都会用这个模型。",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(16.dp))
                Text(
                    "AI 生成的灵感示例",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LOOK_SAMPLES.forEach { sample ->
                        LookSampleCard(
                            sample = sample,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                onPrompt(sample.prompt)
                                onStyle(sample.style)
                            },
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 92.dp)
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(AppRadius.Medium),
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    if (prompt.isEmpty()) {
                        Text(
                    "一只圆滚滚的奶黄色小龙，橙色小角，折着小翅膀",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    BasicTextField(
                        value = prompt,
                        onValueChange = onPrompt,
                        textStyle = TextStyle(
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(screenScroll("BotLookScreen.kt:1")),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // 风格可选：默认「不指定」，由 AI 根据描述自行判断
                    LookStyleChip("不指定", style.isEmpty()) { onStyle("") }
                    LOOK_STYLES.forEach { option ->
                        LookStyleChip(option, option == style) { onStyle(option) }
                    }
                    LookStyleChip(CUSTOM_FACE_STYLE, style == CUSTOM_FACE_STYLE) { onStyle(CUSTOM_FACE_STYLE) }
                }
                if (style == CUSTOM_FACE_STYLE) {
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.surfaceVariant,
                                RoundedCornerShape(AppRadius.Medium),
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        if (customStyle.isEmpty()) {
                            Text(
                                "写下你想要的风格，例如：水彩绘本风、赛博朋克霓虹、北欧极简插画",
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        BasicTextField(
                            value = customStyle,
                            onValueChange = onCustomStyle,
                            textStyle = TextStyle(
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))
                Surface(
                    color = if (drawing) MaterialTheme.colorScheme.surfaceVariant
                    else MaterialTheme.colorScheme.primary,
                    contentColor = if (drawing) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onPrimary,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clickable(enabled = !drawing, onClick = onDraw),
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        QiIcon(
                            QiIcon.Sparkle,
                            size = 18.dp,
                            color = if (drawing) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            if (drawing) "正在画…" else "画四张",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                // 四张候选图：画好一张出一张，点一下就用它当形象
                if (slots.any { it !is FaceSlot.Empty }) {
                    Spacer(Modifier.height(14.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        slots.chunked(2).forEachIndexed { rowIndex, rowSlots ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                rowSlots.forEachIndexed { columnIndex, slot ->
                                    val index = rowIndex * 2 + columnIndex
                                    FaceSlotTile(
                                        slot = slot,
                                        modifier = Modifier.weight(1f),
                                        onPick = { previewIndex = index },
                                    )
                                }
                                if (rowSlots.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                if (faceMessage != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        faceMessage,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.clickable(onClick = onDismissMessage),
                    )
                }

                if (moodTotal > 0) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "正在给它摆其他状态：$moodDone / $moodTotal",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            BotHubCard(contentPadding = 18.dp) {
                Text(
                    "你自己的视频",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "一段你自己的短视频会作为待机时的形象播放，其他状态也沿用它。MP4 或 MOV，H.264 视频，最长 15 秒，最大 30 MB；静音循环播放。",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    "选择视频",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onPickVideo)
                        .padding(vertical = 10.dp),
                )
                if (clipMessage != null) {
                    Text(
                        clipMessage,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (ownClipExists) {
                    Text(
                        "移除自己的视频",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onClearVideo)
                            .padding(vertical = 10.dp),
                    )
                }
                Text(
                    videoModelLabel?.let { "视频模型：$it" } ?: "尚未选择视频模型",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = if (motionBusy) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primary,
                    contentColor = if (motionBusy) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onPrimary,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clickable(onClick = if (motionBusy) onCancelMotions else onGenerateMotions),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            if (motionBusy) "停止生成 · ${motionProgress ?: "正在生成动作视频…"}" else "生成五种动作视频",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                LOOK_STATES.forEach { (label, mood) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = { onPickStateVideo(mood) })
                            .padding(vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            label,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "选择视频",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            if (clipMessage != null) {
                Text(
                    clipMessage,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (clipStage != null) {
                BotHubCard(contentPadding = 18.dp) {
                    Text(
                        "预览你自己的视频",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .size(132.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        clipStage.poster?.let { poster ->
                            Image(
                                bitmap = poster.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        LoopingClip(
                            clipKey = "preview:${clipStage.file.absolutePath}:${clipStage.file.lastModified()}",
                            size = 132.dp,
                        ) { player -> player.setDataSource(clipStage.file.absolutePath) }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "${if (clipStage.mood == null) "所有状态" else "只替换 ${clipStage.mood?.label} 状态"} · ${String.format(java.util.Locale.ROOT, "%.1f", clipStage.durationMs / 1000.0)} 秒 · ${String.format(java.util.Locale.ROOT, "%.1f", clipStage.bytes / 1024.0 / 1024.0)} MB",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clickable(onClick = onDiscardClip),
                        ) {
                            Box(contentAlignment = Alignment.Center) { Text("取消", fontSize = 14.sp) }
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clickable(onClick = onConfirmClip),
                        ) {
                            Box(contentAlignment = Alignment.Center) { Text("使用", fontSize = 14.sp) }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "视频只保存在这台手机上，不会上传到云端，也不会同步到你的其他设备。",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "形象图片、五态动作和自选视频都留在这台手机上。菜单里的「保存形象到相册」会将当前形象图、候选图与视频分别复制到 Pictures/七七/形象 和 Movies/七七/形象；分享卡片可以选择五种动作配色。",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (shareOpen) {
        AlertDialog(
            onDismissRequest = { shareOpen = false },
            title = { Text("分享形象卡片") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    sharePreview?.let { image ->
                        Image(
                            bitmap = image,
                            contentDescription = "形象分享卡片预览",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier
                                .width(200.dp)
                                .aspectRatio(FaceShare.WIDTH / FaceShare.HEIGHT.toFloat())
                                .clip(RoundedCornerShape(AppRadius.Medium)),
                        )
                    } ?: CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "选择卡片动作",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        FaceShare.palettes.forEachIndexed { index, palette ->
                            Surface(
                                color = Color(palette.background),
                                shape = CircleShape,
                                border = if (index == sharePaletteIndex) {
                                    androidx.compose.foundation.BorderStroke(2.dp, Color(palette.accent))
                                } else null,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clickable { sharePaletteIndex = index },
                            ) {}
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        FaceShare.palettes[sharePaletteIndex].mood.label,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = sharePreview != null,
                    onClick = {
                        FaceShare.share(context, bot, FaceShare.palettes[sharePaletteIndex])
                        shareOpen = false
                    },
                ) { Text("分享") }
            },
            dismissButton = { TextButton(onClick = { shareOpen = false }) { Text("取消") } },
        )
    }

    if (previewBotFace) {
        val preview = remember(context, bot.id, bot.faceUpdatedAt, bot.avatarImage) {
            com.qiqi.agent.data.BotFaces.loadMood(context, bot.id, com.qiqi.agent.data.BotMood.IDLE)
                ?.asImageBitmap()
                ?: bot.avatarImage?.let { path ->
                    runCatching { android.graphics.BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
                }
        }
        if (preview != null) {
            Dialog(
                onDismissRequest = { previewBotFace = false },
                properties = DialogProperties(usePlatformDefaultWidth = false),
            ) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    ZoomableFacePreview(preview)
                    Surface(
                        color = Color(0xFF303030),
                        contentColor = Color.White,
                        shape = CircleShape,
                        modifier = Modifier.align(Alignment.TopEnd).padding(18.dp).height(44.dp)
                            .clickable { previewBotFace = false },
                    ) {
                        Box(Modifier.padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                            Text("关闭", fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }

    previewIndex?.let { index ->
        val preview = remember(context, bot.id, index, bot.faceUpdatedAt) {
            com.qiqi.agent.data.BotFaces.loadCandidate(context, bot.id, index)
        }
        if (preview != null) {
            Dialog(
                onDismissRequest = { previewIndex = null },
                properties = DialogProperties(usePlatformDefaultWidth = false),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().background(Color.Black),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        ZoomableFacePreview(preview)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            color = Color(0xFF303030),
                            contentColor = Color.White,
                            shape = CircleShape,
                            modifier = Modifier.weight(1f).height(48.dp)
                                .clickable { previewIndex = null },
                        ) { Box(contentAlignment = Alignment.Center) { Text("关闭", fontSize = 15.sp) } }
                        Surface(
                            color = Color.White,
                            contentColor = Color(0xFF161616),
                            shape = CircleShape,
                            modifier = Modifier.weight(1f).height(48.dp)
                                .clickable { previewIndex = null; onAdopt(index) },
                        ) { Box(contentAlignment = Alignment.Center) { Text("采用这张", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomableFacePreview(bitmap: ImageBitmap) {
    var scale by remember(bitmap) { mutableStateOf(1f) }
    var offsetX by remember(bitmap) { mutableStateOf(0f) }
    var offsetY by remember(bitmap) { mutableStateOf(0f) }
    val transform = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 8f)
        offsetX += pan.x
        offsetY += pan.y
        if (scale == 1f) {
            offsetX = 0f
            offsetY = 0f
        }
    }
    Image(
        bitmap = bitmap,
        contentDescription = "放大查看形象候选图",
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offsetX
                translationY = offsetY
            }
            .transformable(transform),
    )
}

@Composable
private fun LookSampleCard(
    sample: LookSample,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(modifier = modifier.clickable(onClick = onClick)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
                .clip(RoundedCornerShape(AppRadius.Medium))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(sample.image),
                contentDescription = sample.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            sample.name,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            sample.style,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LookStyleChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surface,
        contentColor = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface,
        shape = CircleShape,
        border = if (selected) null else cardBorderStroke(),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
        )
    }
}

/** 一张候选图：画着时转圈，画好了直接点选用，失败了说原因。 */
@Composable
private fun FaceSlotTile(
    slot: FaceSlot,
    modifier: Modifier = Modifier,
    onPick: () -> Unit,
) {
    val shape = RoundedCornerShape(AppRadius.Small)
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (slot is FaceSlot.Ready) Modifier.clickable(onClick = onPick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        when (slot) {
            is FaceSlot.Ready -> Image(
                bitmap = slot.bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )

            is FaceSlot.Loading -> CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 1.8.dp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            is FaceSlot.Failed -> Text(
                "没画出来",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            FaceSlot.Empty -> QiIcon(
                QiIcon.Image,
                size = 20.dp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
