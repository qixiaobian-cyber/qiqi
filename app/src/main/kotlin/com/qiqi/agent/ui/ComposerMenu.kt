package com.qiqi.agent.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.mcp.McpServerConfig
import com.qiqi.agent.skill.Skill
import com.qiqi.agent.ui.theme.AppGlass
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.glassPane
import dev.chrisbanes.haze.HazeState
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** 输入栏「+」菜单里的条目。 */
internal enum class ComposerAction(val label: String) {
    CAMERA("拍照"),
    PHOTO("照片"),
    FILE("文件"),
    QUOTE("引用对话"),
    SKILLS("技能"),
    APPS("应用"),
    VOICE_CALL("语音通话"),
}

/**
 * 「+」菜单。用页面内覆盖层而不是 Popup：Popup 是独立窗口，拿不到后面的聊天内容，
 * 做不了背景模糊。这里跟聊天区共享同一个 HazeState，面板才能透出模糊后的消息。
 */
@Composable
internal fun ComposerMenuOverlay(
    hazeState: HazeState,
    expanded: Boolean,
    apps: List<McpServerConfig>,
    skills: List<Skill>,
    onPick: (ComposerAction) -> Unit,
    onApp: (McpServerConfig) -> Unit,
    onSkill: (Skill) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!expanded) return
    Box(
        modifier = Modifier
            .fillMaxSize()
            // 点击空白处关；往任一方向滑到空白处松手也关。
            // 用 Initial 阶段监听：面板自己的手势优先，它消费掉的事件不归遮罩，
            // 否则一按菜单项遮罩就抢先关掉了，长按永远起不来。
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    val up = waitForUpOrCancellation()
                    // 被子层消费掉（点菜单项、长按拖拽）时 up 为 null，不关
                    if (up != null) onDismiss()
                }
            },
    ) {
        ComposerMenu(
            hazeState = hazeState,
            apps = apps,
            skills = skills,
            onPick = onPick,
            onApp = onApp,
            onSkill = onSkill,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .imePadding()
                .padding(start = 16.dp, bottom = 6.dp),
        )
    }
}

/** 一级菜单与「应用」/「技能」二级列表共用同一块面板，点开是展开而不是跳页。 */
@Composable
private fun ComposerMenu(
    hazeState: HazeState,
    apps: List<McpServerConfig>,
    skills: List<Skill>,
    onPick: (ComposerAction) -> Unit,
    onApp: (McpServerConfig) -> Unit,
    onSkill: (Skill) -> Unit,
    modifier: Modifier = Modifier,
) {
    var panel by remember { mutableStateOf(SubPanel.NONE) }
    // 长按功能项后继续往菜单外拖时，面板小幅跟手（橡皮筋），松手弹回
    var panelOffset by remember { mutableStateOf(Offset.Zero) }
    val animatedPanelOffset by animateOffsetAsState(
        targetValue = panelOffset,
        animationSpec = if (panelOffset == Offset.Zero)
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
        else snap(),
        label = "composer-menu-panel-offset",
    )
    Column(
        modifier = modifier
            .offset { IntOffset(animatedPanelOffset.x.roundToInt(), animatedPanelOffset.y.roundToInt()) }
            .width(156.dp)
            .glassPane(
                hazeState = hazeState,
                corner = AppRadius.Medium,
                tintAlpha = AppGlass.AlphaMenu,
                blurRadius = AppGlass.Blur,
                elevation = 16.dp,
            )
            // 面板内空白处吃掉点击，避免穿透到遮罩把菜单关掉。
            // 用 Initial 阶段：子项的手势先跑，子项没消费的才由这里消费。
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    // 不消费 down，否则子项的 awaitFirstDown 会等不到；
                    // 只把抬起事件标为已消费，让遮罩的 waitForUpOrCancellation 返回 null
                    val up = waitForUpOrCancellation(pass = PointerEventPass.Initial)
                    up?.consume()
                }
            },
    ) {
        when (panel) {
            SubPanel.APPS -> AppList(apps = apps, onBack = { panel = SubPanel.NONE }, onPick = onApp)
            SubPanel.SKILLS -> SkillList(skills = skills, onBack = { panel = SubPanel.NONE }, onPick = onSkill)
            SubPanel.NONE -> FirstLevelMenu(
                onPick = onPick,
                onOpenSkills = { panel = SubPanel.SKILLS },
                onOpenApps = { panel = SubPanel.APPS },
                onPanelOffsetChange = { panelOffset = it },
            )
        }
    }
}

/**
 * 一级菜单：点一下触发；长按某一项出现灰色高光，高光随手指上下滑动，
 * 松手触发高亮的那一项。条目位置固定，不调换。
 */
@Composable
private fun FirstLevelMenu(
    onPick: (ComposerAction) -> Unit,
    onOpenSkills: () -> Unit,
    onOpenApps: () -> Unit,
    onPanelOffsetChange: (Offset) -> Unit,
) {
    val actions = ComposerAction.entries
    val density = LocalDensity.current
    // 每项实测高度（含分隔线），下标与 actions 对齐
    val rowHeights = remember { FloatArray(actions.size) }
    var dragIndex by remember { mutableIntStateOf(-1) }
    // 长按起点（菜单内坐标）与手指位移：x 判定是否滑出菜单，y 移动高光
    var dragStart by remember { mutableStateOf(Offset.Zero) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var menuWidthPx by remember { mutableFloatStateOf(0f) }

    fun heightOf(index: Int): Float =
        rowHeights.getOrNull(index)?.takeIf { it > 0f } ?: with(density) { 46.dp.toPx() }

    fun topOf(index: Int): Float {
        var y = 0f
        for (i in 0 until index) y += heightOf(i)
        return y
    }

    fun totalHeight(): Float = actions.indices.sumOf { heightOf(it).toDouble() }.toFloat()

    fun indexAt(y: Float): Int {
        var acc = 0f
        for (i in actions.indices) {
            val h = heightOf(i)
            if (y < acc + h) return i
            acc += h
        }
        return actions.lastIndex
    }

    // 手指是否还在菜单范围内：滑到右侧/上下的空白处就视为出界，高光消失
    fun insideMenu(): Boolean {
        val fingerX = dragStart.x + dragOffset.x
        val fingerY = dragStart.y + dragOffset.y
        return fingerX in 0f..(if (menuWidthPx > 0f) menuWidthPx else Float.MAX_VALUE) &&
            fingerY in 0f..totalHeight()
    }

    // 高光条顶部：跟随手指，夹在面板内
    fun highlightTop(): Float {
        if (dragIndex < 0) return 0f
        val h = heightOf(dragIndex)
        val maxTop = (totalHeight() - h).coerceAtLeast(0f)
        return (topOf(dragIndex) + dragOffset.y).coerceIn(0f, maxTop)
    }

    fun highlightedIndex(): Int {
        if (dragIndex < 0 || !insideMenu()) return -1
        return indexAt(highlightTop() + heightOf(dragIndex) / 2f)
    }

    fun trigger(index: Int) {
        val action = actions.getOrNull(index) ?: return
        when (action) {
            ComposerAction.SKILLS -> onOpenSkills()
            ComposerAction.APPS -> onOpenApps()
            else -> onPick(action)
        }
    }

    val highlightIndex = highlightedIndex()

    Box(
        modifier = Modifier
            .padding(vertical = 8.dp)
            .onSizeChanged { menuWidthPx = it.width.toFloat() },
    ) {
        // 高光垫在文字下面，只在长按拖动期间出现
        if (highlightIndex >= 0) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(0, highlightTop().roundToInt()) }
                    .padding(horizontal = 6.dp)
                    .fillMaxWidth()
                    .height(with(density) { heightOf(dragIndex).toDp() })
                    .background(
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
                        RoundedCornerShape(AppRadius.Small),
                    ),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // 点击与长按滑动选择放在同一个手势循环里：clickable 会先消费 down，
                // 拆成两个 pointerInput 时父层的长按永远等不到
                .pointerInput(actions) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        // 消费 down：否则遮罩的 detectTapGestures 也会收到这次点击并关掉菜单
                        down.consume()
                        val startIndex = indexAt(down.position.y)
                        val longPress = awaitLongPressOrCancellation(down.id)
                        if (longPress != null) {
                            dragIndex = startIndex
                            dragStart = longPress.position
                            dragOffset = Offset.Zero
                            val maxPull = with(density) { 10.dp.toPx() }
                            var released = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    released = true
                                    break
                                }
                                dragOffset += Offset(change.positionChange().x, change.positionChange().y)
                                change.consume()
                                // 拖到菜单外：高光消失，面板小幅跟手，像橡皮筋
                                val fingerX = dragStart.x + dragOffset.x
                                val fingerY = dragStart.y + dragOffset.y
                                val overX = when {
                                    fingerX < 0f -> fingerX
                                    menuWidthPx > 0f && fingerX > menuWidthPx -> fingerX - menuWidthPx
                                    else -> 0f
                                }
                                val overY = when {
                                    fingerY < 0f -> fingerY
                                    fingerY > totalHeight() -> fingerY - totalHeight()
                                    else -> 0f
                                }
                                onPanelOffsetChange(
                                    Offset(
                                        (overX * 0.3f).coerceIn(-maxPull, maxPull),
                                        (overY * 0.3f).coerceIn(-maxPull, maxPull),
                                    ),
                                )
                            }
                            val target = if (released) highlightedIndex() else -1
                            dragIndex = -1
                            dragOffset = Offset.Zero
                            onPanelOffsetChange(Offset.Zero)
                            if (target >= 0) trigger(target)
                        } else {
                            // 没有进入长按：原地抬起才算点击，滑动超过 touchSlop 当取消
                            val up = currentEvent.changes.firstOrNull { it.id == down.id }
                            val moved = up != null &&
                                (up.position - down.position).getDistance() > viewConfiguration.touchSlop
                            if (up != null && up.changedToUpIgnoreConsumed() && !moved) trigger(startIndex)
                        }
                    }
                },
        ) {
            actions.forEachIndexed { index, action ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { if (it.height > 0) rowHeights[index] = it.height.toFloat() },
                ) {
                    MenuRow(
                        action = action,
                        chevron = action == ComposerAction.SKILLS || action == ComposerAction.APPS,
                    )
                    if (index != actions.lastIndex) MenuDivider()
                }
            }
        }
    }
}

private enum class SubPanel { NONE, SKILLS, APPS }

/** 分隔线从左侧图标右侧开始，与文字左边缘对齐。 */
@Composable
private fun MenuDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
        modifier = Modifier.padding(start = 46.dp, end = 14.dp),
    )
}

/** 技能二级列表：头部是返回一级菜单的标题行，下面是可滚动的技能名。 */
@Composable
private fun SkillList(
    skills: List<Skill>,
    onBack: () -> Unit,
    onPick: (Skill) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onBack)
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MenuIcon(ComposerAction.SKILLS, tint = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.width(12.dp))
            Text(
                text = ComposerAction.SKILLS.label,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(4.dp))
            QiIcon(QiIcon.ChevronDown, size = 14.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

        if (skills.isEmpty()) {
            Text(
                text = "还没有可用的技能",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp),
            )
        } else {
            Column(
                modifier = Modifier
                    .heightIn(max = 264.dp)
                    .verticalScroll(screenScroll("ComposerMenu.kt:0"))
                    .padding(vertical = 6.dp),
            ) {
                skills.forEach { skill ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(skill) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MenuIcon(ComposerAction.SKILLS, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = skill.name,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** 应用二级列表：列出已添加的 MCP 服务器，点一个就往输入框里写使用提示。 */
@Composable
private fun AppList(
    apps: List<McpServerConfig>,
    onBack: () -> Unit,
    onPick: (McpServerConfig) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onBack)
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MenuIcon(ComposerAction.APPS, tint = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.width(12.dp))
            Text(
                text = ComposerAction.APPS.label,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(4.dp))
            QiIcon(QiIcon.ChevronDown, size = 14.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

        if (apps.isEmpty()) {
            Text(
                text = "还没有添加 MCP 服务器",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp),
            )
        } else {
            Column(
                modifier = Modifier
                    .heightIn(max = 264.dp)
                    .verticalScroll(screenScroll("ComposerMenu.kt:1"))
                    .padding(vertical = 6.dp),
            ) {
                apps.forEach { app ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(app) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MenuIcon(ComposerAction.APPS, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = app.name,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuRow(
    action: ComposerAction,
    chevron: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MenuIcon(action, tint = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.width(12.dp))
        Text(
            text = action.label,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (chevron) {
            QiIcon(QiIcon.ChevronRight, size = 14.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** 线框图标都现画：项目没有 material-icons 依赖，也不值得为六个图标引进来。 */
@Composable
private fun MenuIcon(action: ComposerAction, tint: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.5.dp.toPx()
        val line = Stroke(width = stroke, cap = StrokeCap.Round)

        fun segment(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(tint, Offset(w * x1, h * y1), Offset(w * x2, h * y2), stroke, StrokeCap.Round)

        when (action) {
            ComposerAction.CAMERA -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.06f, h * 0.28f),
                    size = Size(w * 0.88f, h * 0.56f),
                    cornerRadius = CornerRadius(w * 0.16f),
                    style = line,
                )
                segment(0.32f, 0.28f, 0.37f, 0.16f)
                segment(0.37f, 0.16f, 0.63f, 0.16f)
                segment(0.63f, 0.16f, 0.68f, 0.28f)
                drawCircle(
                    color = tint,
                    radius = w * 0.14f,
                    center = Offset(w * 0.5f, h * 0.56f),
                    style = line,
                )
            }

            ComposerAction.PHOTO -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.08f, h * 0.14f),
                    size = Size(w * 0.84f, h * 0.72f),
                    cornerRadius = CornerRadius(w * 0.16f),
                    style = line,
                )
                drawCircle(
                    color = tint,
                    radius = w * 0.07f,
                    center = Offset(w * 0.33f, h * 0.36f),
                    style = line,
                )
                val hill = Path().apply {
                    moveTo(w * 0.14f, h * 0.76f)
                    lineTo(w * 0.40f, h * 0.52f)
                    lineTo(w * 0.57f, h * 0.68f)
                    lineTo(w * 0.70f, h * 0.56f)
                    lineTo(w * 0.86f, h * 0.72f)
                }
                drawPath(hill, tint, style = line)
            }

            ComposerAction.FILE -> {
                drawDocument(tint, line, w, h)
                segment(0.40f, 0.56f, 0.70f, 0.56f)
                segment(0.40f, 0.70f, 0.70f, 0.70f)
            }

            ComposerAction.QUOTE -> {
                // 气泡：圆角矩形 + 左下角小尾巴
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.08f, h * 0.12f),
                    size = Size(w * 0.84f, h * 0.66f),
                    cornerRadius = CornerRadius(w * 0.24f),
                    style = line,
                )
                val tail = Path().apply {
                    moveTo(w * 0.30f, h * 0.78f)
                    lineTo(w * 0.24f, h * 0.94f)
                    lineTo(w * 0.48f, h * 0.78f)
                }
                drawPath(tail, tint, style = line)
                drawCircle(tint, radius = w * 0.045f, center = Offset(w * 0.32f, h * 0.45f))
                drawCircle(tint, radius = w * 0.045f, center = Offset(w * 0.50f, h * 0.45f))
                drawCircle(tint, radius = w * 0.045f, center = Offset(w * 0.68f, h * 0.45f))
            }

            ComposerAction.SKILLS -> {
                // 卷轴 + 星：技能就是「一张带星标的说明」
                drawDocument(tint, line, w, h)
                drawStar(
                    tint = tint,
                    center = Offset(w * 0.55f, h * 0.56f),
                    radius = w * 0.17f,
                    stroke = line,
                )
            }

            ComposerAction.APPS -> {
                // 四宫格
                val cell = w * 0.30f
                val gap = w * 0.14f
                val start = (w - cell * 2 - gap) / 2
                listOf(0f, cell + gap).forEach { dx ->
                    listOf(0f, cell + gap).forEach { dy ->
                        drawRoundRect(
                            color = tint,
                            topLeft = Offset(start + dx, start + dy),
                            size = Size(cell, cell),
                            cornerRadius = CornerRadius(w * 0.06f),
                            style = line,
                        )
                    }
                }
            }

            ComposerAction.VOICE_CALL -> {
                val capsule = Path().apply {
                    moveTo(w * 0.28f, h * 0.16f)
                    lineTo(w * 0.16f, h * 0.25f)
                    cubicTo(w * 0.14f, h * 0.58f, w * 0.42f, h * 0.86f, w * 0.73f, h * 0.84f)
                    lineTo(w * 0.84f, h * 0.70f)
                    lineTo(w * 0.65f, h * 0.54f)
                    lineTo(w * 0.51f, h * 0.66f)
                    cubicTo(w * 0.39f, h * 0.60f, w * 0.33f, h * 0.51f, w * 0.29f, h * 0.38f)
                    lineTo(w * 0.42f, h * 0.27f)
                    close()
                }
                drawPath(capsule, tint, style = line)
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDocument(
    tint: Color,
    line: Stroke,
    w: Float,
    h: Float,
) {
    val outline = Path().apply {
        moveTo(w * 0.28f, h * 0.08f)
        lineTo(w * 0.60f, h * 0.08f)
        lineTo(w * 0.78f, h * 0.26f)
        lineTo(w * 0.78f, h * 0.92f)
        lineTo(w * 0.28f, h * 0.92f)
        close()
    }
    drawPath(outline, tint, style = line)
    drawLine(tint, Offset(w * 0.60f, h * 0.08f), Offset(w * 0.60f, h * 0.26f), line.width)
    drawLine(tint, Offset(w * 0.60f, h * 0.26f), Offset(w * 0.78f, h * 0.26f), line.width)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStar(
    tint: Color,
    center: Offset,
    radius: Float,
    stroke: Stroke,
) {
    val star = Path()
    repeat(10) { index ->
        val r = if (index % 2 == 0) radius else radius * 0.42f
        val angle = (-90.0 + index * 36.0) * Math.PI / 180.0
        val x = center.x + (r * cos(angle)).toFloat()
        val y = center.y + (r * sin(angle)).toFloat()
        if (index == 0) star.moveTo(x, y) else star.lineTo(x, y)
    }
    star.close()
    drawPath(star, tint, style = stroke)
}
