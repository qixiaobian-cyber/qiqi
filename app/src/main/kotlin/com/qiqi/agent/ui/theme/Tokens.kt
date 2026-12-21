package com.qiqi.agent.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/**
 * 全局数值阶梯。散落的 6-30dp 圆角、0.12/0.25/0.32 遮罩和 9-22sp 字号
 * 统一收口到这里，新界面一律从这套取值。
 */

/** 圆角：微 6 / 小 10 / 中 16 / 大 24 / 超大 28 / 胶囊用 CircleShape。嵌套时内圆角 = 外圆角 - 内边距。 */
object AppRadius {
    val Tiny = 6.dp
    val Small = 12.dp
    val Medium = 20.dp
    val Large = 28.dp
    val XLarge = 32.dp
}

/** 字号阶梯：角标 12 / 辅助 13 / 次正文 14 / 正文 15 / 强调 16 / 区块标题 17 / 页面标题 20。 */
object AppType {
    val Caption = 12.sp
    val Assist = 13.sp
    val Body = 14.sp
    val BodyStrong = 15.sp
    val Emphasis = 16.sp
    val Section = 17.sp
    val Title = 20.sp
}

/** 间距：4 的倍数，8 为主节奏。 */
object AppSpacing {
    val XS = 4.dp
    val S = 8.dp
    val M = 12.dp
    val L = 16.dp
    val XL = 24.dp
    val XXL = 32.dp
}

/** 阴影：卡片几乎无阴影，只有弹层明显。弹层阴影用纯黑大模糊会发死，8dp 刚好。 */
object AppElevation {
    val Card = 0.dp
    val Popup = 8.dp
}

/** 弹层遮罩使用低饱和冷黑，保留页面层次与文本可读性。 */
val ScrimColor: Color
    get() = Color(0xFF101827).copy(alpha = 0.2f)

/** 贴在顶栏/输入栏旁的锚定菜单不压暗背景，只留一层透明的点击拦截层。 */
val ScrimNone: Color
    get() = Color.Transparent

/**
 * 液态玻璃：半透明底 + 上缘反光 + 1dp 亮边 + 柔和外阴影。
 *
 * 不做高斯模糊；这里只让背景透一点，再用细高光和柔和阴影区分层级。
 */
object AppGlass {
    /** 常驻控件（顶栏胶囊、输入栏）的底色透明度：能看见模糊，但文字仍然清楚。 */
    const val Alpha = 0.72f
    /** 承载文字的弹层（菜单）：可读性优先，只留一点透光。 */
    const val AlphaMenu = 0.9f
    const val AlphaStrong = 0.86f
    /** 模糊半径。太小看不出磨砂，太大就把文字糊成色块。 */
    val Blur = 30.dp
    val RimTop = Color.White.copy(alpha = 0.9f)
    val RimBottom = Color.White.copy(alpha = 0.25f)
    val InnerShade = Color(0x0D101827)
    val Shadow = Color(0x24101827)
}

/**
 * 常驻面板：实心底 + 一档阴影 + 一条细边。
 *
 * 液态玻璃的高光与内阴影是给浮层用的；输入栏这种一直在屏幕上的元素
 * 叠上这些材质会显得脏，也会和正文抢注意力。
 */
@Composable
fun Modifier.solidPanel(
    corner: Dp = AppRadius.Large,
    elevation: Dp = 6.dp,
): Modifier {
    val shape = RoundedCornerShape(corner)
    val surface = MaterialTheme.colorScheme.surface
    val outline = MaterialTheme.colorScheme.outlineVariant
    return this
        .shadow(elevation, shape, clip = false, ambientColor = AppGlass.Shadow, spotColor = AppGlass.Shadow)
        .clip(shape)
        .background(surface, shape)
        .drawWithContent {
            drawContent()
            val inset = 0.5.dp.toPx()
            drawRoundRect(
                color = outline,
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2, size.height - inset * 2),
                cornerRadius = CornerRadius(corner.toPx() - inset),
                style = Stroke(1.dp.toPx()),
            )
        }
}

/**
 * 共享玻璃 pane。
 *
 * 两处关键约束：
 * 1. HazeStyle 的 backgroundColor 默认不透明，会把模糊盖死，必须显式给透明。
 * 2. hazeEffect 必须是最外层的 modifier。放在 shadow / clip 之后时，
 *    前面那些 modifier 会建离屏图层，Haze 捕不到背景，退化成纯色。
 */
@Composable
fun Modifier.glassPane(
    hazeState: dev.chrisbanes.haze.HazeState,
    corner: Dp = AppRadius.XLarge,
    tint: Color = MaterialTheme.colorScheme.surface,
    tintAlpha: Float = AppGlass.Alpha,
    blurRadius: Dp = AppGlass.Blur,
    elevation: Dp = 12.dp,
): Modifier {
    val shape = RoundedCornerShape(corner)
    val style = HazeStyle(
        backgroundColor = Color.Transparent,
        tint = HazeTint(tint.copy(alpha = tintAlpha)),
        blurRadius = blurRadius,
        noiseFactor = 0f,
    )
    return this
        // 先裁剪再模糊。反过来时 hazeEffect 按矩形节点铺开，相邻胶囊会连成一条白带
        .clip(shape)
        .hazeEffect(state = hazeState, style = style) {
            blurEnabled = true
            this.blurRadius = blurRadius
            this.noiseFactor = 0f
            backgroundColor = Color.Transparent
            alpha = 1f
            // 默认是矩形边缘，模糊会按矩形边界铺开、露出硬边；
            // 必须包一层跟控件相同的圆角形状，边缘才会顺着胶囊走。
            blurredEdgeTreatment = androidx.compose.ui.draw.BlurredEdgeTreatment(shape)
        }
}

@Composable
fun Modifier.controlSurface(
    corner: Dp,
    alpha: Float = AppGlass.Alpha,
    elevation: Dp = 6.dp,
    hazeState: dev.chrisbanes.haze.HazeState? = null,
): Modifier = when {
    !LocalAppearance.current.glass ->
        clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.surface)
    // 有背景源就用真模糊；没有就只能退化成半透明白底
    hazeState != null ->
        glassPane(hazeState = hazeState, corner = corner, tintAlpha = alpha, elevation = elevation)
    else -> liquidGlass(corner = corner, alpha = alpha, elevation = elevation)
}

@Composable
fun Modifier.liquidGlass(
    corner: Dp = AppRadius.XLarge,
    tint: Color = Color.Unspecified,
    alpha: Float = AppGlass.Alpha,
    elevation: Dp = 14.dp,
): Modifier {
    val surface = if (tint == Color.Unspecified) MaterialTheme.colorScheme.surface else tint
    val shape = RoundedCornerShape(corner)
    return this
        .shadow(elevation, shape, clip = false, ambientColor = AppGlass.Shadow, spotColor = AppGlass.Shadow)
        .clip(shape)
        .drawBehind {
            drawRect(surface.copy(alpha = alpha))
            // 上缘高光：模拟光从左上打进来
            drawRect(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.5f), Color.White.copy(alpha = 0f)),
                    endY = size.height * 0.6f,
                ),
            )
            // 下缘内阴影：玻璃边缘的厚度感
            drawRect(
                Brush.verticalGradient(
                    listOf(Color.Transparent, AppGlass.InnerShade),
                    startY = size.height * 0.55f,
                ),
            )
        }
        .drawWithContent {
            drawContent()
            val inset = 0.5.dp.toPx()
            drawRoundRect(
                brush = Brush.linearGradient(listOf(AppGlass.RimTop, AppGlass.RimBottom)),
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2, size.height - inset * 2),
                cornerRadius = CornerRadius(corner.toPx() - inset),
                style = Stroke(1.dp.toPx()),
            )
        }
}

/** 卡片细边：纯色底上靠这条 1dp 边区分层次。 */
@Composable
fun cardBorderStroke() = BorderStroke(1.dp, MaterialTheme.colorScheme.background)

/** 用户气泡（右对齐）：右上角收窄，气泡朝向说话的人。 */
val UserBubbleShape = RoundedCornerShape(
    topStart = 20.dp,
    topEnd = AppRadius.Tiny,
    bottomStart = 20.dp,
    bottomEnd = 20.dp,
)

/** 助手气泡（左对齐）：左上角收窄，与用户气泡方向相反。 */
val AssistantBubbleShape = RoundedCornerShape(
    topStart = AppRadius.Tiny,
    topEnd = 20.dp,
    bottomStart = 20.dp,
    bottomEnd = 20.dp,
)

/**
 * 气泡底色。
 *
 * 聊天页的两种气泡都不能用品牌主色：用户气泡是浅蓝，助手气泡是浅灰，
 * 对比靠明度而不是色相，黑白主题下也不会冒出突兀的蓝色。
 */
@Composable
fun userBubbleColor(): Color =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF2B3B52) else Color(0xFFDCE7F5)

@Composable
fun assistantBubbleColor(): Color =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF242424) else Color(0xFFF1F1F1)
