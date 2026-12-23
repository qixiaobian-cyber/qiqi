package com.qiqi.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.ui.theme.AppRadius

/**
 * 首次启动的账号页。
 *
 * 登录是可选但推荐的一步：登录后才能用云备份，名字与头像也跟着账号走。
 * 点「先不登录」直接进主界面，之后能在设置里补。
 */
@Composable
fun WelcomeScreen(
    busy: Boolean,
    message: String?,
    codeSent: Boolean,
    onSendCode: (String) -> Unit,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String, String) -> Unit,
    /** 已有七站账号时，用七站用户名密码直接绑定。 */
    onLinkQizhan: (email: String, password: String, qzUser: String, qzPass: String) -> Unit,
    onSkip: () -> Unit,
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var isRegister by remember { mutableStateOf(false) }
    // 七站已有账号：不发验证码，直接用七站的用户名密码绑定
    var linkMode by remember { mutableStateOf(false) }
    var qzUser by remember { mutableStateOf("") }
    var qzPass by remember { mutableStateOf("") }
    // 发码后 60 秒内不允许重发，避免连点把七站的发信配额打空
    var cooldown by remember { mutableStateOf(0) }

    LaunchedEffect(codeSent) {
        if (codeSent && cooldown == 0) {
            cooldown = 60
            while (cooldown > 0) {
                kotlinx.coroutines.delay(1_000)
                cooldown -= 1
            }
        }
    }

    val ready = email.isNotBlank() && password.isNotBlank() && !busy && when {
        !isRegister -> true
        linkMode -> qzUser.isNotBlank() && qzPass.isNotBlank()
        else -> code.isNotBlank()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(screenScroll("WelcomeScreen.kt:0"))
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(48.dp))

        Surface(
            color = MaterialTheme.colorScheme.primary,
            shape = RoundedCornerShape(24.dp),
        ) {
            Box(modifier = Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                QiIcon(QiIcon.Sparkle, size = 32.dp, color = MaterialTheme.colorScheme.onPrimary, stroke = 1.8.dp)
            }
        }

        Spacer(Modifier.height(22.dp))
        Text(
            "欢迎来到七七",
            fontSize = 28.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "登录后同步名字、头像与云备份\n换设备也能继续使用",
            fontSize = 14.sp,
            lineHeight = 21.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(28.dp))

        OutlinedTextField(
            value = email,
            onValueChange = { email = it.trim() },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            enabled = !busy,
            shape = RoundedCornerShape(AppRadius.Medium),
            placeholder = { Text("邮箱", fontSize = 15.sp) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            enabled = !busy,
            shape = RoundedCornerShape(AppRadius.Medium),
            placeholder = { Text("密码（至少 6 位）", fontSize = 15.sp) },
            visualTransformation = PasswordVisualTransformation(),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
        )

        if (isRegister) {
            Spacer(Modifier.height(10.dp))
            if (linkMode) {
                // 已有七站账号：不发验证码，直接填七站用户名密码
                OutlinedTextField(
                    value = qzUser,
                    onValueChange = { qzUser = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !busy,
                    shape = RoundedCornerShape(AppRadius.Medium),
                    placeholder = { Text("七站的用户名", fontSize = 15.sp) },
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = qzPass,
                    onValueChange = { qzPass = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !busy,
                    shape = RoundedCornerShape(AppRadius.Medium),
                    placeholder = { Text("七站的密码", fontSize = 15.sp) },
                    visualTransformation = PasswordVisualTransformation(),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "填已有七站账号的用户名密码，不用重新注册。\n七七会建同邮箱的本地账号并绑过去，额度与历史都保留。",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.outline,
                )
            } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.trim() },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    enabled = !busy,
                    shape = RoundedCornerShape(AppRadius.Medium),
                    placeholder = { Text("邮箱验证码", fontSize = 15.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                )
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(AppRadius.Medium),
                ) {
                    TextButton(
                        onClick = { onSendCode(email) },
                        enabled = !busy && email.isNotBlank() && cooldown == 0,
                        modifier = Modifier.height(56.dp),
                    ) {
                        Text(
                            when {
                                cooldown > 0 -> "${cooldown}s"
                                codeSent -> "重新发送"
                                else -> "发送验证码"
                            },
                            fontSize = 13.sp,
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "验证码由七站发送到你的邮箱，注册后可直接用七站模型额度",
                fontSize = 11.sp,
                lineHeight = 16.sp,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.outline,
            )
            }
        }

        message?.let {
            Spacer(Modifier.height(10.dp))
            Text(
                it,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(20.dp))

        Surface(
            color = if (ready) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(AppRadius.Medium),
            modifier = Modifier.fillMaxWidth(),
        ) {
            TextButton(
                onClick = {
                    when {
                        isRegister && linkMode -> onLinkQizhan(email, password, qzUser, qzPass)
                        isRegister -> onRegister(email, password, code)
                        else -> onLogin(email, password)
                    }
                },
                enabled = ready,
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        when {
                            busy -> "处理中…"
                            isRegister && linkMode -> "绑定并登录"
                            isRegister -> "注册并登录"
                            else -> "登录"
                        },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (ready) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        TextButton(onClick = { isRegister = !isRegister }, enabled = !busy) {
            Text(
                if (isRegister) "已有账号？去登录" else "没有账号？去注册",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (isRegister) {
            TextButton(
                onClick = { linkMode = !linkMode },
                enabled = !busy,
            ) {
                Text(
                    if (linkMode) "返回用验证码注册" else "我在七站已有账号",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(24.dp))

        TextButton(onClick = onSkip, enabled = !busy) {
            Text(
                "先不登录",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "不登录也能正常聊天，只是没有云备份，名字和头像用默认的",
            fontSize = 11.sp,
            lineHeight = 16.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.outline,
        )
        Spacer(Modifier.height(28.dp))
    }
}
