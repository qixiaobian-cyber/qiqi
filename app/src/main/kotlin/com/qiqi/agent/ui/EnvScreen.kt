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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.data.EnvRules
import com.qiqi.agent.data.EnvVar
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/**
 * 环境变量。设好后 shell 与沙箱里都能读到。
 *
 * 这里只做配置，不在这里执行任何东西——变量注入发生在每次命令启动时，
 * 改完立刻对下一条命令生效，不需要重启。
 */
@Composable
fun EnvScreen(
    vars: List<EnvVar>,
    newKey: String,
    onNewKey: (String) -> Unit,
    newValue: String,
    onNewValue: (String) -> Unit,
    onSave: (List<EnvVar>) -> Unit,
    onBack: () -> Unit,
) {
    var draft by remember(vars) { mutableStateOf(vars) }
    var adding by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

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
                "环境变量", fontWeight = FontWeight.Medium, modifier = Modifier.align(Alignment.Center),
            )
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(50),
                modifier = Modifier.align(Alignment.CenterEnd).clickable {
                    onNewKey("")
                    onNewValue("")
                    adding = true
                    error = null
                },
            ) {
                Text(
                    "添加",
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(screenScroll("EnvScreen.kt:0"))
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            error?.let { message ->
                Text(
                    message,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            if (draft.isEmpty()) {
                EmptyState(
                    icon = QiIcon.Terminal,
                    title = "还没有自定义变量",
                    hint = "添加后，shell 与 Linux 沙箱里都能读到。",
                )
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(AppRadius.Medium),
                    border = cardBorderStroke(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        draft.forEachIndexed { index, item ->
                            EnvRow(
                                item = item,
                                onToggle = {
                                    draft = draft.toMutableList().also {
                                        it[index] = item.copy(enabled = !item.enabled)
                                    }
                                    onSave(draft)
                                },
                                onDelete = {
                                    draft = draft.filterIndexed { i, _ -> i != index }
                                    onSave(draft)
                                },
                            )
                            if (index != draft.lastIndex) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp)
                                        .height(1.dp)
                                        .background(MaterialTheme.colorScheme.outlineVariant),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                "出于安全考虑，PATH、LD_PRELOAD 这类能改变程序加载与命令解析的变量不允许设置。",
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (adding) {
        AddEnvDialog(
            key = newKey,
            onKey = onNewKey,
            value = newValue,
            onValue = onNewValue,
            onDismiss = { adding = false },
            onConfirm = { key, value ->
                val nameError = EnvRules.checkName(key)
                if (nameError != null) {
                    error = nameError
                    return@AddEnvDialog
                }
                val valueError = EnvRules.checkValue(value)
                if (valueError != null) {
                    error = valueError
                    return@AddEnvDialog
                }
                if (draft.any { it.key == key }) {
                    error = "变量 $key 已存在"
                    return@AddEnvDialog
                }
                draft = draft + EnvVar(key, value)
                onSave(draft)
                adding = false
                error = null
                onNewKey("")
                onNewValue("")
            },
        )
    }
}

@Composable
private fun EnvRow(item: EnvVar, onToggle: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                item.key,
                fontSize = 14.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                // 值可能很长，也可能像密钥，这里不整体铺开
                if (item.value.length > 40) item.value.take(40) + "…" else item.value,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            "删除",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.clickable(onClick = onDelete).padding(horizontal = 8.dp),
        )
        Switch(
            checked = item.enabled,
            onCheckedChange = { onToggle() },
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
            ),
        )
    }
}

/** 添加对话框。两个输入框：变量名与值。 */
@Composable
private fun AddEnvDialog(
    key: String,
    onKey: (String) -> Unit,
    value: String,
    onValue: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            androidx.compose.material3.TextButton(
                onClick = { onConfirm(key.trim(), value) },
                enabled = key.isNotBlank(),
            ) { Text("添加") }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text("取消") }
        },
        title = { Text("新增环境变量") },
        text = {
            Column {
                EnvField(label = "变量名", value = key, onChange = onKey, placeholder = "例如 API_KEY")
                Spacer(Modifier.height(12.dp))
                EnvField(label = "值", value = value, onChange = onValue, placeholder = "变量内容")
            }
        },
    )
}

@Composable
private fun EnvField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
) {
    Column {
        Text(
            label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(AppRadius.Small),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                if (value.isEmpty()) {
                    Text(
                        placeholder,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onChange,
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
