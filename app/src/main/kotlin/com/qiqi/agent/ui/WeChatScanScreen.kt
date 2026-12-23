package com.qiqi.agent.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/** 无波纹点击，可禁用。 */
@Composable
private fun Modifier.plainClick(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier = this.then(
    Modifier.clickable(
        enabled = enabled,
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClick = onClick,
    )
)

/**
 * 微信扫码绑定页。
 *
 * 二维码内容来自腾讯 iLink 接口，本地编码成图；扫码确认后由 ViewModel 换到
 * bot_token 并写入凭据。这一页只负责展示进度、接收配对码和重开二维码。
 */
@Composable
fun WeChatScanScreen(
    qrContent: String,
    message: String,
    scanning: Boolean,
    needCode: Boolean,
    codeInput: String,
    onCodeChange: (String) -> Unit,
    onSubmitCode: () -> Unit,
    onRegenerate: () -> Unit,
    onCancel: () -> Unit,
    onBack: () -> Unit,
) {
    val qr = remember(qrContent) { qrBitmap(qrContent) }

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
                modifier = Modifier.size(38.dp).plainClick { onBack() },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    QiIcon(QiIcon.Back, size = 17.dp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            Text(
                "连接微信",
                fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(screenScroll("WeChatScanScreen.kt:0"))
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(24.dp))

            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(AppRadius.Large),
                border = cardBorderStroke(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (qr != null) {
                        Image(
                            bitmap = qr,
                            contentDescription = "微信绑定二维码",
                            modifier = Modifier.size(232.dp),
                        )
                    } else {
                        Box(
                            modifier = Modifier.size(232.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.5.dp,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        message,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            if (needCode) {
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = codeInput,
                    onValueChange = onCodeChange,
                    label = { Text("配对码", fontSize = 12.sp) },
                    placeholder = { Text("手机上显示的数字", fontSize = 12.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp),
                    shape = RoundedCornerShape(AppRadius.Medium),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = if (codeInput.isBlank()) {
                        MaterialTheme.colorScheme.surfaceVariant
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .plainClick(enabled = codeInput.isNotBlank()) { onSubmitCode() },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            "确认配对码",
                            fontSize = 14.sp,
                            color = if (codeInput.isBlank()) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onPrimary
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(50),
                border = cardBorderStroke(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .plainClick { onRegenerate() },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("重新生成二维码", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                }
            }

            if (scanning) {
                Spacer(Modifier.height(20.dp))
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.5.dp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Spacer(Modifier.height(24.dp))
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                shape = RoundedCornerShape(AppRadius.Large),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("扫完之后", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "微信里会多出一个「微信 ClawBot」对话，点进去就是和七七聊天的地方。" +
                            "扫完还要在手机上点一次确认，有时会让你输入一串配对码。",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "这是腾讯官方开放的机器人通道：只有单聊，没有群聊；" +
                            "而且只在你发消息后的 24 小时内允许回复。",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "七七需要一直在后台运行才能收到微信消息，建议在「后台运行」里放行自启动与电池优化。",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(50),
                border = cardBorderStroke(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .plainClick { onCancel() },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("取消绑定", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}
