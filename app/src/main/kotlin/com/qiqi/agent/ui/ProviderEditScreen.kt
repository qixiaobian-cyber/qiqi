package com.qiqi.agent.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qiqi.agent.provider.BalanceClient
import com.qiqi.agent.provider.BalanceResult
import com.qiqi.agent.provider.ModelCapability
import com.qiqi.agent.provider.ModelKind
import com.qiqi.agent.provider.ModelModality
import com.qiqi.agent.provider.ModelProfile
import com.qiqi.agent.provider.ProviderProfile
import com.qiqi.agent.provider.ProviderProtocol
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.ScrimNone
import kotlinx.coroutines.launch

/** 供应商编辑页的三个分区。 */
private enum class ProviderTab(val label: String) {
    CONFIG("配置"),
    MODELS("模型"),
    ADVANCED("高级设置"),
}

/**
 * 供应商编辑。
 *
 * 编辑的是 [ProviderDraft]，改动在点保存时才落盘；模型的新增、删除、设为默认
 * 都只动草稿，取消编辑不会污染已保存的配置。
 */
@Composable
fun ProviderEditScreen(
    draft: ProviderDraft,
    tab: Int,
    onTab: (Int) -> Unit,
    onBack: () -> Unit,
    onUpdate: ((ProviderDraft) -> ProviderDraft) -> Unit,
    onFetchModels: () -> Unit,
    onTest: () -> Unit,
    onSave: () -> Unit,
    onSaveAndBack: () -> Unit,
    hasChanges: Boolean,
    active: Boolean,
    modelListIndex: Int,
    modelListOffset: Int,
    modelQuery: String,
    onModelListPosition: (Int, Int) -> Unit,
    onModelQuery: (String) -> Unit,
    onEditModel: (String) -> Unit,
    onAddNewModel: (String) -> Unit,
) {
    ProviderEditScreenContent(
        draft = draft,
        tab = tab,
        onTab = onTab,
        onBack = onBack,
        onUpdate = onUpdate,
        onFetchModels = onFetchModels,
        onTest = onTest,
        onSave = onSave,
        onSaveAndBack = onSaveAndBack,
        hasChanges = hasChanges,
        active = active,
        modelListIndex = modelListIndex,
        modelListOffset = modelListOffset,
        modelQuery = modelQuery,
        onModelListPosition = onModelListPosition,
        onModelQuery = onModelQuery,
        onEditModel = onEditModel,
        onAddNewModel = onAddNewModel,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProviderEditScreenContent(
    draft: ProviderDraft,
    tab: Int,
    onTab: (Int) -> Unit,
    onBack: () -> Unit,
    onUpdate: ((ProviderDraft) -> ProviderDraft) -> Unit,
    onFetchModels: () -> Unit,
    onTest: () -> Unit,
    onSave: () -> Unit,
    onSaveAndBack: () -> Unit,
    hasChanges: Boolean,
    active: Boolean,
    modelListIndex: Int,
    modelListOffset: Int,
    modelQuery: String,
    onModelListPosition: (Int, Int) -> Unit,
    onModelQuery: (String) -> Unit,
    onEditModel: (String) -> Unit,
    onAddNewModel: (String) -> Unit,
) {
    val currentTab = ProviderTab.entries.getOrElse(tab) { ProviderTab.CONFIG }
    var newModelName by remember { mutableStateOf<String?>(null) }
    var confirmExit by remember { mutableStateOf(false) }
    val modelListState = remember { LazyListState(modelListIndex, modelListOffset) }
    LaunchedEffect(modelListState) {
        snapshotFlow { modelListState.firstVisibleItemIndex to modelListState.firstVisibleItemScrollOffset }
            .collect { (index, offset) -> onModelListPosition(index, offset) }
    }
    val configScroll = screenScroll("ProviderEditScreen.kt:0")
    val advancedScroll = screenScroll("ProviderEditScreen.kt:1")
    val requestBack: () -> Unit = { if (hasChanges) confirmExit = true else onBack() }
    BackHandler(enabled = active, onBack = requestBack)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    onClick = requestBack,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        QiIcon(QiIcon.Back, size = 18.dp)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(AppRadius.Small)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = draft.name.trim().take(1).uppercase().ifEmpty { "?" },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = draft.name.ifBlank { "新建供应商" },
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = ProviderProtocol.from(draft.protocolId).label,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onSave) { Text("保存", fontWeight = FontWeight.SemiBold) }
            }
        },
        bottomBar = {
            if (currentTab == ProviderTab.MODELS) {
                ModelsBar(
                    availableCount = draft.availableModels.size,
                    onOpenAvailable = { onUpdate { it.copy(availableOpen = true) } },
                    onAddNewModel = { newModelName = "" },
                    onSave = onSave,
                )
            } else {
                SaveBar(isNew = draft.isNew, onSave = onSave)
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            TabStrip(ProviderTab.entries.map { it.label }, currentTab.ordinal) { onTab(it) }
            draft.fetchMessage?.let { message ->
                Text(
                    message, fontSize = 12.sp,
                    color = if (draft.fetchOk) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            when (currentTab) {
                ProviderTab.CONFIG -> ConfigTab(
                    draft = draft,
                    scrollState = configScroll,
                    onUpdate = onUpdate,
                    onFetchModels = onFetchModels,
                )

                ProviderTab.MODELS -> ModelsTab(
                    draft = draft,
                    listState = modelListState,
                    query = modelQuery,
                    onQuery = onModelQuery,
                    onUpdate = onUpdate,
                    onFetchModels = onFetchModels,
                    onEditModel = onEditModel,
                )

                ProviderTab.ADVANCED -> AdvancedTab(
                    draft = draft,
                    scrollState = advancedScroll,
                    onUpdate = onUpdate,
                    onTest = onTest,
                )
            }
        }
    }

    if (confirmExit && active) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("有尚未保存的修改") },
            text = { Text("保存后再离开，或继续编辑。") },
            confirmButton = {
                TextButton(onClick = { confirmExit = false; onSaveAndBack() }) { Text("保存并返回") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { confirmExit = false; onBack() }) { Text("放弃修改") }
                    TextButton(onClick = { confirmExit = false }) { Text("继续编辑") }
                }
            },
        )
    }

    if (draft.availableOpen && active) {
        AvailableModelsSheet(
            draft = draft,
            onUpdate = onUpdate,
            onDismiss = { onUpdate { it.copy(availableOpen = false) } },
        )
    }

    newModelName?.let { current ->
        NameInputDialog(
            title = "添加模型",
            label = "模型 ID",
            value = current,
            confirmLabel = "下一步",
            onDismiss = { newModelName = null },
            onConfirm = { name ->
                newModelName = null
                onAddNewModel(name)
            },
        )
    }
}

@Composable
private fun SaveBar(isNew: Boolean, onSave: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(AppRadius.XLarge),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.padding(5.dp),
        ) {
            Surface(
                onClick = onSave,
                shape = RoundedCornerShape(AppRadius.XLarge),
                color = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                modifier = Modifier.height(46.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 30.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("保存", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    if (isNew) {
                        Text(
                            "新供应商",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabStrip(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val active = index == selected
            Surface(
                onClick = { onSelect(index) },
                shape = RoundedCornerShape(AppRadius.Medium),
                color = if (active) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.secondaryContainer,
                contentColor = if (active) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        maxLines = 1,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

// ---------- 配置 ----------

@Composable
private fun ConfigTab(
    draft: ProviderDraft,
    scrollState: ScrollState,
    onUpdate: ((ProviderDraft) -> ProviderDraft) -> Unit,
    onFetchModels: () -> Unit,
) {
    var balance by remember { mutableStateOf<BalanceResult?>(null) }
    var balanceLoading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    var showKey by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SettingCard {
            ToggleRow(
                title = "是否启用",
                subtitle = "停用后不会出现在聊天模型选择里",
                checked = draft.enabled,
                onCheckedChange = { on -> onUpdate { it.copy(enabled = on) } },
            )
        }

        SettingCard {
            FieldBlock("名称") {
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { name -> onUpdate { it.copy(name = name) } },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(AppRadius.Medium),
                    placeholder = { Text("给这个供应商起个名字", fontSize = 14.sp) },
                )
            }

            RowDivider()

            FieldBlock("API Key") {
                OutlinedTextField(
                    value = draft.apiKey,
                    onValueChange = { key -> onUpdate { it.copy(apiKey = key) } },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(AppRadius.Medium),
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Text(if (showKey) "隐藏" else "显示", fontSize = 12.sp)
                        }
                    },
                )
            }

            RowDivider()

            FieldBlock("备用 Key") {
                OutlinedTextField(
                    value = draft.extraKeys,
                    onValueChange = { keys -> onUpdate { it.copy(extraKeys = keys) } },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
                    shape = RoundedCornerShape(AppRadius.Medium),
                    placeholder = {
                        Text("一行一个，留空表示只用上面那把", fontSize = 13.sp)
                    },
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "主 Key 遇到 401 / 403 / 429 时按顺序换下一把；参数错、地址错不会换。",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            RowDivider()

            FieldBlock("API Base Url") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = draft.baseUrl,
                        onValueChange = { url -> onUpdate { it.copy(baseUrl = url) } },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = RoundedCornerShape(AppRadius.Medium),
                        placeholder = { Text("https://api.example.com/v1", fontSize = 14.sp) },
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = onFetchModels, enabled = !draft.fetching) {
                        Text(if (draft.fetching) "获取中" else "获取模型", fontSize = 13.sp)
                    }
                }
                draft.fetchMessage?.let { message ->
                    Text(
                        text = message,
                        fontSize = 12.sp,
                        color = if (draft.fetchOk) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }

            if (ProviderProtocol.from(draft.protocolId) == ProviderProtocol.OPENAI) {
                RowDivider()

                FieldBlock("API 路径") {
                    OutlinedTextField(
                        value = draft.apiPath,
                        onValueChange = { path -> onUpdate { it.copy(apiPath = path) } },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(AppRadius.Medium),
                        placeholder = { Text(ProviderProfile.DEFAULT_API_PATH, fontSize = 14.sp) },
                    )
                    Text(
                        "拼在 Base Url 后面，网关改写过接口时用得上",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }

        SettingCard {
            if (ProviderProtocol.from(draft.protocolId) == ProviderProtocol.OPENAI) {
                ToggleRow(
                    title = "Response API",
                    subtitle = "改用 /responses 接口。网关只实现 /chat/completions 时请关掉。",
                    checked = draft.responsesApi,
                    onCheckedChange = { value -> onUpdate { it.copy(responsesApi = value) } },
                )
                RowDivider()
                ToggleRow(
                    title = "回传历史思考过程",
                    subtitle = "把历史里的 reasoning_content 一并发回，部分推理模型多轮对话需要它。",
                    checked = draft.resendReasoning,
                    onCheckedChange = { value -> onUpdate { it.copy(resendReasoning = value) } },
                )
                RowDivider()
            }
            ToggleRow(
                title = "获取账户余额",
                subtitle = "支持 DeepSeek、OpenRouter、SiliconFlow、Moonshot；其它供应商会提示没有公开接口。",
                checked = draft.queryBalance,
                onCheckedChange = { value ->
                    onUpdate { it.copy(queryBalance = value) }
                    balance = null
                },
            )
            if (draft.queryBalance) {
                RowDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            if (balanceLoading) return@TextButton
                            balanceLoading = true
                            scope.launch {
                                balance = BalanceClient.query(
                                    ProviderProfile(
                                        id = draft.id.orEmpty(),
                                        name = draft.name,
                                        baseUrl = draft.baseUrl,
                                        apiKey = draft.apiKey,
                                    ),
                                )
                                balanceLoading = false
                            }
                        },
                        enabled = !balanceLoading,
                    ) {
                        Text(if (balanceLoading) "查询中…" else "查询余额", fontSize = 13.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = balance?.text ?: "尚未查询",
                        fontSize = 12.sp,
                        color = if (balance?.ok == false) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ---------- 模型 ----------

@Composable
private fun ModelsBar(
    availableCount: Int,
    onOpenAvailable: () -> Unit,
    onAddNewModel: () -> Unit,
    onSave: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(AppRadius.XLarge),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                Surface(
                    onClick = onOpenAvailable,
                    shape = RoundedCornerShape(AppRadius.Large),
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(46.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        QiIcon(QiIcon.List, size = 18.dp)
                    }
                }
                if (availableCount > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 6.dp, y = (-6).dp)
                            .background(Color(0xFFD2554E), CircleShape)
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = "$availableCount",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onAddNewModel,
                shape = RoundedCornerShape(AppRadius.Large),
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    QiIcon(QiIcon.Plus, size = 16.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("添加新模型", fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onSave, modifier = Modifier.height(46.dp)) { Text("保存") }
        }
    }
}

@Composable
private fun ModelsTab(
    draft: ProviderDraft,
    listState: LazyListState,
    query: String,
    onQuery: (String) -> Unit,
    onUpdate: ((ProviderDraft) -> ProviderDraft) -> Unit,
    onFetchModels: () -> Unit,
    onEditModel: (String) -> Unit,
) {
    val shown = draft.modelProfiles.filter { it.displayName.contains(query, ignoreCase = true) }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "已添加 ${draft.modelProfiles.size} 个模型",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onFetchModels, enabled = !draft.fetching) {
                    Text(if (draft.fetching) "获取中" else "获取模型", fontSize = 13.sp)
                }
            }
        }

        if (draft.modelProfiles.isEmpty()) {
            item {
                EmptyHint("还没有模型。点「获取模型」拉取列表，或手动添加。")
            }
        } else if (shown.isEmpty()) {
            item { EmptyHint("没有匹配「$query」的模型。") }
        }

        items(shown, key = { it.id }) { model ->
            ModelCard(
                model = model,
                isDefault = draft.selectedModel == model.name,
                onEdit = { onEditModel(model.name) },
                onSetDefault = { onUpdate { draft -> draft.copy(selectedModel = model.name) } },
                onDelete = {
                    onUpdate { draft ->
                        val rest = draft.modelProfiles.filterNot { it.id == model.id }
                        draft.copy(
                            modelProfiles = rest,
                            selectedModel = if (draft.selectedModel == model.name) {
                                rest.firstOrNull()?.name.orEmpty()
                            } else {
                                draft.selectedModel
                            },
                        )
                    }
                },
            )
        }

        if (draft.modelProfiles.isNotEmpty()) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQuery,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    singleLine = true,
                    shape = RoundedCornerShape(AppRadius.Medium),
                    placeholder = { Text("输入模型名称筛选", fontSize = 14.sp) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelCard(
    model: ModelProfile,
    isDefault: Boolean,
    onEdit: () -> Unit,
    onSetDefault: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(AppRadius.Medium),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(AppRadius.Medium))
            .clickable(onClick = onEdit),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(AppRadius.Small)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = model.displayName.take(1).uppercase(),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = model.displayName,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isDefault) {
                        Spacer(Modifier.width(6.dp))
                        Badge("默认")
                    }
                }
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    modelTags(model).forEach { (text, colors) ->
                        TagPill(text = text, background = colors.first, foreground = colors.second)
                    }
                }
            }
            Box {
                IconButton(onClick = { menu = true }) { QiIcon(QiIcon.More, size = 18.dp) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("编辑") }, onClick = { menu = false; onEdit() })
                    DropdownMenuItem(
                        text = { Text(if (isDefault) "已是默认" else "设为默认") },
                        enabled = !isDefault,
                        onClick = { menu = false; onSetDefault() },
                    )
                    DropdownMenuItem(
                        text = { Text("删除", color = MaterialTheme.colorScheme.error) },
                        onClick = { menu = false; onDelete() },
                    )
                }
            }
        }
    }
}

/** 卡片副标题：类型、模态、能力、上下文，逐个小胶囊展示。 */
private fun modelTags(model: ModelProfile): List<Pair<String, Pair<Color, Color>>> {
    val tags = mutableListOf<Pair<String, Pair<Color, Color>>>()
    tags += model.kind.label to (KindTagBg to KindTagFg)
    model.inputModalities.sortedBy { it.ordinal }.forEach { modality ->
        tags += modality.tagLabel to (ModalityTagBg to ModalityTagFg)
    }
    if (ModelCapability.TOOLS in model.capabilities) tags += "工具" to (ToolTagBg to ToolTagFg)
    if (ModelCapability.REASONING in model.capabilities) tags += "推理" to (ReasonTagBg to ReasonTagFg)
    model.contextWindow?.let { tags += contextLabel(it) to (NeutralTagBg to NeutralTagFg) }
    return tags
}

/** 模态在卡片上用小胶囊表示：文本用 T，图片用「图片」。 */
private val ModelModality.tagLabel: String
    get() = when (this) {
        ModelModality.TEXT -> "T"
        ModelModality.IMAGE -> "图片"
        ModelModality.VIDEO -> "视频"
    }

private val KindTagBg = Color(0xFFE3EDF7)
private val KindTagFg = Color(0xFF3B6EA5)
private val ModalityTagBg = Color(0xFFE4F0E4)
private val ModalityTagFg = Color(0xFF3E6B41)
private val ToolTagBg = Color(0xFFFBEBD8)
private val ToolTagFg = Color(0xFF8A5A2B)
private val ReasonTagBg = Color(0xFFE6E9F7)
private val ReasonTagFg = Color(0xFF44508C)
private val NeutralTagBg = Color(0xFFEDE8DA)
private val NeutralTagFg = Color(0xFF6F6A58)

@Composable
private fun TagPill(text: String, background: Color, foreground: Color) {
    Box(
        modifier = Modifier
            .background(background, RoundedCornerShape(AppRadius.Small))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(text, fontSize = 12.sp, color = foreground, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AvailableModelsSheet(
    draft: ProviderDraft,
    onUpdate: ((ProviderDraft) -> ProviderDraft) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val added = draft.modelProfiles.map { it.name }.toSet()
    val shown = draft.availableModels.filter { it.contains(query, ignoreCase = true) }

    ModalBottomSheet(onDismissRequest = onDismiss, scrimColor = ScrimNone) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .heightIn(max = 520.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("可用模型", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(
                    onClick = {
                        onUpdate { current ->
                            val existing = current.modelProfiles.map { it.name }.toSet()
                            val merged = current.modelProfiles + current.availableModels
                                .filterNot { it in existing }
                                .map { name -> current.availableModelDetails.firstOrNull { it.id == name }?.profile()
                                    ?: com.qiqi.agent.provider.inferModelMetadata(name).profile() }
                            current.copy(
                                modelProfiles = merged,
                                selectedModel = current.selectedModel.ifBlank { merged.firstOrNull()?.name.orEmpty() },
                            )
                        }
                    },
                ) { Text("全选（${draft.availableModels.count { it !in added }}）", fontSize = 13.sp) }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(AppRadius.Medium),
                placeholder = { Text("输入模型名称筛选", fontSize = 14.sp) },
            )
            Spacer(Modifier.height(8.dp))
            if (draft.availableModels.isEmpty()) {
                EmptyHint("还没有拉取到模型。先回到配置页点「获取模型」。")
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(shown, key = { it }) { name ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = name.take(1).uppercase(),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = name,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            if (name in added) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    QiIcon(QiIcon.Check, size = 14.dp, color = Color.White)
                                }
                            } else {
                                Surface(
                                    onClick = {
                                        onUpdate { current ->
                                            if (current.modelProfiles.any { it.name == name }) return@onUpdate current
                                            current.copy(
                                                modelProfiles = current.modelProfiles + (current.availableModelDetails.firstOrNull { it.id == name }?.profile()
                                                    ?: com.qiqi.agent.provider.inferModelMetadata(name).profile()),
                                                selectedModel = current.selectedModel.ifBlank { name },
                                            )
                                        }
                                    },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        QiIcon(QiIcon.Plus, size = 15.dp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

// ---------- 高级设置 ----------

@Composable
private fun AdvancedTab(
    draft: ProviderDraft,
    scrollState: ScrollState,
    onUpdate: ((ProviderDraft) -> ProviderDraft) -> Unit,
    onTest: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SettingCard {
            FieldLabel("接口协议")
            FlowChips(
                options = ProviderProtocol.entries.map { it.label },
                selected = setOf(ProviderProtocol.from(draft.protocolId).label),
                onToggle = { label ->
                    val protocol = ProviderProtocol.entries.first { it.label == label }
                    onUpdate { it.copy(protocolId = protocol.id) }
                },
            )
        }

        SettingCard {
            HeaderEditor(
                title = "自定义 Headers",
                headers = draft.headers,
                onChange = { headers -> onUpdate { it.copy(headers = headers) } },
            )
        }

        OutlinedAction("测试连接", onClick = onTest, modifier = Modifier.fillMaxWidth(), enabled = !draft.testing)
        draft.testMessage?.let { message ->
            Text(
                text = message,
                fontSize = 13.sp,
                color = if (draft.testOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun HeaderEditor(
    title: String,
    headers: Map<String, String>,
    onChange: (Map<String, String>) -> Unit,
) {
    var adding by remember { mutableStateOf(false) }
    var newKey by remember { mutableStateOf("") }
    var newValue by remember { mutableStateOf("") }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        Surface(
            onClick = { adding = true },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(30.dp),
        ) {
            Box(contentAlignment = Alignment.Center) { QiIcon(QiIcon.Plus, size = 15.dp) }
        }
    }

    if (headers.isEmpty()) {
        Text("还没有自定义请求头", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        headers.entries.forEach { entry ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = entry.key,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = entry.value,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { onChange(headers - entry.key) }) {
                    QiIcon(QiIcon.Close, size = 16.dp)
                }
            }
        }
    }

    if (adding) {
        AlertDialog(
            onDismissRequest = { adding = false }, title = { Text("添加请求头") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newKey,
                        onValueChange = { newKey = it },
                        label = { Text("名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = newValue,
                        onValueChange = { newValue = it },
                        label = { Text("值") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newKey.isNotBlank(),
                    onClick = {
                        onChange(headers + (newKey.trim() to newValue.trim()))
                        newKey = ""
                        newValue = ""
                        adding = false
                    },
                ) { Text("添加") }
            },
            dismissButton = {
                TextButton(onClick = { adding = false }) { Text("取消") }
            },
        )
    }
}

// ---------- 单模型编辑 ----------

private enum class ModelTab(val label: String) {
    BASIC("基本设置"),
    ADVANCED("高级设置"),
    TOOLS("内置工具"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelEditScreen(
    model: ModelProfile,
    extraBodyDraft: String,
    onExtraBodyDraft: (String) -> Unit,
    original: ModelProfile?,
    modelTab: Int,
    onModelTab: (Int) -> Unit,
    onChange: (ModelProfile) -> Unit,
    detecting: Boolean,
    detectMessage: String?,
    onDetect: () -> Unit,
    onCancel: () -> Unit,
    onConfirm: (ModelProfile) -> Unit,
) {
    ModelEditScreenContent(
        model = model,
        extraBodyDraft = extraBodyDraft,
        onExtraBodyDraft = onExtraBodyDraft,
        original = original,
        modelTab = modelTab,
        onModelTab = onModelTab,
        onChange = onChange,
        detecting = detecting,
        detectMessage = detectMessage,
        onDetect = onDetect,
        onCancel = onCancel,
        onConfirm = onConfirm,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelEditScreenContent(
    model: ModelProfile,
    extraBodyDraft: String,
    onExtraBodyDraft: (String) -> Unit,
    original: ModelProfile?,
    modelTab: Int,
    onModelTab: (Int) -> Unit,
    onChange: (ModelProfile) -> Unit,
    detecting: Boolean,
    detectMessage: String?,
    onDetect: () -> Unit,
    onCancel: () -> Unit,
    onConfirm: (ModelProfile) -> Unit,
) {
    val currentTab = ModelTab.entries.getOrElse(modelTab) { ModelTab.BASIC }
    var confirmExit by remember { mutableStateOf(false) }
    val basicScroll = screenScroll("ProviderEditScreen.kt:2")
    val advancedScroll = screenScroll("ProviderEditScreen.kt:3")
    val toolsScroll = screenScroll("ProviderEditScreen.kt:4")
    val scrollState = when (currentTab) {
        ModelTab.BASIC -> basicScroll
        ModelTab.ADVANCED -> advancedScroll
        ModelTab.TOOLS -> toolsScroll
    }
    val requestBack: () -> Unit = { if (model != original) confirmExit = true else onCancel() }
    BackHandler(onBack = requestBack)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "编辑模型",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = requestBack) { QiIcon(QiIcon.Back, size = 22.dp) }
                },
                actions = { TextButton(onClick = { onConfirm(model) }) { Text("保存") } },
            )
        }, bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = requestBack) { Text("返回") }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onConfirm(model) }, shape = RoundedCornerShape(AppRadius.Large), modifier = Modifier.height(44.dp),
                ) {
                    Text("保存", fontWeight = FontWeight.SemiBold)
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            TabStrip(ModelTab.entries.map { it.label }, currentTab.ordinal) { onModelTab(it) }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "优先读取接口信息，未知参数保留原值",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDetect, enabled = !detecting) {
                    Text(if (detecting) "识别中…" else "自动识别")
                }
            }
            detectMessage?.let {
                Text(
                    it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (currentTab) {
                    ModelTab.BASIC -> BasicModelForm(model, onChange)
                    ModelTab.ADVANCED -> AdvancedModelForm(model, extraBodyDraft, onExtraBodyDraft, onChange)
                    ModelTab.TOOLS -> SettingCard {
                        FieldLabel("内置工具")
                        Text(
                            text = "模型能不能调工具由「基本设置 → 能力 → 工具」决定；具体开哪几个工具在 Bot → 工具里按 Bot 开关。",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("模型设置尚未保存") },
            text = { Text("是否保存本次修改？") },
            confirmButton = {
                TextButton(onClick = { confirmExit = false; onConfirm(model) }) { Text("保存并返回") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { confirmExit = false; onCancel() }) { Text("放弃修改") }
                    TextButton(onClick = { confirmExit = false }) { Text("继续编辑") }
                }
            },
        )
    }
}

@Composable
private fun BasicModelForm(model: ModelProfile, onChange: (ModelProfile) -> Unit) {
    SettingCard {
        FieldLabel("模型 ID")
        OutlinedTextField(
            value = model.id, onValueChange = {}, readOnly = true, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(AppRadius.Medium),
        )
        Text(
            "接口实际请求的模型名，不可修改", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
        )
    }

    SettingCard {
        FieldLabel("模型名称")
        OutlinedTextField(
            value = model.name, onValueChange = { name -> onChange(model.copy(name = name)) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(AppRadius.Medium),
        )
    }

    SettingCard {
        FieldLabel("模型类型")
        FlowChips(
            options = ModelKind.entries.map { it.label }, selected = setOf(model.kind.label), onToggle = { label -> onChange(model.copy(kind = ModelKind.entries.first { it.label == label })) },
        )
    }

    SettingCard {
        FieldLabel("输入模态")
        FlowChips(
            options = ModelModality.entries.map { it.label }, selected = model.inputModalities.map { it.label }.toSet(), onToggle = { label ->
                onChange(model.copy(inputModalities = toggleModality(model.inputModalities, label)))
            },
        )
    }

    SettingCard {
        FieldLabel("输出模态")
        FlowChips(
            options = ModelModality.entries.map { it.label },
            selected = model.outputModalities.map { it.label }.toSet(),
            onToggle = { label ->
                onChange(model.copy(outputModalities = toggleModality(model.outputModalities, label)))
            },
        )
    }

    SettingCard {
        FieldLabel("能力")
        FlowChips(
            options = listOf(ModelCapability.TOOLS, ModelCapability.REASONING).map { it.label },
            selected = model.capabilities
                .filter { it == ModelCapability.TOOLS || it == ModelCapability.REASONING }
                .map { it.label }
                .toSet(),
            onToggle = { label ->
                val capability = listOf(ModelCapability.TOOLS, ModelCapability.REASONING)
                    .first { it.label == label }
                val next = if (capability in model.capabilities) {
                    model.capabilities - capability
                } else {
                    model.capabilities + capability
                }
                onChange(model.copy(capabilities = next))
            },
        )
    }

    SettingCard {
        FieldLabel("上下文长度")
        ContextLengthPicker(model.contextWindow) { window ->
            onChange(model.copy(contextWindow = window))
        }
    }
}

@Composable
private fun AdvancedModelForm(
    model: ModelProfile,
    extraBodyDraft: String,
    onExtraBodyDraft: (String) -> Unit,
    onChange: (ModelProfile) -> Unit,
) {
    SettingCard {
        FieldLabel("单次最大输出")
        OutlinedTextField(
            value = model.maxOutputTokens?.toString().orEmpty(),
            onValueChange = { raw ->
                onChange(model.copy(maxOutputTokens = raw.filter { it.isDigit() }.takeIf { it.isNotBlank() }?.toIntOrNull()))
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(AppRadius.Medium),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            placeholder = { Text("留空则由服务端决定", fontSize = 14.sp) },
        )
    }

    SettingCard {
        HeaderEditor(
            title = "自定义 Headers",
            headers = model.headers,
            onChange = { headers -> onChange(model.copy(headers = headers)) },
        )
    }

    SettingCard {
        FieldLabel("自定义请求体")
        ExtraBodyEditor(extraBodyDraft, onExtraBodyDraft)
    }
}

@Composable
private fun ExtraBodyEditor(body: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = body,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppRadius.Medium),
        minLines = 3,
        placeholder = { Text("每行一条，如 top_k=20", fontSize = 13.sp) },
        textStyle = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun ContextLengthPicker(current: Int?, onChange: (Int?) -> Unit) {
    val presets = listOf(131_072, 204_800, 1_048_576)
    var custom by remember(current) { mutableStateOf(current != null && current !in presets) }
    var customText by remember(current) {
        mutableStateOf(if (current != null && current !in presets) current.toString() else "")
    }

    FlowChips(
        options = presets.map { contextLabel(it) } + "自定义",
        selected = when {
            custom -> setOf("自定义")
            current in presets -> setOf(contextLabel(current!!))
            else -> emptySet()
        },
        onToggle = { label ->
            if (label == "自定义") {
                custom = true
                customText = ""
                onChange(null)
            } else {
                custom = false
                onChange(presets.first { contextLabel(it) == label })
            }
        },
    )

    if (custom) {
        OutlinedTextField(
            value = customText,
            onValueChange = { raw ->
                customText = raw.filter { it.isDigit() }
                onChange(customText.toIntOrNull())
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            singleLine = true,
            shape = RoundedCornerShape(AppRadius.Medium),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            placeholder = { Text("输入上下文 token 数", fontSize = 13.sp) },
        )
    }
}

internal fun contextLabel(tokens: Int): String = when {
    tokens >= 1_048_576 && tokens % 1_048_576 == 0 -> "${tokens / 1_048_576}M"
    tokens >= 1024 && tokens % 1024 == 0 -> "${tokens / 1024}K"
    else -> tokens.toString()
}

private fun toggleModality(
    current: Set<ModelModality>,
    label: String,
): Set<ModelModality> {
    val modality = ModelModality.entries.first { it.label == label }
    val next = if (modality in current) current - modality else current + modality
    return next.ifEmpty { setOf(ModelModality.TEXT) }
}

// ---------- 通用小件 ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowChips(
    options: List<String>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { label ->
            val active = label in selected
            Surface(
                onClick = { onToggle(label) },
                shape = RoundedCornerShape(AppRadius.Medium),
                color = if (active) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.secondaryContainer,
                contentColor = if (active) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (active) {
                        QiIcon(QiIcon.Check, size = 12.dp)
                    }
                    Text(label, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun SettingCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(AppRadius.Medium),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(AppRadius.Medium)),
    ) {
        Column(modifier = Modifier.padding(14.dp)) { content() }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(bottom = 6.dp),
    )
}

/** 一张卡片里的一个字段：小标题 + 控件，行与行之间用 [RowDivider] 隔开。 */
@Composable
private fun FieldBlock(label: String, content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        FieldLabel(label)
        content()
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 10.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun Badge(text: String) {
    Surface(
        shape = RoundedCornerShape(AppRadius.Small),
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun EmptyHint(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 16.dp),
    )
}

@Composable
private fun OutlinedAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(AppRadius.Medium),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun NameInputDialog(
    title: String,
    label: String,
    value: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember(value) { mutableStateOf(value) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontSize = 16.sp) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { onConfirm(text.trim()) }) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
