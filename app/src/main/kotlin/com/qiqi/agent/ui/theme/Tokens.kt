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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 全局数值阶梯。散落的 6-30dp 圆角、0.12/0.25/0.32 遮罩和 9-22sp 字号
 * 统一收口到这里，新界面一律从这套取值。
 */

/** 圆角：微 6 / 小 10 / 中 16 / 大 24 / 超大 28 / 胶囊用 CircleShape。嵌套时内圆角 = 外圆角 - 内边距。 */
object AppRadius {
    val Tiny = 6.dp
    val Small = 10.dp
    val Medium = 16.dp
    val Large = 24.dp
    val XLarge = 28.dp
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
    val Card = 2.dp
    val Popup = 8.dp
}

/** 弹层遮罩。黑色会把暖米色底压成灰褐，用极淡的暖黑，只轻轻压一层。 */
val ScrimColor: Color
    get() = Color(0xFF2A2318).copy(alpha = 0.16f)

/** 贴在顶栏/输入栏旁的锚定菜单不压暗背景，只留一层透明的点击拦截层。 */
val ScrimNone: Color
    get() = Color.Transparent

/**
 * 液态玻璃：半透明底 + 上缘反光 + 1dp 亮边 + 柔和外阴影。
 *
 * 不做高斯模糊——糊一层毛玻璃会把背后的暖米色搅成灰，反而脏；
 * 这里只让背景透一点点，再靠高光和亮边把面板“立”起来。
 */
object AppGlass {
    /** 面板底色透明度：太低字会飘，太高就退化成实心白。 */
    const val Alpha = 0.82f
    const val AlphaStrong = 0.9f
    val RimTop = Color.White.copy(alpha = 0.9f)
    val RimBottom = Color.White.copy(alpha = 0.25f)
    val InnerShade = Color(0x0D2A2318)
    val Shadow = Color(0x242A2318)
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
fun cardBorderStroke() = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)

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
