package com.qiqi.agent.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.qiqi.agent.skill.Skill
import com.qiqi.agent.ui.theme.AppElevation
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.liquidGlass
import kotlin.math.cos
import kotlin.math.sin

/** 输入栏「+」菜单里的条目。 */
internal enum class ComposerAction(val label: String) {
    CAMERA("摄像头"),
    PHOTO("照片"),
    FILE("文件"),
    SKILLS("技能"),
    PLAN("Plan 模式"),
    GOAL("目标"),
}

/**
 * 「+」菜单。浮在输入卡片上方，锚点是包住整个 Composer 的那个 Box，
 * 所以这个 Composable 必须直接放在那个 Box 里。
 */
@Composable
internal fun ComposerMenuPopup(
    expanded: Boolean,
    skills: List<Skill>,
    onPick: (ComposerAction) -> Unit,
    onSkill: (Skill) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!expanded) return
    val density = LocalDensity.current
    val gap = with(density) { 10.dp.roundToPx() }
    val leftInset = with(density) { 28.dp.roundToPx() }
    Popup(
        popupPositionProvider = AboveAnchorPosition(gap = gap, leftInset = leftInset),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        ComposerMenu(skills = skills, onPick = onPick, onSkill = onSkill)
    }
}

/** 一级菜单与「技能」二级列表共用同一块面板，点「技能」是展开而不是跳页。 */
@Composable
private fun ComposerMenu(
    skills: List<Skill>,
    onPick: (ComposerAction) -> Unit,
    onSkill: (Skill) -> Unit,
) {
    var showSkills by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .width(236.dp)
            .liquidGlass(corner = AppRadius.XLarge, alpha = 0.9f, elevation = 16.dp),
    ) {
        if (showSkills) {
            SkillList(skills = skills, onBack = { showSkills = false }, onPick = onSkill)
        } else {
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                MenuRow(ComposerAction.CAMERA, onPick)
                MenuRow(ComposerAction.PHOTO, onPick)
                MenuRow(ComposerAction.FILE, onPick)
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                )
                MenuRow(ComposerAction.SKILLS, onPick, chevron = true) {
                    showSkills = true
                }
                MenuRow(ComposerAction.PLAN, onPick)
                MenuRow(ComposerAction.GOAL, onPick)
            }
        }
    }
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
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MenuIcon(ComposerAction.SKILLS, tint = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.width(10.dp))
            Text(
                text = ComposerAction.SKILLS.label,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(4.dp))
            QiIcon(QiIcon.ChevronDown, size = 14.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (skills.isEmpty()) {
            Text(
                text = "还没有可用的技能",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            )
        } else {
            Column(
                modifier = Modifier
                    .heightIn(max = 264.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 6.dp),
            ) {
                skills.forEach { skill ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(skill) }
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MenuIcon(ComposerAction.SKILLS, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(10.dp))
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

@Composable
private fun MenuRow(
    action: ComposerAction,
    onPick: (ComposerAction) -> Unit,
    chevron: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { if (onClick != null) onClick() else onPick(action) }
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MenuIcon(action, tint = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.width(14.dp))
        Text(
            text = action.label,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (chevron) {
            QiIcon(QiIcon.ChevronRight, size = 16.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

            ComposerAction.SKILLS -> {
                drawDocument(tint, line, w, h)
                drawStar(
                    tint = tint,
                    center = Offset(w * 0.55f, h * 0.56f),
                    radius = w * 0.17f,
                    stroke = line,
                )
            }

            ComposerAction.PLAN -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.08f, h * 0.10f),
                    size = Size(w * 0.34f, h * 0.26f),
                    cornerRadius = CornerRadius(w * 0.07f),
                    style = line,
                )
                segment(0.15f, 0.23f, 0.21f, 0.29f)
                segment(0.21f, 0.29f, 0.35f, 0.17f)
                segment(0.54f, 0.23f, 0.92f, 0.23f)
                drawCircle(tint, radius = w * 0.05f, center = Offset(w * 0.25f, h * 0.55f))
                segment(0.54f, 0.55f, 0.92f, 0.55f)
                drawCircle(tint, radius = w * 0.05f, center = Offset(w * 0.25f, h * 0.83f))
                segment(0.54f, 0.83f, 0.92f, 0.83f)
            }

            ComposerAction.GOAL -> {
                drawCircle(tint, radius = w * 0.42f, center = Offset(w * 0.5f, h * 0.5f), style = line)
                drawCircle(tint, radius = w * 0.24f, center = Offset(w * 0.5f, h * 0.5f), style = line)
                drawCircle(tint, radius = w * 0.08f, center = Offset(w * 0.5f, h * 0.5f))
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

/** 把面板贴在锚点上方：左边缘对齐输入卡片里的「+」，再留一点缝。 */
private class AboveAnchorPosition(
    private val gap: Int,
    private val leftInset: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val x = (anchorBounds.left + leftInset).coerceIn(0, maxX)
        val y = (anchorBounds.top - popupContentSize.height - gap).coerceAtLeast(0)
        return IntOffset(x, y)
    }
}
