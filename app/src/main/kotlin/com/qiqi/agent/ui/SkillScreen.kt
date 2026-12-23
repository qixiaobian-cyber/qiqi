package com.qiqi.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.skill.Skill
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.cardBorderStroke

/**
 * 技能管理。
 *
 * 技能是纯文件（`<id>/SKILL.md`），所以安装有两条路：从文件选 zip/单个 md，
 * 或直接把内容粘进来。后者对「从网页复制一段技能」最省事。
 */
@Composable
fun SkillScreen(
    skills: List<Skill>,
    message: String?,
    busy: Boolean,
    pasteOpen: Boolean,
    onPasteOpen: (Boolean) -> Unit,
    pasteDraft: String,
    onPasteDraft: (String) -> Unit,
    githubOpen: Boolean,
    onGithubOpen: (Boolean) -> Unit,
    githubDraft: String,
    onGithubDraft: (String) -> Unit,
    onBack: () -> Unit,
    onImportZip: () -> Unit,
    onImportText: (String) -> Unit,
    onImportGitHub: (String) -> Unit,
    onCheckUpdates: () -> Unit,
    onExport: () -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onUninstall: (String) -> Unit,
    onOpen: (Skill) -> Unit,
) {
    if (githubOpen) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { onGithubOpen(false) },
            title = { Text("从 GitHub 安装", fontSize = 15.sp, fontWeight = FontWeight.Medium) },
            text = {
                Column {
                    BasicTextField(
                        value = githubDraft,
                        onValueChange = onGithubDraft,
                        singleLine = true,
                        textStyle = TextStyle(
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.surfaceVariant,
                                RoundedCornerShape(AppRadius.Small),
                            )
                            .padding(12.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "支持仓库地址，也支持带子目录的地址：" +
                            "https://github.com/用户/仓库/tree/分支/skills/某个技能",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = githubDraft.isNotBlank() && !busy,
                    onClick = {
                        onImportGitHub(githubDraft.trim())
                        onGithubOpen(false)
                        onGithubDraft("")
                    },
                ) { Text(if (busy) "安装中…" else "安装") }
            },
            dismissButton = {
                TextButton(onClick = { onGithubOpen(false) }) { Text("取消") }
            },
        )
    }

    if (pasteOpen) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding(),
        ) {
            PageBar(title = "粘贴 SKILL.md", onBack = { onPasteOpen(false) })

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(screenScroll("SkillScreen.kt:0"))
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(AppRadius.Large),
                    border = cardBorderStroke(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(modifier = Modifier.padding(14.dp)) {
                        if (pasteDraft.isBlank()) {
                            Text(
                                "把 SKILL.md 的内容整段粘进来，开头的 --- 和 name/description 要保留",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        BasicTextField(
                            value = pasteDraft,
                            onValueChange = onPasteDraft,
                            minLines = 14,
                            textStyle = TextStyle(
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                PrimaryPill(
                    text = "安装",
                    enabled = pasteDraft.isNotBlank(),
                    onClick = {
                        onImportText(pasteDraft)
                        onPasteDraft("")
                        onPasteOpen(false)
                    },
                )
                Spacer(Modifier.height(24.dp))
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        PageBar(title = "技能", onBack = onBack, action = "＋" to onImportZip)

        if (skills.isEmpty()) {
            EmptyState(
                icon = QiIcon.Sparkle,
                title = "还没有技能",
                hint = "技能是一份 SKILL.md，装好后模型能按需读取其中的步骤。",
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            LazyColumn(
                state = screenListScroll("skills"),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (message != null) {
                    item { Notice(message) }
                }
                items(skills, key = { it.id }) { skill ->
                    SkillRow(
                        skill = skill,
                        onOpen = { onOpen(skill) },
                        onToggle = { onToggle(skill.id, it) },
                        onUninstall = { onUninstall(skill.id) },
                    )
                }
                item {
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PillButton("选文件安装", onClick = onImportZip)
                        PillButton("粘贴内容") { onPasteOpen(true) }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PillButton("从 GitHub 安装") { onGithubOpen(true) }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun SkillRow(
    skill: Skill,
    onOpen: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onUninstall: () -> Unit,
) {
    var confirming by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Large),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    modifier = Modifier.weight(1f).clickable(onClick = onOpen),
                ) {
                    Text(
                        skill.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (skill.description.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            skill.description,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            maxLines = 3,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Switch(
                    checked = skill.enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = MaterialTheme.colorScheme.primary,
                    ),
                )
            }

            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    skill.id,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (confirming) {
                    TextButton(onClick = onUninstall) {
                        Text("确认删除", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { confirming = false }) {
                        Text("取消", fontSize = 12.sp)
                    }
                } else {
                    TextButton(onClick = { confirming = true }) {
                        Text("删除", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun Notice(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Medium),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun PillButton(text: String, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(50),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun PrimaryPill(text: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (enabled) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(50),
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick),
    ) {
        Box(modifier = Modifier.padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
            Text(
                text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (enabled) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 单个技能详情：直接显示 SKILL.md 正文，方便确认装对了。 */
@Composable
fun SkillDetailScreen(skill: Skill, onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        PageBar(title = skill.name, onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(screenScroll("SkillScreen.kt:1"))
                .padding(horizontal = 14.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(AppRadius.Large),
                border = cardBorderStroke(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = skill.body.ifBlank { "（这个技能没有正文）" },
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(16.dp),
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun PageBar(title: String, onBack: () -> Unit, action: Pair<String, () -> Unit>? = null) {
    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(50),
            modifier = Modifier.size(38.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    "←",
                    fontSize = 17.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.clickable(onClick = onBack),
                )
            }
        }
        Text(
            title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.align(Alignment.Center),
        )
        action?.let { (label, onClick) ->
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(50),
                modifier = Modifier.align(Alignment.CenterEnd).size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        label,
                        fontSize = 17.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.clickable(onClick = onClick),
                    )
                }
            }
        }
    }
}
