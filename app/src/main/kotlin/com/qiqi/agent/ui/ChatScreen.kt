package com.qiqi.agent.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.compose.ui.draw.blur
import dev.chrisbanes.haze.hazeSource
import android.content.Intent
import android.os.SystemClock
import com.qiqi.agent.ui.theme.AppElevation
import com.qiqi.agent.ui.theme.AppGlass
import com.qiqi.agent.ui.theme.AppRadius
import com.qiqi.agent.ui.theme.AssistantBubbleShape
import com.qiqi.agent.ui.theme.UserBubbleShape
import com.qiqi.agent.ui.theme.assistantBubbleColor
import com.qiqi.agent.ui.theme.userBubbleColor
import com.qiqi.agent.ui.theme.LocalAppearance
import com.qiqi.agent.ui.theme.ScrimNone
import com.qiqi.agent.ui.theme.cardBorderStroke
import com.qiqi.agent.ui.theme.controlSurface
import com.qiqi.agent.ui.theme.glassPane
import com.qiqi.agent.ui.theme.solidPanel
import com.qiqi.agent.ui.ProfileAvatar
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qiqi.agent.core.loop.ApprovalDecision
import com.qiqi.agent.data.PendingAttachment
import com.qiqi.agent.data.ConversationReferences
import com.qiqi.agent.data.Bot
import com.qiqi.agent.data.AppProfile
import com.qiqi.agent.skill.Skill
import kotlinx.coroutines.launch

@Composable
fun ChatApp(viewModel: ChatViewModel, pendingOAuth: Pair<String, String>? = null) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (state.voiceRecognitionActive) {
        VoiceRecognitionEffects(
            active = state.current == Screen.Chat,
            requestId = state.voiceRecognitionRequestId,
            useSystemRecognizer = state.voice.asrEngine == com.qiqi.agent.voice.SpeechEngine.SYSTEM,
            onPermissionGranted = viewModel::onVoicePermissionGranted,
            onPartial = viewModel::onVoiceRecognitionPartial,
            onResult = viewModel::onVoiceRecognitionResult,
            onError = viewModel::onVoiceRecognitionError,
            onSystemUnavailable = viewModel::onVoiceSystemUnavailable,
        )
    }
    VoiceRecordingEffect(
        active = state.voiceAsrRecording,
        onFinished = viewModel::onVoiceRecordingFinished,
        onError = viewModel::onVoiceRecordingError,
    )
    LaunchedEffect(state.current) {
        if (state.current != Screen.Chat && state.voiceRecognitionActive) {
            if (state.voiceCallActive) viewModel.stopVoiceCall() else viewModel.stopVoiceInput()
        }
    }

    // SaveableStateProvider 对同一 key 第二次进入会抛 IllegalArgumentException，改用外部 ScrollState 保住设置页位置。
    // 必须放在下面三个全屏浮层的 early return 之前：从供应商编辑页 pop 回来时这里不重建，位置才不丢。
    val settingsScroll = screenScroll("ChatScreen.kt:0")

    // 首次启动的账号页：优先级最高，跳过或登录后不再出现
    if (state.showWelcome) {
        WelcomeScreen(
            busy = state.cloudBusy,
            message = state.welcomeMessage,
            codeSent = state.codeSent,
            onSendCode = viewModel::sendCloudCode,
            onLogin = { email, password -> viewModel.welcomeAuth(false, email, password) },
            onRegister = { email, password, code ->
                viewModel.welcomeAuth(true, email, password, code)
            },
            onLinkQizhan = viewModel::welcomeLinkQizhan,
            onSkip = viewModel::skipWelcome,
        )
        return
    }

    // 供应商编辑是全屏浮层，优先级高于页面栈
    val modelDraft = state.modelDraft
    if (modelDraft != null) {
        ModelEditScreen(
            model = modelDraft,
            original = state.modelOriginal,
            extraBodyDraft = state.modelExtraBodyDraft,
            onExtraBodyDraft = viewModel::setModelExtraBodyDraft,
            modelTab = state.providerModelTab,
            onModelTab = viewModel::setProviderModelTab,
            onChange = viewModel::updateModelDraft,
            detecting = state.modelDetecting,
            detectMessage = state.modelDetectMessage,
            onDetect = viewModel::detectModelSettings,
            onCancel = viewModel::discardModelEdit,
            onConfirm = viewModel::confirmModelEdit,
        )
        return
    }

    val draft = state.draft
    if (draft != null) {
        ProviderEditScreen(
            draft = draft,
            onBack = viewModel::cancelEditProvider,
            onUpdate = viewModel::updateDraft,
            onFetchModels = viewModel::fetchModels,
            onTest = viewModel::testConnection,
            onSave = viewModel::saveProvider,
            onSaveAndBack = viewModel::saveProviderAndClose,
            hasChanges = draft.configuration() != state.providerBaseline,
            active = state.modelDraft == null,
            modelListIndex = state.providerModelListIndex,
            modelListOffset = state.providerModelListOffset,
            modelQuery = state.providerModelQuery,
            onModelListPosition = viewModel::setProviderModelListPosition,
            onModelQuery = viewModel::setProviderModelQuery,
            onEditModel = viewModel::editModel,
            onAddNewModel = viewModel::addNewModel,
            tab = state.providerEditTab,
            onTab = viewModel::setProviderEditTab,
        )
        return
    }

    // OAuth 回调：浏览器授权完成后，code 从 MainActivity 传进来
    pendingOAuth?.let { (code, state) ->
        LaunchedEffect(code) {
            viewModel.completeOAuth(code, state)
        }
    }

    val screen = state.current
    // 群聊编辑页是全屏浮层，优先级高于页面栈
    state.groupDraft?.let { draft ->
        GroupEditorScreen(
            draft = draft,
            bots = state.bots,
            onTitle = viewModel::setGroupTitle,
            onToggleMember = viewModel::toggleGroupMember,
            onMode = viewModel::setGroupMode,
            onSave = viewModel::saveGroupDraft,
            onDelete = { draft.groupId?.let(viewModel::deleteGroup) },
            onBack = viewModel::closeGroupDraft,
        )
        return
    }

    AnimatedContent(
        targetState = screen,
        transitionSpec = {
            (fadeIn(tween(160)) +
                slideInHorizontally(initialOffsetX = { it / 24 }, animationSpec = tween(220, easing = FastOutSlowInEasing)))
                .togetherWith(
                    fadeOut(tween(110)) +
                        slideOutHorizontally(targetOffsetX = { -it / 30 }, animationSpec = tween(160, easing = FastOutSlowInEasing)),
                ).using(null)
        },
        label = "pageTransition",
    ) { targetScreen ->
        PageContent(targetScreen, state, viewModel, settingsScroll)
    }

    // 身份编辑框放在页面之上：抽屉和设置页都从这里弹，不用各写一份
    if (state.profileEditing) {
        ProfileDialog(
            profile = state.profile,
            avatarError = state.profileAvatarError,
            onDismiss = viewModel::closeProfileEditor,
            onSave = viewModel::saveProfile,
            onPickAvatar = viewModel::pickProfileAvatar,
            onClearAvatar = viewModel::clearProfileAvatarImage,
        )
    }
}

@Composable
private fun PageContent(
    screen: Screen,
    state: ChatUiState,
    viewModel: ChatViewModel,
    settingsScroll: ScrollState,
) {
    when (screen) {
        Screen.Chat -> ChatScreen(viewModel, state)

        Screen.AccountCenter -> AccountCenterScreen(
            profile = state.profile,
            account = state.cloudAccount,
            cloudMeta = state.cloudMeta,
            cloudBusy = state.cloudBusy,
            cloudMessage = state.cloudMessage,
            providers = state.providers,
            qizhanQuota = state.qizhanQuota,
            qizhanUsedQuota = state.qizhanUsedQuota,
            qizhanMessage = state.qizhanMessage,
            onBack = viewModel::back,
            onEditProfile = viewModel::openProfileInfo,
            onCloudSync = viewModel::openCloudSync,
            onCloudPush = viewModel::cloudPush,
            onCloudPull = viewModel::cloudPull,
            onProviders = viewModel::openProviders,
            onRefreshQizhan = viewModel::syncQizhanProvider,
        )

        Screen.ProfileInfo -> ProfileInfoScreen(
            profile = state.profile,
            avatarError = state.profileAvatarError,
            onBack = viewModel::back,
            onSave = viewModel::saveProfile,
            onPickAvatar = viewModel::pickProfileAvatar,
        )

        Screen.Search -> SearchScreen(
            state = state,
            onQueryChange = viewModel::search,
            onOpen = { id -> viewModel.openSession(id); viewModel.closeSearch() },
            onBack = viewModel::closeSearch,
        )

        Screen.Settings -> SettingsScreen(
            state = state,
            scrollState = settingsScroll,
            onBack = viewModel::back,
            onProviders = viewModel::openProviders,
            onBots = viewModel::openBots,
            onGroups = viewModel::openGroups,
            onModelRoles = viewModel::openModelRoles,
            onMcp = viewModel::openMcp,
            onPhoneControl = viewModel::openPhoneControl,
            onBackgroundRun = viewModel::openBackgroundRun,
            onOverlay = viewModel::openOverlaySettings,
            onInstallSandbox = viewModel::installSandbox,
            onInstallNode = viewModel::installSandboxNode,
            onDiagnoseSandbox = viewModel::diagnoseSandbox,
            onTasks = viewModel::openTasks,
            onVoice = viewModel::openVoice,
            onSpeech = viewModel::openSpeech,
            onSkills = viewModel::openSkills,
            onSearchService = viewModel::openSearchService,
            onBrowser = viewModel::openBrowserSettings,
            onStats = viewModel::openStats,
            onEnv = viewModel::openEnv,
            onAppearance = viewModel::openAppearance,
            onGeneral = viewModel::openGeneral,
            onAbout = viewModel::openAbout,
            onIm = viewModel::openIm,
            onFavorites = viewModel::openFavorites,
            onMemoryEngine = viewModel::openMemoryEngine,
            onBackup = viewModel::openBackup,
            onCloudSync = viewModel::openCloudSync,
            onEditProfile = viewModel::openProfileEditor,
            onAccount = viewModel::openAccountCenter,
            onPetSettings = viewModel::openPetSettings,
        )

        Screen.Memory -> MemoryScreen(
            content = state.memoryContent,
            message = state.memoryMessage,
            onBack = viewModel::back,
            onSave = viewModel::saveMemory,
            onDelete = viewModel::deleteMemoryEntry,
            onRefresh = viewModel::refreshMemory,
        )

        Screen.Stats -> StatsScreen(
            stats = state.stats,
            onBack = viewModel::back,
        )

        Screen.Env -> EnvScreen(
            vars = state.envVars,
            newKey = state.envKeyDraft,
            onNewKey = { viewModel.setEnvDrafts(it, state.envValueDraft) },
            newValue = state.envValueDraft,
            onNewValue = { viewModel.setEnvDrafts(state.envKeyDraft, it) },
            onSave = viewModel::saveEnvVars,
            onBack = viewModel::back,
        )

        Screen.CloudSync -> CloudSyncScreen(
            account = state.cloudAccount,
            meta = state.cloudMeta,
            busy = state.cloudBusy,
            message = state.cloudMessage,
            email = state.cloudEmailDraft,
            password = state.cloudPasswordDraft,
            code = state.cloudCodeDraft,
            onDrafts = viewModel::setCloudDrafts,
            onSendCode = viewModel::sendCloudCode,
            onRegister = viewModel::cloudRegister,
            onLogin = viewModel::cloudLogin,
            onLogout = viewModel::cloudLogout,
            onPush = viewModel::cloudPush,
            onPull = viewModel::cloudPull,
            onBack = viewModel::back,
        )

        Screen.Backup -> BackupScreen(
            chatSelected = state.backupChat,
            filesSelected = state.backupFiles,
            running = state.backupRunning,
            message = state.backupMessage,
            tab = state.backupTab,
            onTab = viewModel::setBackupTab,
            onToggleChat = viewModel::setBackupChat,
            onToggleFiles = viewModel::setBackupFiles,
            onExport = viewModel::startBackupExport,
            onImport = viewModel::startBackupImport,
            onBack = viewModel::back,
        )

        Screen.MemoryGraph -> MemoryGraphScreen(
            graph = state.memoryGraph,
            selectedId = state.graphSelectedId,
            onSelect = viewModel::selectGraphNode,
            onExport = viewModel::exportMemoryMap,
            onBack = viewModel::back,
        )

        Screen.MemoryEngine -> MemoryEngineScreen(
            groups = state.engineGroups,
            query = state.engineQuery,
            onQuery = viewModel::setEngineQuery,
            addText = state.memoryAddText,
            onAddText = viewModel::setMemoryAddText,
            editText = state.memoryEditText,
            onEditText = viewModel::setMemoryEditText,
            onAdd = viewModel::addEngineMemory,
            onEdit = viewModel::editEngineMemory,
            onGraph = viewModel::openMemoryGraph,
            onForget = viewModel::forgetEngineMemory,
            onPin = viewModel::pinEngineMemory,
            onBack = viewModel::back,
        )

        Screen.Terminal -> TerminalScreen(
            lines = state.terminalLines,
            input = state.terminalInput,
            running = state.terminalRunning,
            sandboxReady = state.sandbox.ready,
            onInput = viewModel::setTerminalInput,
            onRun = viewModel::runTerminalCommand,
            onClear = viewModel::clearTerminal,
            onInstall = viewModel::installSandbox,
            onBack = viewModel::back,
        )

        Screen.Favorites -> FavoritesScreen(
            favorites = state.favorites,
            onCopy = viewModel::copyMessage,
            onRemove = viewModel::removeFavorite,
            onBack = viewModel::back,
        )

        Screen.About -> AboutScreen(
            info = viewModel.diagnosticInfo(),
            onCopyDiagnostic = viewModel::copyDiagnostic,
            onShareDiagnostic = viewModel::shareDiagnostic,
            onBack = viewModel::back,
        )

        Screen.Browser -> BrowserScreen(
            page = state.browserPage,
            clearing = state.browserClearing,
            clearResult = state.browserClearResult,
            onNavigate = viewModel::browserNavigate,
            onReload = viewModel::browserReload,
            onStop = viewModel::browserStop,
            // 先退网页历史，没有历史才离开面板
            onBack = {
                if (state.browserPage.canGoBack) viewModel.browserGoBack() else viewModel.back()
            },
            onClose = viewModel::back,
            onAttach = viewModel::attachBrowser,
            onDetach = viewModel::detachBrowser,
            onNewTab = viewModel::browserNewTab,
            onOpenTabs = viewModel::openBrowserTabs,
            onAddBookmark = viewModel::browserAddBookmark,
            onOpenBookmarks = viewModel::openBrowserBookmarks,
            onOpenHistory = viewModel::openBrowserHistory,
            onOpenSettings = viewModel::openBrowserSettings,
            draft = state.browserUrlDraft,
            onDraft = viewModel::setBrowserUrlDraft,
        )
        Screen.BrowserTabs -> BrowserTabsScreen(
            tabs = state.browserPage.tabs,
            activeId = state.browserPage.activeTabId,
            onSelect = viewModel::browserSelectTab,
            onClose = viewModel::browserCloseTab,
            onNew = viewModel::browserNewTab,
            onBack = viewModel::back,
        )

        Screen.BrowserBookmarks -> BrowserBookmarksScreen(
            bookmarks = state.bookmarks,
            onOpen = viewModel::browserOpenEntry,
            onDelete = viewModel::browserDeleteBookmark,
            onBack = viewModel::back,
        )

        Screen.BrowserHistory -> BrowserHistoryScreen(
            entries = state.history,
            onOpen = viewModel::browserOpenEntry,
            onDelete = viewModel::browserDeleteHistory,
            onClear = viewModel::browserClearHistory,
            onBack = viewModel::back,
        )

        Screen.BrowserSettings -> BrowserSettingsScreen(
            settings = state.browser,
            clearing = state.browserClearing,
            clearResult = state.browserClearResult,
            onChange = viewModel::updateBrowser,
            onClearSiteData = viewModel::clearBrowserSiteData,
            onBack = viewModel::back,
        )

        Screen.General -> GeneralScreen(
            settings = state.general,
            onChange = viewModel::updateGeneral,
            dreamRunning = state.dreamRunning,
            dreamMessage = state.dreamMessage,
            onDreamNow = viewModel::runDreamNow,
            onBack = viewModel::back,
            onPetSettings = viewModel::openPetSettings,
        )

        Screen.Pet -> PetSettingsScreen(
            bots = state.bots,
            settings = state.general,
            onGeneralChange = viewModel::updateGeneral,
            onPetToggle = viewModel::setBotPet,
            onPetFaceMode = viewModel::setBotPetFaceMode,
            onBack = viewModel::back,
        )

        Screen.BackgroundRun -> BackgroundRunScreen(
            status = state.background,
            onRefresh = viewModel::refreshCapabilities,
            onBack = viewModel::back,
        )

        Screen.PhoneControl -> {
            val bot = state.bots.firstOrNull { it.id == state.activeBotId }
            PhoneControlScreen(
                capabilities = state.capabilities,
                botLabel = state.activeBotLabel,
                botToolEnabled = bot?.toolEnabled(com.qiqi.agent.data.BotTools.DEVICE) ?: false,
                onOpenAccessibility = viewModel::openAccessibilitySettings,
                onOpenBotTools = {
                    viewModel.openBotTools(bot?.id ?: com.qiqi.agent.data.BotDefaults.ID)
                },
                onBack = viewModel::back,
            )
        }

        Screen.Appearance -> AppearanceScreen(
            settings = state.appearance,
            onChange = viewModel::updateAppearance,
            onBack = viewModel::back,
            onBackground = viewModel::openChatBackground,
        )

        Screen.Im -> {
            // 状态由前台服务写回磁盘，页面开着时定期重读，才能看到「已连接 / 重连中」
            LaunchedEffect(Unit) {
                while (true) {
                    viewModel.refreshIm()
                    kotlinx.coroutines.delay(2_000)
                }
            }
            ImScreen(
                state = state.im,
                cloudImOn = state.cloudImOn,
                cloudImBusy = state.cloudBusy,
                cloudImMessage = state.cloudImMessage,
                onEnableCloud = viewModel::enableCloudIm,
                onDisableCloud = viewModel::disableCloudIm,
                onOpen = viewModel::openImChannel,
                onBack = viewModel::back,
            )
        }

        is Screen.ImChannel -> {
            val channel = com.qiqi.agent.im.ImChannel.of(screen.channelId)
            if (channel == null) {
                LaunchedEffect(screen.channelId) { viewModel.back() }
            } else {
                LaunchedEffect(Unit) {
                    while (true) {
                        viewModel.refreshIm()
                        kotlinx.coroutines.delay(2_000)
                    }
                }
                ImChannelScreen(
                    channel = channel,
                    account = state.im.account(channel.id),
                    hasSecret = channel.id in state.imSecretChannels,
                    bots = state.bots,
                    token = state.imTokenDraft,
                    secret = state.imSecretDraft,
                    onDrafts = viewModel::setImDrafts,
                    onSave = viewModel::saveImAccount,
                    onDisconnect = { viewModel.disconnectImChannel(channel.id) },
                    onScan = {
                        if (channel == com.qiqi.agent.im.ImChannel.WECHAT) {
                            viewModel.startWeChatScan()
                        } else {
                            viewModel.startQqScan()
                        }
                    },
                    onBack = viewModel::back,
                )
            }
        }

        Screen.QqScan -> QqScanScreen(
            waiting = state.qqScanWaiting,
            message = state.qqScanMessage,
            onReopen = viewModel::reopenQqScan,
            onCancel = viewModel::cancelQqScan,
            onBack = viewModel::backFromQqScan,
        )

        Screen.WeChatScan -> WeChatScanScreen(
            qrContent = state.wechatQrContent,
            message = state.wechatScanMessage,
            scanning = state.wechatScanning,
            needCode = state.wechatNeedCode,
            codeInput = state.wechatCodeInput,
            onCodeChange = viewModel::updateWeChatCode,
            onSubmitCode = viewModel::submitWeChatCode,
            onRegenerate = viewModel::regenerateWeChatQr,
            onCancel = {
                viewModel.cancelWeChatScan()
                viewModel.back()
            },
            onBack = viewModel::backFromWeChatScan,
        )

        Screen.ChatBackground -> ChatBackgroundScreen(
            settings = state.appearance,
            onChange = viewModel::updateAppearance,
            onPickImage = viewModel::pickChatBackground,
            onClear = viewModel::clearChatBackground,
            onBack = viewModel::back,
        )

        Screen.SearchService -> SearchServiceScreen(
            config = state.search,
            message = if (state.searchTesting) "测试中…" else state.searchMessage,
            onSelect = viewModel::selectSearchProvider,
            onProviderField = viewModel::updateSearchProviderField,
            onAddCustom = { viewModel.addSearchProvider(com.qiqi.agent.browser.SearchProviderProfile.custom(state.search.providers.size + 1)) },
            onAddKeenable = { viewModel.addSearchProvider(com.qiqi.agent.browser.SearchProviderProfile.keenable()) },
            onAddTavily = { viewModel.addSearchProvider(com.qiqi.agent.browser.SearchProviderProfile.tavily()) },
            onAddSearxng = { viewModel.addSearchProvider(com.qiqi.agent.browser.SearchProviderProfile.searxng()) },
            onRemove = viewModel::removeSearchProvider,
            onChangeLimit = { count -> viewModel.updateSearch(state.search.copy(limit = count)) },
            onBack = viewModel::back,
            onTest = viewModel::testSearch,
        )

        Screen.Soul -> SoulScreen(
            soul = state.soul,
            distilling = state.soulDistilling,
            message = state.soulMessage,
            onBack = viewModel::back,
            onDistill = viewModel::distillSoul,
            onClear = viewModel::clearSoul,
        )

        Screen.AudioPlayer -> AudioPlayerScreen(
            onBack = viewModel::back,
            onToggle = {
                AudioPlayer.state.value.clip?.let { viewModel.toggleAudio(it) }
            },
            onSeek = viewModel::seekAudio,
        )

        Screen.Workspace -> WorkspaceScreen(
            entries = state.workspaceEntries,
            currentPath = state.workspacePath,
            exporting = state.workspaceExporting,
            exportMessage = state.workspaceMessage,
            onBack = viewModel::back,
            onOpen = viewModel::openWorkspaceEntry,
            onUp = viewModel::workspaceUp,
            onExport = viewModel::exportWorkspace,
        )

        Screen.FileViewer -> {
            val viewer = state.fileViewer
            if (viewer == null) {
                androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.back() }
            } else {
                FileViewerScreen(
                    viewer = viewer,
                    onSave = viewModel::saveFileViewerText,
                    onOpenExternal = { viewModel.openFileExternally(viewer.path) },
                    onOpenZipEntry = viewModel::openZipEntry,
                    onBack = viewModel::closeFileViewer,
                )
            }
        }

        Screen.ModelRoles -> ModelRolesScreen(
            roles = state.roles,
            providers = state.providers,
            onOpen = viewModel::openModelRolePicker,
            onBack = viewModel::back,
        )

        is Screen.ModelRolePicker -> ModelRolePickerScreen(
            role = screen.role,
            roles = state.roles,
            providers = state.providers,
            onSelect = viewModel::pickRoleModel,
            onBack = viewModel::back,
        )

        Screen.Groups -> GroupsScreen(
            groups = state.groups,
            bots = state.bots,
            onOpen = { id -> viewModel.switchToGroup(id) },
            onEdit = viewModel::editGroupDraft,
            onNew = viewModel::newGroupDraft,
            onBack = viewModel::back,
        )

        Screen.Bots -> BotsScreen(
            bots = state.bots,
            activeId = state.activeBotId,
            query = state.botQuery,
            onQueryChange = viewModel::setBotQuery,
            onOpen = { viewModel.openBotSettings(it) },
            onNew = { viewModel.openBotEditor(null) },
            onBack = viewModel::back,
        )

        is Screen.BotEditor -> {
            val draft = state.botDraft
            if (draft == null) {
                androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.back() }
            } else {
                BotEditorScreen(
                    draft = draft,
                    providers = state.providers,
                    active = draft.id == state.activeBotId,
                    avatarError = state.botAvatarError,
                    onBack = viewModel::closeBotEditor,
                    onSave = viewModel::saveBot,
                    onDelete = { viewModel.deleteBot(draft.id) },
                    onActivate = { viewModel.activateBot(draft.id) },
                    onName = viewModel::setBotName,
                    onIntro = viewModel::setBotIntro,
                    onAvatar = viewModel::setBotAvatar,
                    onPickImage = viewModel::pickBotAvatar,
                    onClearImage = viewModel::clearBotAvatarImage,
                    onPrompt = viewModel::setBotPrompt,
                    onModel = viewModel::setBotModel,
                    onTemperature = viewModel::setBotTemperature,
                    onTopP = viewModel::setBotTopP,
                    onInsertVariable = viewModel::insertBotVariable,
                    onResetPrompt = viewModel::resetBotPrompt,
                )
            }
        }

        is Screen.BotSettings -> {
            val bot = state.bots.firstOrNull { it.id == screen.botId }
            if (bot == null) {
                androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.back() }
            } else {
                BotSettingsScreen(
                    bot = bot,
                    mcpCount = state.mcpServers.count { it.enabled },
                    skillCount = state.skills.count { it.enabled },
                    onBack = viewModel::back,
                    onBasics = { viewModel.openBotEditor(bot.id) },
                    onLook = { viewModel.openBotLook(bot.id) },
                    onEvolve = { viewModel.openBotEvolve(bot.id) },
                    onEvolveToggle = { viewModel.setBotEvolveEnabled(bot.id, it) },
                    onMemory = { viewModel.openBotMemory(bot.id) },
                    onMemoryToggle = { viewModel.setBotMemoryEnabled(bot.id, it) },
                    onSoul = { viewModel.openBotSoul(bot.id) },
                    onVoice = { viewModel.openBotVoice(bot.id) },
                    onMainSession = { viewModel.openBotMainSession(bot.id) },
                    onLife = { viewModel.openBotLife(bot.id) },
                    onProactiveToggle = { viewModel.setBotLifeEnabled(bot.id, it) },
                    onYandereToggle = { viewModel.setBotYandere(bot.id, it) },
                    onPetToggle = { viewModel.setBotPet(bot.id, it) },
                    onTools = { viewModel.openBotTools(bot.id) },
                    onMcp = { viewModel.openBotMcp(bot.id) },
                    onSkills = { viewModel.openBotSkills(bot.id) },
                    onShare = { viewModel.shareBot(bot.id) },
                )
            }
        }

        is Screen.BotProfile -> {
            val bot = state.bots.firstOrNull { it.id == screen.botId }
            if (bot == null) {
                androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.back() }
            } else {
                BotProfileScreen(
                    bot = bot,
                    mood = state.faceMood,
                    pane = state.botProfilePane,
                    onPane = viewModel::setBotProfilePane,
                    tasks = state.tasks.filter { it.botId == bot.id },
                    soulUpdatedAt = botFileStamp(viewModel, bot.id, soul = true),
                    memoryUpdatedAt = botFileStamp(viewModel, bot.id, soul = false),
                    onClose = viewModel::back,
                    onShare = { viewModel.shareBot(bot.id) },
                    onRename = { viewModel.openBotRename(bot.id) },
                    onPickAvatar = { viewModel.pickBotAvatarFor(bot.id) },
                    onOpenLook = { viewModel.openBotLook(bot.id) },
                    onOpenTasks = { viewModel.openTasks() },
                    onEditSoul = { viewModel.openBotSoul(bot.id) },
                    onEditMemory = { viewModel.openBotMemory(bot.id) },
                    onManagePermissions = { viewModel.openBotSettings(bot.id) },
                )
            }
        }

        is Screen.BotLook -> {
            val bot = state.bots.firstOrNull { it.id == screen.botId }
            if (bot == null) {
                androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.back() }
            } else {
                BotLookScreen(
                    bot = bot,
                    prompt = state.botLookPrompt,
                    onPrompt = viewModel::setBotLookPrompt,
                    style = state.botLookStyle,
                    onStyle = viewModel::setBotLookStyle,
                    customStyle = state.botLookCustomStyle,
                    onCustomStyle = viewModel::setBotLookCustomStyle,
                    slots = state.faceSlots,
                    drawing = state.faceDrawing,
                    moodDone = state.faceMoodDone,
                    moodTotal = state.faceMoodTotal,
                    currentMood = state.faceMood,
                    modelOptions = FaceImageGen.imageModels(state.providers.profiles),
                    selectedModel = state.faceProviderId?.let { id ->
                        state.faceModel?.let { model ->
                            FaceImageGen.imageModels(state.providers.profiles)
                                .firstOrNull { it.providerId == id && it.model == model }
                        }
                    },
                    faceMessage = state.faceMessage,
                    ownClipExists = com.qiqi.agent.data.BotFiles.ownClip(
                        androidx.compose.ui.platform.LocalContext.current,
                        bot.id,
                    ).exists(),
                    clipMessage = state.faceClipMessage,
                    clipStage = state.faceClipStage,
                    motionBusy = state.faceMotionBusy,
                    motionProgress = state.faceMotionProgress,
                    videoModelLabel = state.roles.videoProviderId?.let { providerId ->
                        val name = state.providers.profiles.firstOrNull { it.id == providerId }?.name
                        state.roles.videoModel?.let { model -> listOfNotNull(name, model).joinToString(" · ") }
                    },
                    onDraw = { viewModel.drawFaceCandidates(bot.id) },
                    onAdopt = { index -> viewModel.adoptFaceCandidate(bot.id, index) },
                    onSelectModel = viewModel::selectFaceModel,
                    onManageProviders = viewModel::openProviders,
                    onDismissMessage = viewModel::dismissFaceMessage,
                    onPickVideo = { viewModel.pickFaceClip(bot.id, null) },
                    onPickStateVideo = { mood -> viewModel.pickFaceClip(bot.id, mood) },
                    onClearVideo = { viewModel.clearFaceClip(bot.id, null) },
                    onConfirmClip = viewModel::confirmFaceClip,
                    onDiscardClip = viewModel::discardFaceClip,
                    onExportGallery = { viewModel.exportFaceGallery(bot.id) },
                    onGenerateMotions = { viewModel.generateFaceMotions(bot.id) },
                    onCancelMotions = viewModel::cancelFaceMotions,
                    onSelectVideoModel = {
                        viewModel.openModelRolePicker(com.qiqi.agent.data.ModelRole.VIDEO)
                    },
                    onBack = viewModel::back,
                    onPickAvatar = { viewModel.pickBotAvatarFor(bot.id) },
                )
            }
        }

        is Screen.BotLife -> {
            val bot = state.bots.firstOrNull { it.id == screen.botId }
            if (bot == null) {
                androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.back() }
            } else {
                BotLifeScreen(
                    bot = bot,
                    onBack = viewModel::back,
                    onSendToggle = { viewModel.setBotProactiveSend(bot.id, it) },
                    onBackgroundToggle = { viewModel.setBotProactiveBackground(bot.id, it) },
                    onMinutes = { viewModel.setBotProactiveMinutes(bot.id, it) },
                    onPerDay = { viewModel.setBotProactivePerDay(bot.id, it) },
                    onAllDayToggle = { viewModel.setBotProactiveAllDay(bot.id, it) },
                    onTimeAwareToggle = { viewModel.setBotProactiveTimeAware(bot.id, it) },
                )
            }
        }

        is Screen.BotMainSession -> {
            val bot = state.bots.firstOrNull { it.id == screen.botId }
            if (bot == null) {
                androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.back() }
            } else {
                BotMainSessionScreen(
                    botName = bot.name,
                    sessions = viewModel.botSessionsOf(bot.id),
                    mainSessionId = bot.mainSessionId,
                    onPick = { sessionId -> viewModel.setMainSession(bot.id, sessionId) },
                    onBack = viewModel::back,
                )
            }
        }

        is Screen.BotEvolve -> {
            val bot = state.bots.firstOrNull { it.id == screen.botId }
            if (bot == null) {
                androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.back() }
            } else {
                BotEvolveScreen(
                    bot = bot,
                    running = state.botEvolving,
                    message = state.botEvolveMessage,
                    soul = state.botSoul,
                    memoryChars = state.botEvolveMemoryChars,
                    onBack = viewModel::back,
                    onToggle = { viewModel.setBotEvolveEnabled(bot.id, it) },
                    onEvery = { viewModel.setBotEvolveEvery(bot.id, it) },
                    onHours = { viewModel.setBotEvolveHours(bot.id, it) },
                    onRunNow = { viewModel.evolveBotNow(bot.id) },
                    onOpenSoul = { viewModel.openBotSoul(bot.id) },
                    onOpenMemory = { viewModel.openBotMemory(bot.id) },
                )
            }
        }

        is Screen.BotMemory -> {
            val bot = state.bots.firstOrNull { it.id == screen.botId }
            if (bot == null) {
                androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.back() }
            } else {
                var editingMemory by remember(bot.id) { mutableStateOf(false) }
                BotMemoryScreen(
                    botName = bot.name,
                    content = state.botMemoryContent,
                    onBack = viewModel::back,
                    onEdit = { editingMemory = true },
                )
                if (editingMemory) {
                    BotMemoryDialog(
                        initial = state.botMemoryContent,
                        onDismiss = { editingMemory = false },
                        onSave = {
                            viewModel.saveBotMemory(bot.id, it)
                            editingMemory = false
                        },
                    )
                }
            }
        }

        is Screen.BotSoul -> {
            val bot = state.bots.firstOrNull { it.id == screen.botId }
            if (bot == null) {
                androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.back() }
            } else {
                var editingSoul by remember(bot.id) { mutableStateOf(false) }
                BotSoulScreen(
                    soul = state.botSoul,
                    onBack = viewModel::back,
                    onEdit = { editingSoul = true },
                )
                if (editingSoul) {
                    BotSoulDialog(
                        initial = state.botSoul,
                        onDismiss = { editingSoul = false },
                        onSave = {
                            viewModel.saveBotSoul(bot.id, it)
                            editingSoul = false
                        },
                    )
                }
            }
        }

        is Screen.BotVoice -> {
            val bot = state.bots.firstOrNull { it.id == screen.botId }
            if (bot == null) {
                androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.back() }
            } else {
                BotVoiceScreen(
                    bot = bot,
                    cloudVoice = state.voice.engine != com.qiqi.agent.voice.VoiceEngine.SYSTEM,
                    onBack = viewModel::back,
                    onVoiceToggle = { viewModel.setBotVoiceEnabled(bot.id, it) },
                    onPickVoice = { viewModel.setBotVoice(bot.id, it) },
                )
            }
        }

        is Screen.BotTools -> {
            val bot = state.bots.firstOrNull { it.id == screen.botId }
            val context = androidx.compose.ui.platform.LocalContext.current
            if (bot == null) {
                androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.back() }
            } else {
                BotToolsScreen(
                    bot = bot,
                    deviceReady = state.canControlDevice,
                    calendarReady = state.capabilities.calendarReady,
                    screenTimeReady = state.capabilities.usageAccessReady,
                    onBack = viewModel::back,
                    onOpenUsageAccess = {
                        com.qiqi.agent.device.UsageAccess.openSettings(context)
                    },
                    onToggle = { key, on -> viewModel.setBotTool(bot.id, key, on) },
                )
            }
        }

        is Screen.BotMcp -> {
            val bot = state.bots.firstOrNull { it.id == screen.botId }
            if (bot == null) {
                androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.back() }
            } else {
                BotMcpScreen(
                    bot = bot,
                    mcpCount = state.mcpServers.count { it.enabled },
                    onBack = viewModel::back,
                    onToggle = { viewModel.setBotUseGlobalMcp(bot.id, it) },
                )
            }
        }

        is Screen.BotSkills -> {
            val bot = state.bots.firstOrNull { it.id == screen.botId }
            if (bot == null) {
                androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.back() }
            } else {
                BotSkillsScreen(
                    bot = bot,
                    skills = state.skills,
                    onBack = viewModel::back,
                    onToggle = { viewModel.setBotUseGlobalSkills(bot.id, it) },
                )
            }
        }

        Screen.Providers -> ProviderListScreen(
            state = state,
            onBack = viewModel::closeProviders,
            onAdd = { viewModel.startEditProvider() },
            onEdit = { viewModel.startEditProvider(it) },
            onToggle = viewModel::toggleProviderEnabled,
            onDelete = viewModel::deleteProvider,
            onSelectModel = viewModel::selectModel,
        )

        Screen.Mcp -> McpCatalogScreen(
            servers = state.mcpServers,
            status = state.mcpStatus,
            onBack = viewModel::closeMcp,
            onOpen = { entry -> viewModel.openMcpApp(entry.id) },
            onOpenServer = { id -> viewModel.openMcpApp(id) },
            onAdd = viewModel::addMcpServer,
            onRemove = viewModel::removeMcpServer,
        )

        is Screen.McpApp -> {
            val entry = com.qiqi.agent.mcp.McpCatalog.byId(screen.appId)
            if (entry == null) {
                androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.back() }
            } else {
                McpAppDetailScreen(
                    entry = entry,
                    server = state.mcpServers.firstOrNull { it.id == entry.id },
                    status = state.mcpStatus[entry.id],
                    busy = state.mcpBusy == entry.id,
                    message = state.mcpDetailMessage[entry.id],
                    onBack = viewModel::back,
                    onConnect = viewModel::connectMcpApp,
                    onSave = { entry, key -> viewModel.saveMcpAppKey(entry.id, key) },
                    onRemove = { viewModel.removeMcpServer(entry.id) },
                )
            }
        }

        Screen.Tasks -> TaskScreen(
            tasks = state.tasks,
            onBack = viewModel::back,
            onSave = viewModel::saveTask,
            onDelete = viewModel::deleteTask,
            onRunNow = viewModel::runTaskNow,
            currentSessionId = state.currentSessionId,
            onOpenBackground = viewModel::openBackgroundRun,
            onRestoreSchedule = viewModel::restoreTaskSchedules,
            draft = state.taskEditorDraft,
            onDraft = viewModel::setTaskEditorDraft,
        )

        Screen.Voice -> VoiceScreen(
            settings = state.voice,
            catalogBusy = state.voiceCatalogBusy,
            catalogMessage = state.voiceCatalogMessage,
            onChange = viewModel::mutateVoice,
            onProviderField = viewModel::updateVoiceProviderField,
            onAddProvider = viewModel::addVoiceProvider,
            onAddBreezeProvider = viewModel::addBreezeVoiceProvider,
            onOpenSpeech = viewModel::openSpeech,
            onRemoveProvider = viewModel::removeVoiceProvider,
            onRefreshModels = viewModel::refreshVoiceModels,
            onRefreshVoices = viewModel::refreshVoiceOptions,
            onBack = viewModel::back,
            onPreview = viewModel::previewVoice,
        )

        Screen.Speech -> SpeechScreen(
            settings = state.voice,
            catalogBusy = state.voiceCatalogBusy,
            catalogMessage = state.voiceCatalogMessage,
            onChange = viewModel::mutateVoice,
            onProviderField = viewModel::updateSpeechProviderField,
            onAddProvider = viewModel::addSpeechProvider,
            onAddTeleAiShortProvider = viewModel::addTeleAiShortSpeechProvider,
            onAddTeleAiXingProvider = viewModel::addTeleAiXingSpeechProvider,
            onAddXingPreviewProvider = viewModel::addXingAudioPreviewProvider,
            onRemoveProvider = viewModel::removeSpeechProvider,
            onRefreshModels = viewModel::refreshSpeechModels,
            onBack = viewModel::back,
        )

        Screen.Skills -> {
            val detail = state.skillDetail
            if (detail != null) {
                SkillDetailScreen(skill = detail, onBack = viewModel::closeSkillDetail)
            } else {
                SkillScreen(
                    skills = state.skills,
                    message = state.skillMessage,
                    busy = state.skillBusy,
                    pasteOpen = state.skillPasteOpen,
                    onPasteOpen = viewModel::setSkillPasteOpen,
                    pasteDraft = state.skillPasteDraft,
                    onPasteDraft = viewModel::setSkillPasteDraft,
                    githubOpen = state.skillGithubOpen,
                    onGithubOpen = viewModel::setSkillGithubOpen,
                    githubDraft = state.skillGithubDraft,
                    onGithubDraft = viewModel::setSkillGithubDraft,
                    onBack = viewModel::back,
                    onImportZip = viewModel::pickSkillFile,
                    onImportText = viewModel::installSkillText,
                    onImportGitHub = viewModel::importSkillFromGitHub,
                    onCheckUpdates = viewModel::checkSkillUpdates,
                    onExport = viewModel::exportSkills,
                    onToggle = viewModel::toggleSkill,
                    onUninstall = viewModel::uninstallSkill,
                    onOpen = viewModel::openSkillDetail,
                )
            }
        }
    }
}

@Composable
private fun ChatScreen(viewModel: ChatViewModel, state: ChatUiState) {
    // 桌宠：进入聊天页时按当前 Bot 的设置把悬浮球拉起来
    val petBot = state.bots.firstOrNull { it.id == state.activeBotId }
    androidx.compose.runtime.LaunchedEffect(petBot?.id, petBot?.petEnabled, state.general.desktopPet) {
        viewModel.syncPetService()
    }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    // 进聊天页先认下当前会话：滚动位置归属于它，否则会串到上一个会话
    LaunchedEffect(state.currentSessionId) {
        viewModel.adoptChatScrollSession(state.currentSessionId)
    }

    // Activity 退后台时输入框仍持有焦点，系统回前台会恢复 IME。退到后台先清掉焦点，
    // 这样重新打开七七时保持安静，用户点输入栏后才拉起键盘。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, focusManager, keyboard) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                focusManager.clearFocus(force = true)
                keyboard?.hide()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var modelSheetOpen by remember { mutableStateOf(false) }
    var goalOpen by remember { mutableStateOf(false) }
    var clearHistoryOpen by remember { mutableStateOf(false) }
    var goalText by remember { mutableStateOf("") }
    // 「+」菜单提在页面层：面板要和聊天内容共享 HazeState 才能做出背景模糊
    var composerMenuOpen by remember { mutableStateOf(false) }
    val hazeState = remember { dev.chrisbanes.haze.HazeState() }

    // 抽屉里没有任何输入框，打开时（含手势滑开）先把焦点与键盘收起。
    // 盯 targetValue 而不是 currentValue：等动画结束再收，键盘会先跟着滑一帧。
    LaunchedEffect(drawerState.targetValue) {
        if (drawerState.targetValue != DrawerValue.Closed) {
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }

    // 切换会话后自动收起抽屉
    fun closeDrawer() = scope.launch { drawerState.close() }

    /** 点空白处收起键盘：聊天区与空状态共用。 */
    fun dismissKeyboard() {
        focusManager.clearFocus()
        keyboard?.hide()
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.background,
                drawerShape = RoundedCornerShape(topEnd = AppRadius.Large, bottomEnd = AppRadius.Large),
            ) {
                SessionDrawer(
                    state = state,
                    onOpen = { id -> viewModel.openSession(id); closeDrawer() },
                    onNew = { viewModel.newSession(); closeDrawer() },
                    onDelete = viewModel::deleteSession,
                    onPin = viewModel::togglePinSession,
                    onRename = viewModel::renameSession,
                    onSearch = { viewModel.openSearch(); closeDrawer() },
                    onSettings = { viewModel.openSettings(); closeDrawer() },
                    onSchedule = { viewModel.openTasks(); closeDrawer() },
                    onWorkspace = { viewModel.openWorkspace(); closeDrawer() },
                    onEditProfile = viewModel::openProfileEditor,
                    onPickAvatar = viewModel::pickProfileAvatar,
                )
            }
        },
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .imePadding(),
    ) {
        // 顶栏与输入栏是浮层，消息要从它们下方穿过去，玻璃才有东西可模糊。
        // 两个高度靠测量得到，再用作列表的上下内边距，避免内容被遮住。
        val density = androidx.compose.ui.platform.LocalDensity.current
        var topBarHeight by remember { androidx.compose.runtime.mutableStateOf(0.dp) }
        var bottomHeight by remember { androidx.compose.runtime.mutableStateOf(0.dp) }

        Box(modifier = Modifier.fillMaxSize().hazeSource(hazeState)) {
            ChatBackground(state.appearance)

            if (state.restoringSession && state.messages.isEmpty()) {
                // 同步恢复失败（首次启动、旧会话被删）时短暂等协程补上，
                // 这里不画空状态，也不画欢迎页，避免闪一下。
                Box(Modifier.fillMaxSize())
            } else if (state.messages.isEmpty()) {
                EmptyState(
                    needsSetup = state.needsSetup,
                    onSetup = viewModel::openProviders,
                    appName = state.appName,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = topBarHeight, bottom = bottomHeight)
                        .pointerInput(Unit) { detectTapGestures(onTap = { dismissKeyboard() }) },
                )
            } else {
                MessageList(
                    messages = state.messages,
                    activeBot = state.activeBot,
                    bots = state.bots,
                    isGroup = state.isGroupChat,
                    profile = state.profile,
                    contextUsage = state.contextUsage,
                    onUsage = viewModel::openUsage,
                    onLongPressUser = viewModel::openUserMessageMenu,
                    selectingTextId = state.selectingTextId,
                    speakingMessageId = state.speakingMessageId,
                    menuMessageId = state.menuMessageId,
                    onSpeak = viewModel::toggleSpeak,
                    onCopy = viewModel::copyMessage,
                    onDelete = viewModel::deleteMessage,
                    onQuoteBubble = viewModel::quoteBubble,
                    onRegenerate = viewModel::regenerate,
                    onShare = viewModel::shareMessage,
                    onMenu = viewModel::openMessageMenu,
                    onOpenAudio = { clip -> viewModel.openAudioPlayer(clip) },
                    onToggleAudio = { clip -> viewModel.toggleAudio(clip) },
                    onSeekAudio = viewModel::seekAudio,
                    voiceTranscript = viewModel::voiceTranscript,
                    onOpenFile = viewModel::openFileViewer,
                    running = state.isRunning,
                    highlightId = state.highlightMessageId,
                    onHighlightShown = viewModel::clearHighlight,
                    sessionId = state.currentSessionId,
                    initialIndex = state.chatScrollIndex,
                    initialOffset = state.chatScrollOffset,
                    initialIndexSessionId = state.chatScrollSessionId,
                    onSaveScroll = { index, offset ->
                        viewModel.saveChatScroll(state.currentSessionId, index, offset)
                    },
                    collapsedTurns = state.collapsedTurns,
                    onToggleTurn = viewModel::toggleTurnCollapsed,
                    topInset = topBarHeight,
                    bottomInset = bottomHeight,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) { detectTapGestures(onTap = { dismissKeyboard() }) },
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .onSizeChanged { topBarHeight = with(density) { it.height.toDp() } },
        ) {
            Column {
                ChatTopBar(
                    state = state,
                    hazeState = hazeState,
                    onMenu = {
                        dismissKeyboard()
                        scope.launch { drawerState.open() }
                    },
                    // 顶栏胶囊：Bot 和群聊都在这个面板里切
                    onBot = viewModel::openBotSwitcher,
                    onProfile = viewModel::openActiveBotProfile,
                    onMore = viewModel::openSessionMenu,
                )
                if (state.tempChat) TempChatHint()
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { bottomHeight = with(density) { it.height.toDp() } },
        ) {
            if (state.selectingTextId != null) {
                SelectionModeBar(onDone = viewModel::stopTextSelection)
            }
            state.error?.let { ErrorBar(it, onDismiss = viewModel::dismissError) }

            state.contextGuard?.let { guard ->
                ContextGuardBar(
                    info = guard,
                    compressing = state.compressing,
                    onCompress = viewModel::compressThenSend,
                    onSendAnyway = viewModel::forceSendAnyway,
                    onDismiss = viewModel::dismissContextGuard,
                )
            }

            state.toast?.let { ToastBar(it, onDismiss = viewModel::dismissToast) }

            if (state.voiceRecognitionActive || state.voiceCallActive || state.voiceCallError != null || state.voiceInputMessage != null) {
                VoiceStatusBar(
                    active = state.voiceCallActive,
                    listening = state.voiceRecognitionActive,
                    phase = state.voiceCallPhase,
                    partial = state.voiceRecognitionPartial,
                    message = state.voiceInputMessage,
                    error = state.voiceCallError,
                    recording = state.voiceAsrRecording,
                    uploading = state.voiceAsrBusy,
                    onRetry = viewModel::retryVoiceCall,
                    onStop = viewModel::stopVoiceCall,
                    onDismiss = viewModel::stopVoiceInput,
                    onFinishSpeaking = viewModel::stopVoiceRecordingAndSubmit,
                )
            }

            OverlayBar(
                needsOverlay = state.capabilities.canControlScreen && !state.canFloat,
                onOverlay = viewModel::openOverlaySettings,
            )

            Composer(
                state = state,
                hazeState = hazeState,
                onMenuOpenChange = { composerMenuOpen = it },
                onChange = viewModel::updateInput,
                onSend = viewModel::send,
                onVoiceInput = viewModel::startVoiceInput,
                onRemoveAttachment = viewModel::removeAttachment,
                onClearQuote = viewModel::clearQuote,
                onPickConversation = viewModel::pickQuoteConversation,
                onDismissConversations = viewModel::closeQuotePicker,
                onRemoveConversation = viewModel::removeConversationRef,
                onClearPlan = viewModel::togglePlanMode,
                onEditGoal = {
                    goalText = state.goal.orEmpty()
                    goalOpen = true
                },
                onClearGoal = viewModel::clearGoal,
                onContext = viewModel::tapContextRing,
            )
        }

        // 菜单覆盖层要压在 Column 上面，所以跟在 Column 外面
        ComposerMenuOverlay(
            hazeState = hazeState,
            expanded = composerMenuOpen,
            apps = state.mcpServers.filter { it.enabled },
            skills = state.skills.filter { it.enabled },
            onPick = { action ->
                composerMenuOpen = false
                when (action) {
                    ComposerAction.CAMERA -> viewModel.takePhoto()
                    ComposerAction.PHOTO -> viewModel.pickPhoto()
                    ComposerAction.FILE -> viewModel.pickFile()
                    ComposerAction.QUOTE -> viewModel.beginConversationMention()
                    ComposerAction.VOICE_CALL -> viewModel.startVoiceCall()
                    // 技能与应用都是二级面板，不会走到这里
                    ComposerAction.SKILLS -> Unit
                    ComposerAction.APPS -> Unit
                }
            },
            onApp = { app ->
                composerMenuOpen = false
                viewModel.useApp(app)
            },
            onSkill = { skill ->
                composerMenuOpen = false
                viewModel.useSkill(skill)
            },
            onDismiss = { composerMenuOpen = false },
        )

        if (state.mainSessionDeleteBlocked) {
            AlertDialog(
                onDismissRequest = viewModel::dismissMainSessionDeleteBlocked,
                containerColor = MaterialTheme.colorScheme.surface,
                title = { Text("主对话不能删除") },
                text = {
                    Text("这是当前 Bot 的主对话。请先在 Bot 设置里把主对话换成另一个会话，再删除这个。")
                },
                confirmButton = {
                    TextButton(onClick = viewModel::dismissMainSessionDeleteBlocked) { Text("知道了") }
                },
            )
        }

        if (clearHistoryOpen) {
            AlertDialog(
                onDismissRequest = { clearHistoryOpen = false },
                containerColor = MaterialTheme.colorScheme.surface,
                title = { Text("清空聊天记录") },
                text = {
                    Text("将永久删除这个对话的全部聊天记录和附件，且无法恢复。助手的人设与长期记忆会保留。")
                },
                confirmButton = {
                    TextButton(onClick = {
                        clearHistoryOpen = false
                        viewModel.clearCurrentHistory()
                    }) { Text("清空", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { clearHistoryOpen = false }) { Text("取消") }
                },
            )
        }

        if (goalOpen) {
            GoalDialog(
                initial = goalText,
                onConfirm = { text ->
                    viewModel.setGoal(text)
                    goalOpen = false
                },
                onDismiss = { goalOpen = false },
            )
        }

        if (modelSheetOpen) {
            ModelPickerSheet(
                profiles = state.providers.profiles,
                selectedProviderId = state.providers.selection.providerId,
                selectedModel = state.providers.selection.model,
                onSelect = { providerId, model ->
                    viewModel.selectModel(providerId, model)
                    modelSheetOpen = false
                },
                onDismiss = { modelSheetOpen = false },
                accepts = com.qiqi.agent.data.ModelRole.FAST::accepts,
            )
        }

        if (state.botSwitcherOpen) {
            BotSwitcherSheet(
                bots = state.bots,
                groups = state.groups,
                activeBotId = state.activeBotId,
                activeGroupId = state.activeGroupId,
                unreadBotIds = state.sessions
                    .filter { it.unread }
                    .mapNotNull { it.botId }
                    .toSet(),
                unreadGroupIds = state.sessions
                    .filter { it.unread }
                    .mapNotNull { it.groupId }
                    .toSet(),
                onPick = viewModel::switchBot,
                onPickGroup = viewModel::switchToGroup,
                onNew = {
                    viewModel.closeBotSwitcher()
                    viewModel.openBotEditor(null)
                },
                onDismiss = viewModel::closeBotSwitcher,
            )
        }

        if (state.findOpen) {
            FindSheet(
                query = state.findQuery,
                matches = viewModel.findMatches(),
                onQuery = viewModel::setFindQuery,
                onJump = viewModel::jumpToMessage,
                onDismiss = viewModel::closeFind,
            )
        }

        if (state.sessionMenuOpen) {
            SessionMenu(
                hazeState = hazeState,
                onDismiss = viewModel::closeSessionMenu,
                onFind = viewModel::openFind,
                onPickModel = { viewModel.closeSessionMenu(); modelSheetOpen = true },
                onBrowser = viewModel::openBrowser,
                onTerminal = viewModel::openTerminal,
                onProcesses = viewModel::openProcessList,
                canClearHistory = state.currentSessionId != null && !state.isGroupChat,
                onClearHistory = {
                    viewModel.closeSessionMenu()
                    clearHistoryOpen = true
                },
            )
        }

        state.contextUsage?.takeIf { state.contextSheetOpen }?.let { usage ->
            ContextSheet(
                usage = usage,
                compressing = state.compressing,
                summaryUpTo = state.summaryUpTo,
                onCompress = viewModel::compressContext,
                onDismiss = viewModel::closeContextSheet,
                hazeState = hazeState,
                bottomInset = bottomHeight,
            )
        }

        // 消息菜单画在整页顶层，而不是挂在消息行里。
        // 挂在行里时它会被 LazyColumn 的裁剪和重组一起带着，
        // 列表一动就把下面那排按钮盖住或挤掉。
        val menuMessage = state.menuMessageId?.let { id -> state.messages.firstOrNull { it.id == id } }
        if (menuMessage != null) {
            MessageActionSheet(
                canRegenerate = menuMessage.id == state.messages.lastOrNull { it.role == UiMessage.Role.ASSISTANT }?.id,
                onSelectText = { viewModel.startTextSelection(menuMessage.id) },
                onSpeak = { viewModel.toggleSpeak(menuMessage.id) },
                onRegenerate = viewModel::regenerate,
                onShare = { viewModel.shareMessage(menuMessage.text) },
                onDelete = { viewModel.deleteMessage(menuMessage.id) },
                onDismiss = viewModel::closeMessageMenu,
            )
        }

        // 用量面板同样画在顶层，避免被列表裁剪
        val usageMessage = state.usageMessageId?.let { id -> state.messages.firstOrNull { it.id == id } }
        if (usageMessage != null) {
            UsageSheet(
                message = usageMessage,
                contextUsage = state.contextUsage,
                onDismiss = viewModel::closeUsage,
            )
        }

        // 长按用户消息的菜单
        val userMenuMessage = state.userMenuMessageId?.let { id -> state.messages.firstOrNull { it.id == id } }
        if (userMenuMessage != null) {
            UserMessageSheet(
                canResend = !state.isRunning,
                onResend = { viewModel.resendMessage(userMenuMessage.id) },
                onEdit = { viewModel.editMessageInNewConversation(userMenuMessage.id) },
                onCopy = { viewModel.closeUserMessageMenu(); viewModel.copyMessage(userMenuMessage.text) },
                onSelectText = { viewModel.startTextSelection(userMenuMessage.id) },
                onShare = { viewModel.closeUserMessageMenu(); viewModel.shareMessage(userMenuMessage.text) },
                onFavorite = { viewModel.favoriteMessage(userMenuMessage.id) },
                onBranch = { viewModel.branchMessage(userMenuMessage.id) },
                onDelete = { viewModel.deleteMessage(userMenuMessage.id) },
                onDismiss = viewModel::closeUserMessageMenu,
            )
        }
    }

    }

    state.pendingApproval?.let { approval ->
        ApprovalDialog(approval = approval, onDecision = viewModel::resolveApproval)
    }

    state.pendingHandOver?.let { handOver ->
        HandOverCard(handOver = handOver, onComplete = viewModel::completeHandOver, onCancel = viewModel::cancelHandOver)
    }
}

@Composable
private fun SelectionModeBar(onDone: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Medium),
        border = cardBorderStroke(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "长按并拖动选择文字",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                "完成",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable(onClick = onDone).padding(start = 12.dp, top = 2.dp, bottom = 2.dp),
            )
        }
    }
}

/** 顶栏：左侧菜单、中间当前 Bot 胶囊（点开切换）、右侧更多。 */
@Composable
private fun ChatTopBar(
    state: ChatUiState,
    hazeState: dev.chrisbanes.haze.HazeState,
    onMenu: () -> Unit,
    onBot: () -> Unit,
    onProfile: () -> Unit,
    onMore: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(48.dp)
                .controlSurface(corner = 24.dp, hazeState = hazeState)
                .rowPress(onMenu),
            contentAlignment = Alignment.Center,
        ) {
            QiIcon(QiIcon.Menu, size = 19.dp, color = MaterialTheme.colorScheme.onSurface)
        }

        Spacer(Modifier.weight(1f))

        // 中间：上面头像（点头像进详情），下面名字胶囊（点名字切 Bot）
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val bot = state.activeBot
            // 有动作时（干活、等待、刚完成）形象放大一档，情绪通过体型也看得见
            val busyFace = state.faceMood == FaceMood.WORKING ||
                state.faceMood == FaceMood.WAITING || state.faceMood == FaceMood.HAPPY
            val faceBox = if (busyFace) 76.dp else 64.dp
            val faceSize = if (busyFace) 70.dp else 58.dp
            Box(
                modifier = Modifier
                    .size(faceBox)
                    .controlSurface(corner = 32.dp, hazeState = hazeState)
                    .rowPress(onProfile),
                contentAlignment = Alignment.Center,
            ) {
                if (state.isGroupChat) {
                    val members = state.groupMembers
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        members.take(2).forEach { member -> BotAvatar(member, 22.dp) }
                    }
                } else if (bot != null) {
                    // 头像会跟着当前状态动：干活中点头、等你回复歪头、搞定弹一下
                    BotFace(bot = bot, mood = state.faceMood, size = faceSize)
                } else {
                    DefaultBotAvatar()
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .widthIn(max = 180.dp)
                    .controlSurface(corner = 12.dp, hazeState = hazeState)
                    .clickable(onClick = onBot)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = state.chatTitle,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.weight(1f))

        Box(
            modifier = Modifier
                .size(48.dp)
                .controlSurface(corner = 24.dp, hazeState = hazeState)
                .rowPress(onMore),
            contentAlignment = Alignment.Center,
        ) {
            QiIcon(QiIcon.More, size = 19.dp, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** 临时对话开着时的提示条。 */
@Composable
private fun TempChatHint() {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Medium),
        border = cardBorderStroke(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
    ) {
        Text(
            text = "临时对话：这次对话只保存在当前页面，退出后不会进入历史记录",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}

/** 未选 Bot 时的占位头像。用渐变圆点代替图片，不额外打包资源。 */
@Composable
private fun DefaultBotAvatar(size: androidx.compose.ui.unit.Dp = 30.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(Color(0xFF7192FF), Color(0xFF3159D9)),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        QiIcon(QiIcon.Sparkle, size = size * 0.48f, color = Color.White, stroke = 1.8.dp)
    }
}

/** 顶栏胶囊点开的 Bot 切换面板。 */
/** 会话内查找：只搜当前会话，点一条就滚过去。 */
@Composable
private fun FindSheet(
    query: String,
    matches: List<UiMessage>,
    onQuery: (String) -> Unit,
    onJump: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimNone)
            .clickable(onClick = onDismiss),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(AppRadius.Large),
            border = cardBorderStroke(),
            shadowElevation = AppElevation.Popup,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp, start = 16.dp, end = 16.dp)
                .fillMaxWidth()
                .clickable(enabled = false) {},
        ) {
            Column(modifier = Modifier.padding(vertical = 10.dp)) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QiIcon(QiIcon.Search, size = 18.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(10.dp))
                    BasicTextField(
                        value = query,
                        onValueChange = onQuery,
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(
                            MaterialTheme.colorScheme.onSurface,
                        ),
                        decorationBox = { inner ->
                            if (query.isEmpty()) {
                                Text(
                                    "在本会话里查找",
                                    fontSize = 15.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            inner()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                if (query.isNotBlank()) {
                    Text(
                        if (matches.isEmpty()) "没有命中" else "${matches.size} 条命中",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, top = 6.dp, bottom = 2.dp),
                    )
                }

                matches.take(8).forEach { message ->
                    val who = when (message.role) {
                        UiMessage.Role.USER -> "我"
                        UiMessage.Role.ASSISTANT -> "回复"
                        else -> message.toolName ?: "工具"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onJump(message.id) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            who,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.width(40.dp),
                        )
                        Text(
                            message.text.replace("\n", " ").take(40),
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
private fun BotSwitcherSheet(
    bots: List<com.qiqi.agent.data.Bot>,
    groups: List<com.qiqi.agent.data.Group>,
    activeBotId: String?,
    activeGroupId: String?,
    unreadBotIds: Set<String>,
    unreadGroupIds: Set<String>,
    onPick: (String) -> Unit,
    onPickGroup: (String) -> Unit,
    onNew: () -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimNone)
            .clickable(onClick = onDismiss),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(AppRadius.Large),
            border = cardBorderStroke(),
            shadowElevation = AppElevation.Popup,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(top = 64.dp, end = 20.dp)
                .fillMaxWidth(),
        ) {
            if (bots.isEmpty() && groups.isEmpty()) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text("还没有 Bot", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "新建一个 Bot，给它头像、签名和一套人格。",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    BlackPill("新建 Bot", onNew)
                }
            } else {
                Column(
                    modifier = Modifier
                        .verticalScroll(screenScroll("ChatScreen.kt:1"))
                        .padding(vertical = 8.dp),
                ) {
                    bots.forEach { bot ->
                        BotSwitcherRow(
                            bot = bot,
                            unread = bot.id in unreadBotIds,
                            active = activeGroupId == null && bot.id == activeBotId,
                        ) { onPick(bot.id) }
                    }
                    if (groups.isNotEmpty()) {
                        Text(
                            "群聊",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 18.dp, top = 10.dp, bottom = 4.dp),
                        )
                        groups.forEach { group ->
                            GroupSwitcherRow(
                                group = group,
                                members = group.memberIds.mapNotNull { id ->
                                    bots.firstOrNull { it.id == id }
                                },
                                unread = group.id in unreadGroupIds,
                                active = group.id == activeGroupId,
                            ) { onPickGroup(group.id) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BotSwitcherRow(
    bot: com.qiqi.agent.data.Bot,
    unread: Boolean,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BotAvatar(bot, 44.dp)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = bot.name.ifBlank { "未命名" },
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = bot.signature,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (unread) {
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface),
            )
        }
    }
}

@Composable
private fun GroupSwitcherRow(
    group: com.qiqi.agent.data.Group,
    members: List<com.qiqi.agent.data.Bot>,
    unread: Boolean,
    active: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(
                if (active) MaterialTheme.colorScheme.secondaryContainer
                else androidx.compose.ui.graphics.Color.Transparent,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 群头像：把成员叠起来，不另做图标
        Box(modifier = Modifier.size(44.dp)) {
            when {
                members.size >= 2 -> {
                    BotAvatar(members[0], 30.dp)
                    Box(modifier = Modifier.align(Alignment.BottomEnd)) {
                        BotAvatar(members[1], 24.dp)
                    }
                }
                members.size == 1 -> BotAvatar(members[0], 40.dp)
                else -> Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("群", fontSize = 15.sp)
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = group.name.ifBlank { "群聊" },
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = group.mode.label + " · " + group.memberIds.size + " 位成员",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (unread) {
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface),
            )
        }
    }
}

@Composable
private fun CircleButton(
    onClick: () -> Unit,
    tonal: Boolean = false,
    size: androidx.compose.ui.unit.Dp = 44.dp,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(size)
            .then(
                if (tonal) Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                else Modifier.controlSurface(corner = size / 2, alpha = 0.72f, elevation = 6.dp)
            )
            .rowPress(onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun PlanModeButton(
    active: Boolean,
    onClick: () -> Unit,
    /** 放在实心输入面板内部时传 true：不画自己的底，只画激活态的深底。 */
    insidePanel: Boolean = false,
) {
    // 开启时整颗反色（深底白字），关闭时只留字，状态一眼可辨
    val fill = if (active) MaterialTheme.colorScheme.onSurface else Color.Transparent
    val ink = if (active) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .height(36.dp)
            .width(64.dp)
            .then(
                when {
                    active -> Modifier.clip(CircleShape).background(fill)
                    insidePanel -> Modifier
                    else -> Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surface)
                }
            )
            .rowPress(onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        QiIcon(QiIcon.List, size = 16.dp, color = ink)
        Text("计划", fontSize = 12.sp, fontWeight = if (active) FontWeight.Medium else FontWeight.Normal, color = ink)
    }
}

@Composable
private fun SessionMenu(
    hazeState: dev.chrisbanes.haze.HazeState,
    onDismiss: () -> Unit,
    onFind: () -> Unit,
    onPickModel: () -> Unit,
    onBrowser: () -> Unit,
    onTerminal: () -> Unit,
    onProcesses: () -> Unit,
    canClearHistory: Boolean,
    onClearHistory: () -> Unit,
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val items = remember(canClearHistory) {
        buildList {
            add(Triple(QiIcon.Search, "在聊天中查找", false))
            add(Triple(QiIcon.Sparkle, "切换模型", false))
            add(Triple(QiIcon.Browser, "打开浏览器", false))
            add(Triple(QiIcon.Terminal, "打开终端", false))
            add(Triple(QiIcon.List, "后台进程", false))
            if (canClearHistory) add(Triple(QiIcon.Trash, "清空聊天记录", true))
        }
    }
    val rowHeight = 48.dp
    val rowHeightPx = with(density) { rowHeight.toPx() }
    var dragIndex by remember { mutableIntStateOf(-1) }
    var dragStart by remember { mutableStateOf(Offset.Zero) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var menuWidthPx by remember { mutableFloatStateOf(0f) }

    fun totalHeight() = rowHeightPx * items.size
    fun indexAt(y: Float): Int = (y / rowHeightPx).toInt().coerceIn(0, items.lastIndex)
    fun highlightTop(): Float {
        if (dragIndex < 0) return 0f
        val maxTop = (totalHeight() - rowHeightPx).coerceAtLeast(0f)
        return ((dragIndex * rowHeightPx) + dragOffset.y).coerceIn(0f, maxTop)
    }
    fun insideMenu(): Boolean {
        val fx = dragStart.x + dragOffset.x
        val fy = dragStart.y + dragOffset.y
        return fx in 0f..(if (menuWidthPx > 0f) menuWidthPx else Float.MAX_VALUE) &&
            fy in 0f..totalHeight()
    }
    fun highlightedIndex(): Int =
        if (dragIndex < 0 || !insideMenu()) -1 else indexAt(highlightTop() + rowHeightPx / 2f)

    fun fire(index: Int) {
        when (index) {
            0 -> onFind()
            1 -> onPickModel()
            2 -> onBrowser()
            3 -> onTerminal()
            4 -> onProcesses()
            5 -> if (canClearHistory) onClearHistory()
        }
    }

    val highlightIndex = highlightedIndex()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimNone)
            // 点空白处关；往任一方向滑到空白处松手也关。
            // 子层（菜单项）消费掉的点击 up 为 null，不能关。
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    val up = waitForUpOrCancellation()
                    if (up != null) onDismiss()
                }
            },
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 62.dp, end = 16.dp)
                .width(208.dp)
                .onSizeChanged { menuWidthPx = it.width.toFloat() }
                .then(
                    if (LocalAppearance.current.glass) Modifier
                        .glassPane(
                            hazeState = hazeState,
                            corner = AppRadius.Large,
                            tintAlpha = AppGlass.AlphaMenu,
                            elevation = 10.dp,
                        )
                    else Modifier
                        .shadow(16.dp, RoundedCornerShape(AppRadius.Large), clip = false)
                        .clip(RoundedCornerShape(AppRadius.Large))
                        .background(MaterialTheme.colorScheme.surface)
                ),
        ) {
            // 长按高光：与「+」菜单同一套手感，垫在文字下面
            if (highlightIndex >= 0) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset(0, highlightTop().roundToInt()) }
                        .padding(horizontal = 6.dp)
                        .fillMaxWidth()
                        .height(rowHeight)
                        .background(
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
                            RoundedCornerShape(AppRadius.Small),
                        ),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(items) {
                        awaitEachGesture {
                            // 必须 requireUnconsumed = false：
                            // 菜单行自身带 clickable，down 已被它消费掉，
                            // 默认要求未消费的话这里永远等不到，长按与点击全部失效。
                            val down = awaitFirstDown(requireUnconsumed = false)
                            // 消费 down：否则遮罩层也会收到这次点击并立即关掉菜单
                            down.consume()
                            val startIndex = indexAt(down.position.y)
                            val longPress = awaitLongPressOrCancellation(down.id)
                            if (longPress != null) {
                                dragIndex = startIndex
                                dragStart = longPress.position
                                dragOffset = Offset.Zero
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
                                }
                                val target = if (released) highlightedIndex() else -1
                                dragIndex = -1
                                dragOffset = Offset.Zero
                                if (target >= 0) fire(target)
                            } else {
                                val up = currentEvent.changes.firstOrNull { it.id == down.id }
                                val moved = up != null &&
                                    (up.position - down.position).getDistance() > viewConfiguration.touchSlop
                                if (up != null && up.changedToUpIgnoreConsumed() && !moved) fire(startIndex)
                            }
                        }
                    }
                    .padding(vertical = 6.dp),
            ) {
                items.forEachIndexed { index, item ->
                    if (item.third && index > 0) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                        )
                    }
                    // 点击与长按统一由外层 Column 的手势处理，
                    // 行内再挂 clickable 会先消费 down，把外层手势挂死。
                    MenuRow(item.first, item.second, isDestructive = item.third)
                }
            }
        }
    }
}

@Composable
private fun MenuRow(icon: QiIcon, label: String, isDestructive: Boolean = false) {
    val color = if (isDestructive) MaterialTheme.colorScheme.error
    else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(26.dp), contentAlignment = Alignment.CenterStart) {
            QiIcon(icon, size = 19.dp, color = color, stroke = 1.7.dp)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = color,
        )
    }
}

@Composable
private fun EmptyState(
    needsSetup: Boolean,
    onSetup: () -> Unit,
    appName: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxWidth().padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .size(82.dp)
                    .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    QiIcon(QiIcon.Sparkle, size = 30.dp, color = MaterialTheme.colorScheme.onPrimary, stroke = 1.8.dp)
                }
            }
            Spacer(Modifier.height(24.dp))
            Text(
                text = "你好，我是$appName",
                fontSize = 26.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (needsSetup) "连接一个模型服务，开始第一段对话。"
                else "把问题交给我，我们一起慢慢拆解。",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (needsSetup) {
                Spacer(Modifier.height(22.dp))
                BlackPill("连接模型服务", onSetup)
            }
        }
    }
}

@Composable
private fun MessageList(
    messages: List<UiMessage>,
    activeBot: com.qiqi.agent.data.Bot?,
    bots: List<com.qiqi.agent.data.Bot>,
    isGroup: Boolean,
    profile: com.qiqi.agent.data.AppProfile,
    contextUsage: ContextUsage?,
    onUsage: (String) -> Unit,
    onLongPressUser: (String) -> Unit,
    selectingTextId: String? = null,
    speakingMessageId: String?,
    menuMessageId: String?,
    onSpeak: (String) -> Unit,
    onCopy: (String) -> Unit,
    onDelete: (String) -> Unit = {},
    /** 长按单条气泡后「引用回复」：只引用这一段，而不是整条消息。 */
    onQuoteBubble: (String, String) -> Unit = { _, _ -> },
    onRegenerate: () -> Unit,
    onShare: (String) -> Unit,
    onMenu: (String) -> Unit,
    onOpenAudio: (AudioClip) -> Unit,
    onToggleAudio: (AudioClip) -> Unit,
    onSeekAudio: (Float) -> Unit,
    voiceTranscript: (AudioClip) -> String?,
    onOpenFile: (String) -> Unit = {},
    highlightId: String? = null,
    onHighlightShown: () -> Unit = {},
    running: Boolean = false,
    /** 当前会话 id。换会话时要重建列表状态，否则会停在上一会话的滚动位置。 */
    sessionId: String? = null,
    /** 保存的滚动位置：会话 id 一致时才用，否则从头开始。 */
    initialIndex: Int = 0,
    initialOffset: Int = 0,
    initialIndexSessionId: String? = null,
    /** 滚动停下时回报位置，页面重建后靠它回原处。 */
    onSaveScroll: (Int, Int) -> Unit = { _, _ -> },
    /** 各轮过程的折叠状态，键是轮的 turnKey。 */
    collapsedTurns: Map<String, Boolean> = emptyMap(),
    onToggleTurn: (String, Boolean) -> Unit = { _, _ -> },
    /** 顶部浮层（顶栏）占用的高度，列表内容要从它下方开始。 */
    topInset: androidx.compose.ui.unit.Dp = 0.dp,
    /** 底部浮层（输入栏等）占用的高度。 */
    bottomInset: androidx.compose.ui.unit.Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    // 只渲染「看得见」的行：工具组的中间成员与空回复会整条跳过，
    // 否则它们会占掉一行间距、还各自带一个时间分隔。
    val rows = remember(messages) { buildRows(messages) }

    // 折叠状态按轮记：用户点过就以点击为准，没点过时「跑完就收起过程」。
    // 存在 ChatUiState 里：聊天页 pop 后这个 Composable 会重建，remember 存不住。
    val processTurns = remember(rows) { rows.filter { it.isProcess }.map { it.turnKey }.toSet() }
    val lastTurn = rows.lastOrNull()?.turnKey.orEmpty()
    fun folded(key: String): Boolean = collapsedTurns[key] ?: (key != lastTurn || !running)

    val display by remember(rows, running, collapsedTurns) {
        androidx.compose.runtime.derivedStateOf {
            buildDisplay(
                rows = rows,
                processTurns = processTurns,
                lastTurn = lastTurn,
                running = running,
                folded = { turn -> collapsedTurns[turn] ?: (turn != lastTurn || !running) },
            ).asReversed()
        }
    }

    // 列表是 reverseLayout，index 0 就是底部，保存与还原是同一套值，不用换算。
    // 只有保存值属于当前会话时才用它，否则从底部开始。参数只在首次组合生效，所以固定成单个调用点。
    val savedIndex = if (initialIndexSessionId == sessionId) initialIndex else 0
    val savedOffset = if (initialIndexSessionId == sessionId) initialOffset else 0
    val listState = key(sessionId) {
        rememberLazyListState(
            initialFirstVisibleItemIndex = savedIndex,
            initialFirstVisibleItemScrollOffset = savedOffset,
        )
    }
    // 从保存位置恢复时先关掉「跟到底」：注册生命周期观察者会立刻补发一次 ON_RESUME，
    // 那一次要是按 following 回到底部，保存的位置就白存了。
    val restoredFromSaved = savedIndex > 0 || savedOffset > 0
    val scrollAnchor = remember(sessionId) {
        ChatScrollAnchor(messages).also { if (restoredFromSaved) it.pause() }
    }
    val scope = rememberCoroutineScope()
    val latestMessageId = messages.lastOrNull()?.id
    val latestUserId = messages.lastOrNull { it.role == UiMessage.Role.USER }?.id

    LaunchedEffect(listState, scrollAnchor) {
        snapshotFlow { listState.isScrollInProgress to listState.canScrollBackward }
            .collect { (scrolling, canScrollBackward) ->
                scrollAnchor.onScroll(scrolling, canScrollBackward)
            }
    }

    // 只在停下时回报，滚动过程中不必每帧写一次 state。
    // isScrollInProgress 也放进快照：停下时 index/offset 不再变化，只看它两个永远收不到最后那一次。
    LaunchedEffect(listState) {
        snapshotFlow {
            Triple(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
                listState.isScrollInProgress,
            )
        }.collect { (index, offset, scrolling) ->
            if (!scrolling) onSaveScroll(index, offset)
        }
    }

    // ID 变化才请求一次锚定；流式增高与键盘缩放由反向列表在测量时保持底边。
    LaunchedEffect(listState, latestMessageId, latestUserId) {
        if (scrollAnchor.onMessagesChanged(messages)) listState.requestScrollToItem(0)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, listState, scrollAnchor) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && scrollAnchor.following) {
                listState.requestScrollToItem(0)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 会话内查找跳转：滚到那一条，亮一下再恢复
    LaunchedEffect(listState, highlightId) {
        if (highlightId == null) return@LaunchedEffect
        val index = display.indexOfFirst { it is DisplayItem.Message && it.row.message.id == highlightId }
        if (index >= 0) {
            scrollAnchor.pause()
            listState.animateScrollToItem(index)
        }
        kotlinx.coroutines.delay(2_000)
        onHighlightShown()
    }

    // 翻到上面看历史时，给一个回到底部的悬浮按钮，不用一点点往下拖
    val awayFromBottom by remember(listState) {
        androidx.compose.runtime.derivedStateOf { listState.canScrollBackward }
    }

    Box(modifier = modifier.fillMaxWidth()) {
    LazyColumn(
        state = listState,
        reverseLayout = true,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = topInset + 8.dp,
            bottom = bottomInset + 8.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.Top),
    ) {
        items(
            display,
            key = { it.key },
            contentType = { item -> when (item) {
                is DisplayItem.Time -> "time"
                is DisplayItem.Header -> "header"
                is DisplayItem.Message -> item.row.message.role
            } },
        ) { item ->
            if (item is DisplayItem.Time) {
                TimeDivider(item.at)
                return@items
            }
            if (item is DisplayItem.Header) {
                TurnHeader(
                    finishedAt = item.finishedAt,
                    folded = folded(item.turnKey),
                    running = item.running,
                    onToggle = { onToggleTurn(item.turnKey, !folded(item.turnKey)) },
                )
                return@items
            }
            val row = (item as DisplayItem.Message).row
            val message = row.message

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(AppRadius.Medium))
                    .background(
                        if (message.id == highlightId) MaterialTheme.colorScheme.secondaryContainer
                        else androidx.compose.ui.graphics.Color.Transparent,
                    ),
            ) {
            MessageItem(
                message = message,
                activeBot = activeBot,
                bots = bots,
                isGroup = isGroup,
                profile = profile,
                contextUsage = contextUsage,
                onUsage = onUsage,
                onLongPressUser = onLongPressUser,
                selectingText = selectingTextId == message.id,
                speaking = speakingMessageId == message.id,
                isLast = message.id == latestMessageId,
                onSpeak = onSpeak,
                onCopy = onCopy,
                onDelete = onDelete,
                onQuoteBubble = onQuoteBubble,
                onRegenerate = onRegenerate,
                onShare = onShare,
                onMenu = onMenu,
                onOpenAudio = onOpenAudio,
                onToggleAudio = onToggleAudio,
                onSeekAudio = onSeekAudio,
                voiceTranscript = voiceTranscript,
                onOpenFile = onOpenFile,
                groupedTools = row.groupedTools,
                nextIsTool = row.nextIsTool,
                avatarVisible = row.showAvatar,
                turnSteps = row.turnSteps,
                // 过程已经被「已完成」收起来了，正文里就不用再重复一遍思考块
                hideReasoning = row.isProcess ||
                    (row.turnKey in processTurns && folded(row.turnKey) &&
                        !(running && row.turnKey == lastTurn)),
            )
            }
        }
    }

        if (awayFromBottom) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = CircleShape,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = bottomInset + 12.dp)
                    .size(40.dp)
                    .rowPress {
                        scrollAnchor.follow()
                        scope.launch { listState.animateScrollToItem(0) }
                    },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    QiIcon(QiIcon.ChevronDown, size = 18.dp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

/** 列表项：要么是一个轮头，要么是一条消息。两者各自独立成项，展开时才好定位。 */
internal sealed interface DisplayItem {
    val key: String

    data class Header(
        val turnKey: String,
        val finishedAt: Long,
        val running: Boolean,
    ) : DisplayItem {
        override val key: String get() = "turn:$turnKey"
    }

    data class Message(val row: MessageRow) : DisplayItem {
        override val key: String get() = row.message.id
    }

    data class Time(val at: Long) : DisplayItem {
        override val key: String get() = "time:$at"
    }
}

/**
 * 把消息行排成最终显示的列表项。
 *
 * 时间签按**折叠之后的可见序列**判断，而不是按原始消息序列：
 * 原来按原始序列算，展开时工具行自带时间签、收起时又消失，
 * 于是「已完成」和「下午 3:55」的先后会在两种状态之间来回变。
 */
internal fun buildDisplay(
    rows: List<MessageRow>,
    processTurns: Set<String>,
    lastTurn: String,
    running: Boolean,
    folded: (String) -> Boolean,
): List<DisplayItem> = buildList {
    val finishedAtByTurn = rows.associate { it.turnKey to it.message.at }
    var headerShownFor: String? = null
    var lastShownAt: Long? = null
    var lastWasUser = false
    rows.forEach { row ->
        val isUser = row.message.role == UiMessage.Role.USER
        val hasProcess = !isUser && row.turnKey in processTurns
        // 正在跑的这一轮不允许折叠：折叠会把过程行整段藏掉，而此刻正文可能还没开始流，
        // 用户看到的就是「消息凭空消失但还在思考」。跑完这一轮再允许折叠。
        val foldedNow = if (running && row.turnKey == lastTurn) false else folded(row.turnKey)
        if (row.isProcess && hasProcess && foldedNow) return@forEach
        val at = row.message.at
        val startsTurn = headerShownFor != row.turnKey
        // 有过程的一轮由轮头自带时间（「已完成 15:55」），再打一个时间签就是同一件事写两遍；
        // 没有过程的一轮没有轮头，才需要时间签。这样折叠前后看到的头部完全一致。
        val afterUser = isUser || (lastWasUser && startsTurn && !hasProcess)
        val previousAt = lastShownAt
        if (afterUser && (previousAt == null || !sameMinute(previousAt, at))) add(DisplayItem.Time(at))
        lastShownAt = at
        lastWasUser = isUser
        if (hasProcess && startsTurn) {
            headerShownFor = row.turnKey
            add(
                DisplayItem.Header(
                    turnKey = row.turnKey,
                    finishedAt = finishedAtByTurn[row.turnKey] ?: at,
                    running = running && row.turnKey == lastTurn,
                ),
            )
        }
        add(DisplayItem.Message(row))
    }
}

/**
 * 一轮的头：已完成 + 时间，点一下折叠/展开这一轮的思考与工具调用。
 * 正在跑的那一轮写「进行中…」，让人知道还有东西在动。
 */
@Composable
private fun TurnHeader(
    finishedAt: Long,
    folded: Boolean,
    running: Boolean,
    onToggle: () -> Unit,
) {
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val time = remember(finishedAt) {
        if (finishedAt <= 0) "" else java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
            .format(java.util.Date(finishedAt))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppRadius.Small))
            .clickable(onClick = onToggle)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QiIcon(QiIcon.Check, size = 15.dp, color = ink)
        Spacer(Modifier.width(9.dp))
        Text(
            text = when {
                running -> "进行中…"
                time.isNotEmpty() -> "已完成 $time"
                else -> "已完成"
            },
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        QiIcon(
            if (folded) QiIcon.ChevronRight else QiIcon.ChevronDown,
            size = 15.dp,
            color = ink,
        )
    }
}

/**
 * 消息在列表里的一行。
 *
 * [turnKey] 把同一轮（从一条用户消息到下一条用户消息之间）的助手过程归在一起；
 * [isProcess] 表示这一行属于「过程」——思考与工具调用，可以被「已完成」折叠。
 */
internal data class MessageRow(
    val message: UiMessage,
    val groupedTools: List<UiMessage>,
    val nextIsTool: Boolean,
    val turnKey: String = "",
    val isProcess: Boolean = false,
    /** 连续同角色的消息只保留第一张头像，避免一列头像墙。 */
    val showAvatar: Boolean = true,
    /** 这一轮一共调用了多少次工具，用于「N 步」指标。 */
    val turnSteps: Int = 0,
)

/**
 * 算出真正要画的行。
 *
 * 两条规则：
 * - 工具组的第二个及以后的成员不单独成行（整组只由组头画一次）；
 * - 空回复（没有正文、没有思考、没有用量）也不成行——这类消息来自只调工具的中间轮，
 *   画出来就是一个孤零零的头像加省略号，看着像出错。
 * 最后一条例外：它还在跑，省略号是「正在想」的提示。
 */
internal fun buildRows(messages: List<UiMessage>): List<MessageRow> {
    // 先剔除不该占行的消息，再在剩下的序列里合并工具组：
    // 中间那些空回复被剔掉后，被它们隔开的工具调用就会连成一串。
    val visible = messages.filterIndexed { index, message ->
        when (message.role) {
            UiMessage.Role.ASSISTANT ->
                message.text.isNotBlank() ||
                    message.reasoning.isNotBlank() ||
                    // 最后一条哪怕是空的也留着：「…」表示还在想
                    index == messages.lastIndex
            else -> true
        }
    }

    val rows = mutableListOf<MessageRow>()
    // 每遇到一条用户消息就换一轮；轮内第一条助手/工具消息的 key 用来折叠
    var turnKey = ""
    var index = 0
    while (index < visible.size) {
        val message = visible[index]
        if (message.role == UiMessage.Role.USER) turnKey = message.id
        if (message.role == UiMessage.Role.TOOL) {
            val tools = mutableListOf<UiMessage>()
            var cursor = index
            while (cursor < visible.size && visible[cursor].role == UiMessage.Role.TOOL) {
                tools += visible[cursor]
                cursor++
            }
            rows += MessageRow(
                message = message,
                groupedTools = tools,
                nextIsTool = false,
                turnKey = turnKey,
                isProcess = true,
            )
            index = cursor
            continue
        }
        rows += MessageRow(
            message = message,
            groupedTools = emptyList(),
            nextIsTool = visible.getOrNull(index + 1)?.role == UiMessage.Role.TOOL,
            turnKey = turnKey,
            // 只有思考没有正文的助手消息属于过程；有正文的那条是结果，永远显示
            isProcess = message.role == UiMessage.Role.ASSISTANT && message.text.isBlank(),
        )
        index++
    }

    // 同一轮里把思考与工具行紧贴轮头，再排回答正文：
    // 「进行中 / 已完成」下面就是过程，过程不会跑到消息气泡下面去。
    val ordered = mutableListOf<MessageRow>()
    var segment = 0
    while (segment < rows.size) {
        val key = rows[segment].turnKey
        var next = segment
        while (next < rows.size && rows[next].turnKey == key) next++
        val block = rows.subList(segment, next)
        val users = block.filter { it.message.role == UiMessage.Role.USER }
        val rest = block.filter { it.message.role != UiMessage.Role.USER }
        ordered += users
        ordered += rest.filter { it.isProcess }
        ordered += rest.filterNot { it.isProcess }
        segment = next
    }

    val stepsByTurn = mutableMapOf<String, Int>()
    ordered.forEach { row -> stepsByTurn[row.turnKey] = (stepsByTurn[row.turnKey] ?: 0) + row.groupedTools.size }
    return ordered.mapIndexed { i, row ->
        val previous = ordered.getOrNull(i - 1)?.message
        row.copy(
            showAvatar = previous?.role != row.message.role,
            turnSteps = stepsByTurn[row.turnKey] ?: 0,
        )
    }
}

/** 从 [start] 开始连续的工具消息。 */
private fun collectTools(messages: List<UiMessage>, start: Int): List<UiMessage> {
    val result = mutableListOf<UiMessage>()
    var i = start
    while (i < messages.size && messages[i].role == UiMessage.Role.TOOL) {
        result += messages[i]
        i++
    }
    return result
}

private fun sameMinute(a: Long, b: Long): Boolean =
    Math.floorDiv(a, 60_000L) == Math.floorDiv(b, 60_000L)

/** 时间分隔。BotHub 用「晚上 8:24」这种写法，不显示日期。 */
@Composable
private fun TimeDivider(at: Long) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = CircleShape,
        ) {
            Text(
                text = formatClock(at),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

internal fun formatClock(at: Long): String {
    val zone = java.time.ZoneId.systemDefault()
    val time = java.time.Instant.ofEpochMilli(at).atZone(zone)
    val hour = time.hour
    val period = when (hour) {
        in 0..5 -> "凌晨"
        in 6..11 -> "上午"
        in 12..12 -> "中午"
        in 13..17 -> "下午"
        else -> "晚上"
    }
    val display = if (hour == 0) 12 else if (hour > 12) hour - 12 else hour
    return "$period $display:${time.minute.toString().padStart(2, '0')}"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageItem(
    message: UiMessage,
    activeBot: com.qiqi.agent.data.Bot?,
    bots: List<com.qiqi.agent.data.Bot> = emptyList(),
    isGroup: Boolean = false,
    profile: com.qiqi.agent.data.AppProfile,
    contextUsage: ContextUsage?,
    onUsage: (String) -> Unit,
    onLongPressUser: (String) -> Unit = {},
    selectingText: Boolean = false,
    speaking: Boolean = false,
    isLast: Boolean = false,
    onSpeak: (String) -> Unit = {},
    onCopy: (String) -> Unit = {},
    onDelete: (String) -> Unit = {},
    onQuoteBubble: (String, String) -> Unit = { _, _ -> },
    onRegenerate: () -> Unit = {},
    onShare: (String) -> Unit = {},
    onMenu: (String) -> Unit = {},
    onOpenAudio: (AudioClip) -> Unit = {},
    onToggleAudio: (AudioClip) -> Unit = {},
    onSeekAudio: (Float) -> Unit = {},
    voiceTranscript: (AudioClip) -> String? = { null },
    onOpenFile: (String) -> Unit = {},
    hideReasoning: Boolean = false,
    avatarVisible: Boolean = true,
    turnSteps: Int = 0,
    groupedTools: List<UiMessage> = emptyList(),
    nextIsTool: Boolean = false,
) {
    var previewImage by remember { mutableStateOf<String?>(null) }
    previewImage?.let { data ->
        ImagePreviewDialog(dataUrl = data, onDismiss = { previewImage = null })
    }
    // 过程详情（思考、工具、搜索）用 BotHub 式底部弹层展示，不在行内展开
    var processSheet by remember { mutableStateOf<ProcessSheetData?>(null) }
    processSheet?.let { data ->
        ProcessSheet(data = data, onDismiss = { processSheet = null })
    }
    when (message.role) {
        UiMessage.Role.USER -> {
            val look = LocalAppearance.current
            val showAvatar = avatarVisible && (
                look.chatLayout == com.qiqi.agent.data.ChatLayout.USER
                    || look.chatLayout == com.qiqi.agent.data.ChatLayout.BOTH
                )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.Bottom,
            ) {
                Surface(
                    color = userBubbleColor(),
                    shape = UserBubbleShape,
                    modifier = Modifier
                        .widthIn(max = 300.dp)
                        .combinedClickable(
                            onClick = {},
                            onLongClick = { onLongPressUser(message.id) },
                        ),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        message.images.forEachIndexed { index, dataUrl ->
                            val bitmap = remember(dataUrl) { decodeDataUrl(dataUrl) }
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = "图片 ${index + 1}",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .widthIn(max = 272.dp)
                                        .heightIn(max = 220.dp)
                                        .clip(RoundedCornerShape(AppRadius.Small))
                                        .clickable { previewImage = dataUrl },
                                )
                                if (index < message.images.lastIndex || message.text.isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                }
                            }
                        }
                        message.attachments.forEach { attachment ->
                            if (AudioDetector.isAudioPath(attachment.path)) {
                                AudioPlayerBar(
                                    clip = AudioClip(label = attachment.name, source = attachment.path),
                                    onOpen = { onOpenAudio(AudioClip(label = attachment.name, source = attachment.path)) },
                                    onToggle = { onToggleAudio(AudioClip(label = attachment.name, source = attachment.path)) },
                                    onSeek = onSeekAudio,
                                )
                            } else {
                                AttachmentCard(attachment, onOpenFile)
                            }
                        }
                        // 引用块：左侧一条竖线，上面小字显示被引用的原文
                        message.quote?.let { quoted ->
                            Row(
                                modifier = Modifier
                                    .widthIn(max = 272.dp)
                                    .padding(bottom = 6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(2.dp)
                                        .heightIn(min = 30.dp)
                                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = quoted,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        // 只有图片没有文字时不画空行
                        if (message.text.isNotBlank()) {
                            if (selectingText) {
                                SelectionContainer {
                                    Text(
                                        text = message.text,
                                        fontSize = 15.sp,
                                        lineHeight = 22.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            } else {
                                Text(
                                    text = message.text,
                                    fontSize = 15.sp,
                                    lineHeight = 22.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
                if (showAvatar) {
                    Spacer(Modifier.width(8.dp))
                    ProfileAvatar(profile, size = 32.dp)
                }
            }
        }

        UiMessage.Role.TOOL -> {
            // 整组只由第一条渲染；后面的工具消息跳过
            if (groupedTools.isNotEmpty()) {
                ToolGroup(groupedTools, onOpenTool = { processSheet = it })
            }
        }

        else -> {
            val look = LocalAppearance.current
            val showAvatar = avatarVisible && (
                look.chatLayout == com.qiqi.agent.data.ChatLayout.BOT
                    || look.chatLayout == com.qiqi.agent.data.ChatLayout.BOTH
                )
            Row(modifier = Modifier.fillMaxWidth()) {
                if (showAvatar) {
                    val speaker = message.author
                        ?.let { id -> bots.firstOrNull { it.id == id } }
                        ?: activeBot
                    if (speaker != null) BotAvatar(speaker, 32.dp)
                    else DefaultBotAvatar(32.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (isGroup && message.role == UiMessage.Role.ASSISTANT) {
                        val speakerName = message.author
                            ?.let { id -> bots.firstOrNull { it.id == id }?.name }
                            ?.ifBlank { null }
                        if (speakerName != null) {
                            Text(
                                speakerName,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 2.dp, bottom = 4.dp),
                            )
                        }
                    }
                    message.taskName?.let { name ->
                        TaskHeader(name)
                        Spacer(Modifier.height(8.dp))
                    }
                    if (message.reasoning.isNotBlank() && !hideReasoning) {
                        ReasoningBlock(
                            text = message.reasoning,
                            reasoningMs = message.reasoningMs,
                            streaming = message.text.isEmpty(),
                            onOpen = {
                                processSheet = ProcessSheetData.Reasoning(
                                    text = message.reasoning,
                                    ms = message.reasoningMs,
                                )
                            },
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    // 回复里带音频/附件时渲染成播放条和卡片，而不是丢一行没法点的路径
                    val clips = remember(message.text) { AudioDetector.detect(message.text) }
                    val context = LocalContext.current
                    val attachments = remember(message.text) {
                        AttachmentDetector.scan(message.text) { AttachmentDetector.resolve(context, it) }
                    }
                    if (clips.isNotEmpty() || attachments.items.isNotEmpty()) {
                        val body = AudioDetector.stripAudioMarkup(attachments.text).trim()
                        if (body.isNotBlank()) {
                            AssistantText(
                                text = body,
                                isError = message.isError,
                                look = look,
                                selecting = selectingText,
                                onBubbleCopy = onCopy,
                                onBubbleQuote = { paragraph -> onQuoteBubble(message.id, paragraph) },
                                onBubbleDelete = { onDelete(message.id) },
                            )
                        }
                        clips.forEach { clip ->
                            if (clip.isVoice) {
                                VoiceBubble(
                                    clip = clip,
                                    onToggle = { onToggleAudio(clip) },
                                    transcript = { voiceTranscript(clip) },
                                )
                            } else {
                                AudioPlayerBar(
                                    clip = clip,
                                    onOpen = { onOpenAudio(clip) },
                                    onToggle = { onToggleAudio(clip) },
                                    onSeek = onSeekAudio,
                                )
                            }
                        }
                        attachments.items.forEach { item -> AttachmentCard(item, onOpenFile) }
                    } else {
                        AssistantText(
                            text = message.text.ifBlank {
                                if (message.reasoning.isBlank()) "…" else ""
                            },
                            isError = message.isError,
                            look = look,
                            selecting = selectingText,
                            onBubbleCopy = onCopy,
                            onBubbleQuote = { paragraph -> onQuoteBubble(message.id, paragraph) },
                            onBubbleDelete = { onDelete(message.id) },
                        )
                    }

                    // 操作栏：有内容且不是流式中间态时才显示。
                    // 被截断的回复正文可能只剩一句提示甚至为空，但用量与速度还是要给出来。
                    if (message.text.isNotBlank() || message.tokens > 0 || message.durationMs > 0) {
                        Spacer(Modifier.height(10.dp))
                        AssistantActions(
                            message = message,
                            speaking = speaking,
                            showRegenerate = isLast,
                            steps = turnSteps,
                            contextUsage = contextUsage,
                            onSpeak = onSpeak,
                            onRegenerate = onRegenerate,
                            onMenu = onMenu,
                            onUsage = onUsage,
                        )
                    }
                }
            }
        }
    }
}

internal fun assistantParagraphs(text: String): List<String> {
    val lines = text.replace("\r\n", "\n").replace('\r', '\n')
        .replace('\u2028', '\n').replace('\u2029', '\n').lines()
    val bubbles = mutableListOf<String>()
    val block = mutableListOf<String>()
    val listItem = Regex("^([-*+]\\s+|\\d+[.、)]\\s*)")
    val codeFence = Regex("^(`{3,}|~{3,}).*$")
    val tableSeparator = Regex("^\\|?\\s*:?-{3,}:?\\s*(\\|\\s*:?-{3,}:?\\s*)+\\|?$")
    var blockKind: Char? = null
    var fence: Char? = null
    var fenceLength = 0

    fun flushBlock() {
        if (block.isNotEmpty()) {
            block.joinToString("\n").trimEnd().takeIf { it.isNotBlank() }?.let(bubbles::add)
            block.clear()
        }
        blockKind = null
    }

    lines.forEachIndexed { index, line ->
        val trimmed = line.trim()
        val opening = codeFence.matchEntire(trimmed)?.groupValues?.get(1)
        when {
            fence != null -> {
                block += line
                if (trimmed.length >= fenceLength && trimmed.all { it == fence }) {
                    fence = null
                    flushBlock()
                }
            }
            opening != null -> {
                flushBlock()
                fence = opening.first()
                fenceLength = opening.length
                block += line
            }
            trimmed.isEmpty() -> if (blockKind == 'c') block += line else flushBlock()
            else -> {
                val kind = when {
                    listItem.containsMatchIn(trimmed) -> '-'
                    trimmed.startsWith('>') -> '>'
                    trimmed.startsWith('|') || ('|' in trimmed && (blockKind == '|'
                        || lines.getOrNull(index + 1)?.trim()?.matches(tableSeparator) == true)) -> '|'
                    blockKind == null && (line.startsWith("    ") || line.startsWith('\t')) -> 'c'
                    else -> null
                }
                if (kind != null) {
                    if (blockKind != kind) flushBlock()
                    blockKind = kind
                    block += line
                } else if (blockKind != null && (line.startsWith("  ") || line.startsWith('\t'))) {
                    block += line
                } else {
                    flushBlock()
                    bubbles += trimmed
                }
            }
        }
    }
    flushBlock()
    return bubbles
}

/** 点开图片：黑底全屏看大图，点任意处关闭。 */
@Composable
private fun ImagePreviewDialog(dataUrl: String, onDismiss: () -> Unit) {
    val bitmap = remember(dataUrl) { decodeDataUrl(dataUrl) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "图片预览",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                )
            } else {
                Text("图片打不开", color = Color.White, modifier = Modifier.padding(24.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AssistantText(
    text: String,
    isError: Boolean,
    look: com.qiqi.agent.ui.theme.Appearance,
    selecting: Boolean = false,
    onBubbleCopy: ((String) -> Unit)? = null,
    onBubbleQuote: ((String) -> Unit)? = null,
    onBubbleDelete: (() -> Unit)? = null,
) {
    val color = if (isError) MaterialTheme.colorScheme.error
    else MaterialTheme.colorScheme.onBackground

    if (look.messageStyle == com.qiqi.agent.data.MessageStyle.BUBBLE) {
        val paragraphs = remember(text) { assistantParagraphs(text) }
        // 长按哪一条气泡就在哪一条旁边弹菜单（BotHub 那样），复制、引用都只作用于这一条。
        var menuParagraph by remember(text) { mutableStateOf<String?>(null) }
        val content: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                paragraphs.forEach { paragraph ->
                    val rendered = remember(paragraph) { MarkdownText.render(paragraph) }
                    Box {
                        Surface(
                            color = assistantBubbleColor(),
                            shape = AssistantBubbleShape,
                            modifier = Modifier
                                .widthIn(max = 320.dp)
                                .combinedClickable(
                                    onClick = {},
                                    onLongClick = { menuParagraph = paragraph },
                                ),
                        ) {
                            Text(
                                text = rendered,
                                fontSize = look.sp(16f),
                                lineHeight = look.sp(24f),
                                color = color,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            )
                        }
                        if (menuParagraph == paragraph) {
                            BubblePressMenu(
                                onDismiss = { menuParagraph = null },
                                onQuote = onBubbleQuote?.let { quote ->
                                    { menuParagraph = null; quote(paragraph) }
                                },
                                onCopy = onBubbleCopy?.let { copy ->
                                    { menuParagraph = null; copy(paragraph) }
                                },
                                onDelete = onBubbleDelete?.let { delete ->
                                    { menuParagraph = null; delete() }
                                },
                            )
                        }
                    }
                }
            }
        }
        if (selecting) SelectionContainer { content() } else content()
    } else {
        val rendered = remember(text) { MarkdownText.render(compactBlankLines(text)) }
        var menuOpen by remember(text) { mutableStateOf(false) }
        val body: @Composable () -> Unit = {
            Box {
                Text(
                    text = rendered,
                    fontSize = look.sp(16f),
                    lineHeight = look.sp(26f),
                    color = color,
                    modifier = Modifier.combinedClickable(
                        onClick = {},
                        onLongClick = { menuOpen = true },
                    ),
                )
                if (menuOpen) {
                    BubblePressMenu(
                        onDismiss = { menuOpen = false },
                        onQuote = onBubbleQuote?.let { quote -> { menuOpen = false; quote(text) } },
                        onCopy = onBubbleCopy?.let { copy -> { menuOpen = false; copy(text) } },
                        onDelete = onBubbleDelete?.let { delete -> { menuOpen = false; delete() } },
                    )
                }
            }
        }
        if (selecting) SelectionContainer { body() } else body()
    }
}

/**
 * 长按单条气泡弹出的操作菜单（BotHub 那种贴在气泡旁边的小卡片）。
 *
 * 只对当前这一条气泡生效：复制复制这一段文字，引用只引用这一段，删除删整条回复。
 */
@Composable
private fun BubblePressMenu(
    onDismiss: () -> Unit,
    onQuote: (() -> Unit)?,
    onCopy: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    Popup(
        onDismissRequest = onDismiss,
        popupPositionProvider = object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val gap = 8
                val x = anchorBounds.left.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                val below = anchorBounds.bottom + gap
                val above = anchorBounds.top - popupContentSize.height - gap
                val y = if (below + popupContentSize.height <= windowSize.height) below else above.coerceAtLeast(gap)
                return IntOffset(x, y)
            }
        },
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(18.dp),
            shadowElevation = 10.dp,
            border = cardBorderStroke(),
        ) {
            Column(modifier = Modifier.width(184.dp).padding(vertical = 6.dp)) {
                onQuote?.let { BubbleMenuItem(QiIcon.Reply, "引用回复", it) }
                onCopy?.let { BubbleMenuItem(QiIcon.Copy, "复制", it) }
                onDelete?.let { BubbleMenuItem(QiIcon.Trash, "删除这条回复", it, destructive = true) }
            }
        }
    }
}

@Composable
private fun BubbleMenuItem(
    icon: QiIcon,
    label: String,
    onClick: () -> Unit,
    destructive: Boolean = false,
) {
    val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QiIcon(icon, size = 18.dp, color = tint)
        Spacer(Modifier.width(12.dp))
        Text(label, fontSize = 15.sp, color = tint)
    }
}

/**
 * 助手消息下方的一排操作。
 *
 * 图标用字符画而不是图片资源：这里只有五六个固定符号，
 * 引一套图标库会让包大几百 KB，而它们本来就能用字形表达。
 */
@Composable
private fun AssistantActions(
    message: UiMessage,
    speaking: Boolean,
    showRegenerate: Boolean,
    steps: Int,
    contextUsage: ContextUsage?,
    onSpeak: (String) -> Unit,
    onRegenerate: () -> Unit,
    onMenu: (String) -> Unit,
    onUsage: (String) -> Unit,
) {
    Column {
        // 没有正文时不摆操作图标：朗读、分享一个空字符串都没有意义，
        // 只把用量留下来（截断或空回复时那一行仍然有用）。
        // 整条回复的复制键去掉了：回复由多条气泡组成，合起来复制不贴合任何一条；
        // 复制改成长按单条气泡（见 AssistantText），这里只把剩余动作摆出来。
        if (message.text.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showRegenerate) ActionIcon(QiIcon.Refresh) { onRegenerate() }
                ActionIcon(if (speaking) QiIcon.Stop else QiIcon.Speaker) { onSpeak(message.id) }
                ActionIcon(QiIcon.MoreVertical) { onMenu(message.id) }
            }
        }

        // 有速度或上下文数据时给一行可点的指标：点开看这一次的用量明细
        val speed = speedOf(message)
        val contextTokens = contextUsage?.used ?: 0
        if (speed != null || contextTokens > 0) {
            Spacer(Modifier.height(4.dp))
            UsageMetricsRow(
                speed = speed,
                steps = steps,
                contextTokens = contextTokens,
                onClick = { onUsage(message.id) },
            )
        }
    }
}

/** 输出 token / 耗时，得到 tok/s。没有耗时不显示速度。 */
private fun speedOf(message: UiMessage): Double? {
    if (message.completionTokens <= 0 || message.durationMs <= 0) return null
    return message.completionTokens * 1000.0 / message.durationMs
}

/** 一条消息下方的用量指标：闪电 + 速度，堆叠 + 上下文。点开看明细。 */
@Composable
private fun UsageMetricsRow(
    speed: Double?,
    steps: Int = 0,
    contextTokens: Int,
    onClick: () -> Unit,
) {
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (steps > 0) {
            QiIcon(QiIcon.Refresh, size = 13.dp, color = ink)
            Spacer(Modifier.width(4.dp))
            Text(text = "$steps 步", fontSize = 12.sp, color = ink)
            Spacer(Modifier.width(12.dp))
        }
        if (speed != null) {
            QiIcon(QiIcon.Bolt, size = 13.dp, color = ink)
            Spacer(Modifier.width(4.dp))
            Text(
                text = "${String.format("%.1f", speed)} tok/s",
                fontSize = 12.sp,
                color = ink,
            )
            Spacer(Modifier.width(12.dp))
        }
        if (contextTokens > 0) {
            QiIcon(QiIcon.Layers, size = 13.dp, color = ink)
            Spacer(Modifier.width(4.dp))
            Text(
                text = "${formatTokenCount(contextTokens)} 上下文",
                fontSize = 12.sp,
                color = ink,
            )
        }
    }
}

/**
 * 消息操作面板。从底部升起，而不是在消息行里弹一个小框。
 *
 * 小框挂在行内会被列表的裁剪影响，而且它会盖住同一行的其它按钮，
 * 用户会以为按钮“消失了”。
 */
@Composable
private fun MessageActionSheet(
    canRegenerate: Boolean,
    onSelectText: () -> Unit,
    onSpeak: () -> Unit,
    onRegenerate: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimNone)
            .clickable(onClick = onDismiss),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .shadow(20.dp, RoundedCornerShape(topStart = AppRadius.Large, topEnd = AppRadius.Large), clip = false)
                .clip(RoundedCornerShape(topStart = AppRadius.Large, topEnd = AppRadius.Large))
                .background(MaterialTheme.colorScheme.surface)
                .navigationBarsPadding()
                .padding(vertical = 10.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .background(
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                        RoundedCornerShape(50),
                    ),
            )
            Spacer(Modifier.height(8.dp))
            SheetItem(QiIcon.Document, "选择文字", onSelectText)
            SheetItem(QiIcon.Speaker, "朗读", onSpeak)
            if (canRegenerate) SheetItem(QiIcon.Refresh, "重新生成", onRegenerate)
            SheetItem(QiIcon.Share, "分享", onShare)
            SheetItem(QiIcon.Trash, "删除这条回复", onDelete, isDestructive = true)
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun ConversationMentionPicker(
    state: ChatUiState,
    onPick: (String) -> Unit,
    onPickMember: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Medium),
        shadowElevation = 3.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp),
            ) {
                Text(
                    "引用对话",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismiss) { Text("收起", fontSize = 12.sp) }
            }
            val query = ConversationReferences.query(state.input).orEmpty()
            val conversations = state.quoteConversations.filter { item ->
                query.isBlank() || item.title.contains(query, ignoreCase = true) ||
                    item.preview.contains(query, ignoreCase = true)
            }
            LazyColumn(modifier = Modifier.heightIn(max = 216.dp)) {
                if (state.groupMembers.isNotEmpty()) {
                    item {
                        Text(
                            "成员",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                        )
                    }
                    items(state.groupMembers, key = { "member:${it.id}" }) { bot ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                                .clickable { onPickMember(bot.name.ifBlank { "未命名" }) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            BotAvatar(bot, 24.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(bot.name.ifBlank { "未命名" }, fontSize = 14.sp)
                        }
                    }
                    item { HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp)) }
                }
                if (state.quotePickerBusy) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("正在读取对话…", fontSize = 13.sp)
                        }
                    }
                } else if (conversations.isEmpty()) {
                    item {
                        Text(
                            if (state.quoteConversations.isEmpty()) "还没有其它可以引用的对话" else "没有匹配的对话",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                } else {
                    items(conversations, key = { "chat:${it.sessionId}" }) { item ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                                .clickable { onPick(item.sessionId) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            QiIcon(QiIcon.Chat, size = 18.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (item.preview.isNotBlank()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        item.preview,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 长按用户消息弹出的菜单。仿系统的分卡式底部面板：每个动作一张圆角卡，
 * 与助手消息的操作面板（一整块列表）区分开。
 */
@Composable
private fun UserMessageSheet(
    canResend: Boolean,
    onResend: () -> Unit,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onSelectText: () -> Unit,
    onShare: () -> Unit,
    onFavorite: () -> Unit,
    onBranch: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimNone)
            .clickable(onClick = onDismiss),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .shadow(20.dp, RoundedCornerShape(topStart = AppRadius.Large, topEnd = AppRadius.Large), clip = false)
                .clip(RoundedCornerShape(topStart = AppRadius.Large, topEnd = AppRadius.Large))
                .background(MaterialTheme.colorScheme.background)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .background(
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                        RoundedCornerShape(50),
                    ),
            )
            Spacer(Modifier.height(12.dp))
            if (canResend) UserMenuCard(QiIcon.Refresh, "重发", onResend)
            UserMenuCard(
                QiIcon.Pencil,
                "编辑为新对话",
                onEdit,
                "发送后在新对话里继续，原对话不变",
            )
            UserMenuCard(QiIcon.Copy, "复制", onCopy)
            UserMenuCard(QiIcon.Document, "选择文字", onSelectText)
            UserMenuCard(QiIcon.Share, "分享", onShare)
            UserMenuCard(QiIcon.Heart, "添加收藏", onFavorite)
            UserMenuCard(
                QiIcon.Branch,
                "从这里开新对话",
                onBranch,
                "在新对话里从这里继续，原对话不变",
            )
            UserMenuCard(QiIcon.Trash, "删除这条消息", onDelete)
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** 菜单里的一张卡：整卡可点，图标与文字同色。 */
@Composable
private fun UserMenuCard(
    icon: QiIcon,
    label: String,
    onClick: () -> Unit,
    subtitle: String? = null,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Medium),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(AppRadius.Medium))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            QiIcon(icon, size = 20.dp, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = label,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SheetItem(icon: QiIcon, label: String, onClick: () -> Unit, isDestructive: Boolean = false) {
    val color = if (isDestructive) MaterialTheme.colorScheme.error
    else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QiIcon(icon, size = 19.dp, color = color.copy(alpha = 0.85f))
        Spacer(Modifier.width(14.dp))
        Text(text = label, fontSize = 15.sp, color = color)
    }
}

internal fun formatTokens(tokens: Int): String =
    if (tokens >= 1000) "%.1fK tokens".format(tokens / 1000.0) else "$tokens tokens"

/**
 * 单条回复的用量面板。底部卡片：上下文占用、输入/输出、速度、时长。
 * 数据取自消息上记录的本轮用量与会话级上下文估算。
 */
@Composable
private fun UsageSheet(
    message: UiMessage,
    contextUsage: ContextUsage?,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimNone)
            .clickable(onClick = onDismiss),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(bottom = 96.dp)
                .shadow(18.dp, RoundedCornerShape(AppRadius.Large), clip = false)
                .clip(RoundedCornerShape(AppRadius.Large))
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Text(
                text = "用量",
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Spacer(Modifier.height(14.dp))

            if (contextUsage != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "上下文",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${formatTokenCount(contextUsage.used)} / " +
                            "${formatTokenCount(contextUsage.window)} · ${formatPercent(contextUsage.percent)}",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(10.dp))
                UsageMiniBar(contextUsage.ratio)
                Spacer(Modifier.height(12.dp))

                UsageDotRow(
                    color = MaterialTheme.colorScheme.primary,
                    label = "输入 ${formatTokenCount(message.promptTokens)}",
                )
                Spacer(Modifier.height(6.dp))
                UsageDotRow(
                    color = MaterialTheme.colorScheme.onSurface,
                    label = "输出 ${formatTokenCount(message.completionTokens)}",
                )
                Spacer(Modifier.height(12.dp))
            }

            val speed = speedOf(message)
            UsageLabelRow("速度", speed?.let { "%.1f tok/s".format(it) } ?: "—")
            Spacer(Modifier.height(8.dp))
            UsageLabelRow("时长", if (message.durationMs > 0) "${message.durationMs / 1000.0}s" else "—")
        }
    }
}

/** 用量面板里的细进度条：已用一段主色，其余浅色。 */
@Composable
private fun UsageMiniBar(ratio: Float) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .weight(ratio.coerceIn(0.01f, 1f))
                .background(MaterialTheme.colorScheme.primary),
        )
        Box(modifier = Modifier.weight((1f - ratio.coerceIn(0f, 0.99f))))
    }
}

@Composable
private fun UsageDotRow(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun UsageLabelRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = value,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ActionIcon(icon: QiIcon, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        QiIcon(icon, size = 17.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * 一组工具调用。
 *
 * 收起时只占一行灰色小字：动作名 + 最后一个动作的摘要。
 * 展开后是紧凑列表，每条一行，左侧图标、中间竖线，点开看命令与输出。
 * 同名连续调用会合并成一条并标次数——模型原地重试时最容易出现这种串。
 */
@Composable
private fun ToolGroup(tools: List<UiMessage>, onOpenTool: (ProcessSheetData) -> Unit) {
    var expanded by remember(tools.firstOrNull()?.id) { mutableStateOf(false) }
    val merged = remember(tools) { mergeTools(tools) }
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    // 收起时只看最后一次调用：那是这一组「做了什么」的答案
    val head = merged.lastOrNull()

    Column(
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(AppRadius.Small))
                .clickable { expanded = !expanded }
                .padding(vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            QiIcon(QiIcon.Terminal, size = 15.dp, color = ink)
            Spacer(Modifier.width(9.dp))
            Text(
                text = head?.first?.toolName ?: "工具",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if ((head?.second ?: 0) > 1) {
                Text(
                    text = " ×${head?.second}",
                    fontSize = 12.sp,
                    color = ink,
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = head?.first?.argumentSummary?.takeIf { it.hasReadableChar() }.orEmpty(),
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            QiIcon(
                if (expanded) QiIcon.ChevronDown else QiIcon.ChevronRight,
                size = 15.dp,
                color = ink,
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(200, easing = FastOutSlowInEasing)) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(160, easing = FastOutSlowInEasing)) + fadeOut(tween(100)),
        ) {
            Column(modifier = Modifier.padding(start = 24.dp, bottom = 4.dp)) {
                merged.forEachIndexed { index, (tool, count) ->
                    ToolGroupRow(
                        tool = tool,
                        count = count,
                        isLast = index == merged.lastIndex,
                        onOpen = {
                            onOpenTool(
                                if (tool.toolName == com.qiqi.agent.data.BotTools.WEB_SEARCH) {
                                    ProcessSheetData.Search(query = tool.argumentSummary, text = tool.text)
                                } else {
                                    ProcessSheetData.Tool(tool)
                                },
                            )
                        },
                    )
                }
            }
        }
    }
}

/**
 * 连续空行压成一行。
 *
 * 模型经常为了排版连打三四个回车，屏幕上就是一大块空白，看起来像内容丢了。
 * 只压 3 个以上换行，正常的段落间距保留。
 */
private val consecutiveBlankLines = Regex("\n[ \t]*\n([ \t]*\n)+")

internal fun compactBlankLines(text: String): String =
    text.replace(consecutiveBlankLines, "\n\n")

/** 至少有一个字母、数字或汉字才算「能读的摘要」，纯标点（比如模型写的「.」「·」）不算。 */
private fun String.hasReadableChar(): Boolean =
    any { it.isLetterOrDigit() || it.code in 0x4E00..0x9FFF }

/** 把连续的同名调用合并成一条，保留次数。 */
private fun mergeTools(tools: List<UiMessage>): List<Pair<UiMessage, Int>> {
    val result = mutableListOf<Pair<UiMessage, Int>>()
    tools.forEach { tool ->
        val last = result.lastOrNull()
        if (last != null && last.first.toolName == tool.toolName) {
            result[result.lastIndex] = last.first to (last.second + 1)
        } else {
            result += tool to 1
        }
    }
    return result
}

/** 组内单条调用：工具名 + 参数摘要，点开看完整输出。 */
@Composable
private fun ToolGroupRow(tool: UiMessage, count: Int, isLast: Boolean, onOpen: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurfaceVariant

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(AppRadius.Small))
                .clickable(onClick = onOpen)
                .padding(vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = tool.toolName ?: "工具",
                fontSize = 13.sp,
                color = if (tool.isError) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = tool.argumentSummary,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (count > 1) {
                Spacer(Modifier.width(6.dp))
                Text("×$count", fontSize = 12.sp, color = ink)
            }
            Spacer(Modifier.width(4.dp))
            QiIcon(QiIcon.ChevronRight, size = 14.dp, color = ink)
        }
        if (!isLast) Spacer(Modifier.height(2.dp))
    }
}

/**
 * 回复里附带的文件。
 *
 * 图片直接铺成图（点开用系统应用看原图），其他文件给一张带类型和体积的卡片。
 */
@Composable
private fun AttachmentCard(item: ChatAttachment, onOpenFile: (String) -> Unit) {
    val context = LocalContext.current
    val bitmap = remember(item.path) {
        if (!item.isImage) return@remember null
        runCatching {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(item.path, bounds)
            val sample = if (bounds.outWidth > 1440) 2 else 1
            android.graphics.BitmapFactory.decodeFile(
                item.path,
                android.graphics.BitmapFactory.Options().apply { inSampleSize = sample },
            )?.asImageBitmap()
        }.getOrNull()
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = item.name,
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
                .padding(top = 8.dp)
                .widthIn(max = 260.dp)
                .clip(RoundedCornerShape(AppRadius.Medium))
                .clickable { onOpenFile(item.path) },
        )
        return
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Medium),
        border = cardBorderStroke(),
        modifier = Modifier
            .padding(top = 8.dp)
            .widthIn(max = 300.dp)
            .clickable { onOpenFile(item.path) },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(AppRadius.Small))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            ) {
                Text(
                    text = extensionLabel(item.path),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = item.name,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = listOf(item.sizeLabel, "点击打开").filter { it.isNotBlank() }.joinToString(" · "),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                )
            }
        }
    }
}

/** 过程详情弹层的数据。思考、工具、搜索各一种展示。 */
private sealed interface ProcessSheetData {
    data class Reasoning(val text: String, val ms: Long) : ProcessSheetData
    data class Tool(val tool: UiMessage) : ProcessSheetData
    data class Search(val query: String, val text: String) : ProcessSheetData
}

/**
 * 过程详情：BotHub 式底部弹层。
 *
 * 思考和工具输出动辄几千字，行内展开会把回复顶出屏幕；
 * 底部弹层给足空间，看完即关，列表滚动位置也不受影响。
 */
@Composable
private fun ProcessSheet(data: ProcessSheetData, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(onClick = onDismiss),
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .shadow(20.dp, RoundedCornerShape(topStart = AppRadius.Large, topEnd = AppRadius.Large), clip = false)
                    .clip(RoundedCornerShape(topStart = AppRadius.Large, topEnd = AppRadius.Large))
                    .background(MaterialTheme.colorScheme.surface)
                    .navigationBarsPadding()
                    .padding(top = 10.dp, bottom = 6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(36.dp)
                        .height(4.dp)
                        .background(
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                            RoundedCornerShape(50),
                        ),
                )
                Text(
                    text = when (data) {
                        is ProcessSheetData.Reasoning -> "思考过程"
                        is ProcessSheetData.Tool -> data.tool.step.ifBlank {
                            data.tool.toolName ?: "工具调用"
                        }
                        is ProcessSheetData.Search -> "已搜索 ${data.query}"
                    },
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(screenScroll("ChatScreen.kt:2"))
                        .padding(horizontal = 20.dp),
                ) {
                    when (data) {
                        is ProcessSheetData.Reasoning -> Text(
                            text = data.text,
                            fontSize = 14.sp,
                            lineHeight = 23.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )

                        is ProcessSheetData.Tool -> ToolDetailContent(data.tool)

                        is ProcessSheetData.Search -> {
                            val hits = remember(data.text) { parseSearchHits(data.text) }
                            if (hits.isEmpty()) {
                                Text(
                                    text = data.text,
                                    fontSize = 13.sp,
                                    lineHeight = 20.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                hits.forEach { hit -> SearchResultRow(hit) }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

/** 一条搜索结果，从 web_search 的文本输出解析出来。 */
internal data class ParsedSearchHit(
    val title: String,
    val url: String,
    val snippet: String,
)

/** web_search 输出格式固定为「N. 标题 / 缩进 URL / 缩进摘要」，按这个结构还原。 */
internal fun parseSearchHits(text: String): List<ParsedSearchHit> {
    val hits = mutableListOf<ParsedSearchHit>()
    var title = ""
    var url = ""
    val snippet = StringBuilder()
    fun flush() {
        if (title.isNotBlank() || url.isNotBlank() || snippet.isNotBlank()) {
            hits += ParsedSearchHit(title.trim(), url.trim(), snippet.toString().trim())
        }
        title = ""; url = ""; snippet.setLength(0)
    }
    text.lineSequence().forEach { raw ->
        val line = raw.trimEnd()
        val trimmed = line.trim()
        val numbered = Regex("""^(\d+)\.\s+(.*)$""").matchEntire(trimmed)
        when {
            numbered != null -> {
                flush()
                title = numbered.groupValues[2].trim()
            }
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> url = trimmed
            trimmed.startsWith("需要细节就用") || trimmed.startsWith("搜索到 ") -> Unit
            trimmed.isNotBlank() && title.isNotEmpty() -> {
                if (snippet.isNotEmpty()) snippet.append('\n')
                snippet.append(trimmed)
            }
        }
    }
    flush()
    return hits
}

@Composable
private fun SearchResultRow(hit: ParsedSearchHit) {
    val context = LocalContext.current
    val host = remember(hit.url) {
        runCatching { java.net.URI(hit.url).host }.getOrNull() ?: hit.url
    }
    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(AppRadius.Medium),
        border = cardBorderStroke(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clickable(enabled = hit.url.isNotBlank()) {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(hit.url)))
                }
            },
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = host,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = hit.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (hit.snippet.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = hit.snippet,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 工具详情：命令与输出分开展示，都用等宽字体，方便看命令。 */
@Composable
private fun ToolDetailContent(tool: UiMessage) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(AppRadius.Medium),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "输出",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Surface(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                shape = RoundedCornerShape(50),
                modifier = Modifier.clickable {
                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(tool.text))
                },
            ) {
                Text(
                    text = "复制",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        val command = tool.argumentDetail
        if (command.isNotBlank()) {
            Text(
                text = "$ $command",
                fontSize = 12.sp,
                lineHeight = 19.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(10.dp))
        }
        tool.image?.let { dataUrl ->
            val bitmap = remember(dataUrl) { decodeDataUrl(dataUrl) }
            if (bitmap != null) {
                var zoomShot by remember(dataUrl) { mutableStateOf(false) }
                if (zoomShot) {
                    ImagePreviewDialog(dataUrl = dataUrl, onDismiss = { zoomShot = false })
                }
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "截图",
                    modifier = Modifier
                        .widthIn(max = 240.dp)
                        .clip(RoundedCornerShape(AppRadius.Small))
                        .clickable { zoomShot = true }
                        .padding(bottom = 8.dp),
                    contentScale = ContentScale.FillWidth,
                )
            }
        }
        Text(
            text = tool.text.ifBlank { "（无输出）" },
            fontSize = 12.sp,
            lineHeight = 19.sp,
            fontFamily = FontFamily.Monospace,
            color = if (tool.isError) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        }
    }
}

/**
 * 思考过程。默认收起，只显示一行提示与字数。
 *
 * 思考往往比正文长好几倍，展开时会把正文顶出屏幕，所以默认折叠。
 */
@Composable
private fun ReasoningBlock(text: String, reasoningMs: Long, streaming: Boolean, onOpen: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppRadius.Small))
            .clickable(enabled = !streaming, onClick = onOpen)
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QiIcon(QiIcon.Sparkle, size = 15.dp, color = ink)
        Spacer(Modifier.width(9.dp))
        Text(
            text = when {
                streaming -> "思考中…"
                reasoningMs >= 100 -> "思考完成（耗时 ${"%.1f".format(reasoningMs / 1000.0)} 秒）"
                else -> "思考完成"
            },
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        QiIcon(QiIcon.ChevronRight, size = 15.dp, color = ink)
    }
}

/** 定时任务跑出来的消息，前面带一行「定时任务 · 名称」，与手动对话区分开。 */
@Composable
private fun TaskHeader(name: String) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = CircleShape,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            QiIcon(QiIcon.Clock, size = 13.dp, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.width(6.dp))
            Text(
                text = "定时任务 · $name",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

/**
 * 上下文装不下时的拦截条。
 *
 * 上游网关遇到超长请求会默默截掉最早的内容，回复看起来正常但其实丢了一半上下文。
 * 与其默默截，不如在这里停一下让用户选：压缩再发、硬发、还是算了。
 */
@Composable
private fun ContextGuardBar(
    info: ContextGuardInfo,
    compressing: Boolean,
    onCompress: () -> Unit,
    onSendAnyway: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Medium),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                "这一轮放不下了",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "约 ${formatTokenCount(info.used)} / 窗口 ${formatTokenCount(info.window)} token。" +
                    "硬发的话上游会自己截掉最早的内容，而且被截过的回复不会记用量与速度。",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onCompress, enabled = !compressing) {
                    Text(if (compressing) "压缩中…" else "先压缩", fontSize = 13.sp)
                }
                TextButton(onClick = onSendAnyway, enabled = !compressing) {
                    Text("仍然发送", fontSize = 13.sp)
                }
                TextButton(onClick = onDismiss, enabled = !compressing) {
                    Text("算了", fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun ErrorBar(error: String, onDismiss: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(AppRadius.Medium),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("!", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(10.dp))
            Text(
                text = error,
                modifier = Modifier.weight(1f),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            TextButton(onClick = onDismiss) { Text("知道了", fontSize = 13.sp) }
        }
    }
}

/** 悬浮窗没开时提示一句：审批卡片要浮在当前应用上才能点。 */
@Composable
private fun OverlayBar(needsOverlay: Boolean, onOverlay: () -> Unit) {
    if (!needsOverlay) return

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Medium),
        border = cardBorderStroke(),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "开启悬浮窗后，确认卡片浮在当前应用上",
                modifier = Modifier.weight(1f),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onOverlay) { Text("去开启", fontSize = 12.sp) }
        }
    }
}

/** 群聊 @ 成员：选中就把「@名字 」补进输入框。 */
@Composable
private fun MentionPicker(
    members: List<com.qiqi.agent.data.Bot>,
    onPick: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            "@ 谁",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        members.forEach { bot ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(AppRadius.Small))
                    .clickable { onPick(bot.name.ifBlank { "未命名" }) }
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BotAvatar(bot, 24.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    bot.name.ifBlank { "未命名" },
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 输入区：白色大圆角卡片，内含输入框、左侧加号、底部模型名与发送键。 */
@Composable
private fun Composer(
    state: ChatUiState,
    hazeState: dev.chrisbanes.haze.HazeState,
    onMenuOpenChange: (Boolean) -> Unit,
    onChange: (String) -> Unit,
    onSend: () -> Unit,
    onVoiceInput: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onClearQuote: () -> Unit,
    onPickConversation: (String) -> Unit,
    onDismissConversations: () -> Unit,
    onRemoveConversation: (String) -> Unit,
    onClearPlan: () -> Unit,
    onEditGoal: () -> Unit,
    onClearGoal: () -> Unit,
    onContext: () -> Unit,
) {
    // 输入框自己持有一份 TextFieldState。旧的两个回调式重载（String / TextFieldValue）
    // 由 IME 拥有 composition，发送后外部清空时，输入法会把未上屏的组词再提交一遍，
    // 表现为「发出去的话又回到输入框」。缓冲区版把文本、选区、组词都放在可写的 state 里，
    // 外部清空能真正生效。
    val fieldState = remember(state.currentSessionId) { TextFieldState(state.input) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(state.quotePickerOpen) {
        if (state.quotePickerOpen) {
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }
    val outputTransformation = remember(state.referencedConversations) {
        OutputTransformation {
            val text = toString()
            val matches = state.referencedConversations.flatMap { ref ->
                Regex("(?<![\\p{L}\\p{N}_])${Regex.escape(ref.mention)}(?![A-Za-z0-9_-])")
                    .findAll(text).map { it.range to "@${ref.title}" }.toList()
            }
            for ((range, label) in matches.sortedByDescending { it.first.first }) {
                replace(range.first, range.last + 1, label)
            }
        }
    }

    // 刚发出去的文本与时间。输入法（搜狗 / 讯飞这类第三方中文键盘尤其明显）在文本被
    // 程序性清空后，可能把刚上屏的字当成未结束的组词再提交一遍；清空本身是对的，
    // 但那一帧之后文本又被写回来了。记住刚发的内容，短时间内原样回来就当回声丢掉。
    var sentText by remember { mutableStateOf("") }
    var sentAt by remember { mutableStateOf(0L) }

    val typedText = fieldState.text.toString()
    val mentionOpen = state.groupMembers.isNotEmpty() && typedText.endsWith("@")
    fun insertMention(name: String) {
        val at = typedText.lastIndexOf('@')
        val next = typedText.substring(0, at.coerceAtLeast(0)) + "@$name "
        fieldState.setTextAndPlaceCursorAtEnd(next)
        onChange(next)
        onDismissConversations()
    }

    // 外部改动（发送清空、重试回填、技能插入）同步进输入框
    LaunchedEffect(state.input) {
        if (fieldState.text.toString() != state.input) {
            fieldState.setTextAndPlaceCursorAtEnd(state.input)
        }
    }

    // 输入框改动同步回 ViewModel
    LaunchedEffect(fieldState) {
        snapshotFlow { fieldState.text.toString() }.collect { text ->
            val echo = text.isNotEmpty() &&
                text.trim() == sentText.trim() &&
                SystemClock.uptimeMillis() - sentAt < ECHO_WINDOW_MS
            if (echo) {
                fieldState.clearText()
            } else {
                // 用户真的敲了新内容，旧的回声目标作废
                if (text.isNotEmpty()) sentText = ""
                onChange(text)
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        if (state.quotePickerOpen) {
            ConversationMentionPicker(
                state = state,
                onPick = onPickConversation,
                onPickMember = { insertMention(it) },
                onDismiss = onDismissConversations,
            )
            Spacer(Modifier.height(8.dp))
        } else if (mentionOpen) {
            MentionPicker(members = state.groupMembers, onPick = { insertMention(it) })
            Spacer(Modifier.height(8.dp))
        }
        // 输入栏固定实心：键盘弹出时背景区域被压缩，玻璃会退化成全透明，
        // 正文直接透上来就看不清字了。BotHub 的输入栏也是实心。
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .solidPanel(corner = AppRadius.XLarge, elevation = 6.dp)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
                ComposerChips(
                    state = state,
                    onRemoveAttachment = onRemoveAttachment,
                    onClearQuote = onClearQuote,
                    onRemoveConversation = onRemoveConversation,
                    onEditGoal = onEditGoal,
                    onClearGoal = onClearGoal,
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 「+」与「计划」放在面板内部左侧，与输入框同一行，
                    // 不再竖排在面板外面（竖排会把面板挤窄、底部也对不齐）
                    CircleButton(onClick = { onMenuOpenChange(true) }, size = 32.dp) {
                        QiIcon(QiIcon.Plus, size = 17.dp, color = MaterialTheme.colorScheme.onSurface)
                    }
                    Spacer(Modifier.width(4.dp))
                    PlanModeButton(active = state.planMode, onClick = onClearPlan, insidePanel = true)
                    Spacer(Modifier.width(8.dp))

                    Box(modifier = Modifier.weight(1f)) {
                        if (fieldState.text.isEmpty()) {
                            Text(
                                "输入消息…",
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        BasicTextField(
                            state = fieldState,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 22.dp, max = 120.dp)
                                .focusRequester(focusRequester),
                            textStyle = LocalTextStyle.current.copy(
                                fontSize = 15.sp,
                                lineHeight = 22.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                            outputTransformation = outputTransformation,
                            lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.MultiLine(
                                minHeightInLines = 1,
                                maxHeightInLines = 6,
                            ),
                        )
                    }

                    Spacer(Modifier.width(6.dp))

                    // 输入栏最右端默认不占位：有内容才出现发送键，空着又在跑才换成停止。
                    // 发送时先把输入框当前文本推回 ViewModel：snapshotFlow 是异步收集的，
                    // 刚打完字立刻点发送时 state.input 可能还差一帧。
                    val typed = fieldState.text.toString()
                    val hasContent = typed.isNotBlank() || state.attachments.isNotEmpty() ||
                        ConversationReferences.active(typed, state.referencedConversations).isNotEmpty()
                    val canSend = hasContent && !state.preparingSend

                    if (!hasContent && !state.preparingSend && !state.voiceCallActive && !state.voiceRecognitionActive) {
                        CircleButton(onClick = onVoiceInput, size = 34.dp) {
                            QiIcon(QiIcon.Mic, size = 17.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    // 输入栏右侧常驻上下文圆环：空输入时只有它，有内容时和发送键并排。
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onContext),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (state.currentSessionId == null) TempChatRing(state.tempChat)
                        else ContextRing(state.contextUsage?.ratio ?: 0f)
                    }

                    // 有内容才出现发送键（准备发送时同一位置显示进度）
                    if (canSend || state.preparingSend) {
                        Spacer(Modifier.width(4.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.onSurface,
                            shape = CircleShape,
                            modifier = Modifier
                                .size(36.dp)
                                .clickable(enabled = canSend) {
                                    onChange(typed)
                                    sentText = typed
                                    sentAt = SystemClock.uptimeMillis()
                                    onSend()
                                    // 不等 LaunchedEffect 下一帧，直接在点击里清空缓冲区，
                                    // 让输入法立即收到「文本已空」，不再把未上屏的组词提交回来
                                    fieldState.clearText()
                                },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (state.preparingSend) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        strokeWidth = 1.5.dp,
                                    )
                                } else {
                                    QiIcon(
                                        QiIcon.ArrowUp,
                                        size = 19.dp,
                                        color = MaterialTheme.colorScheme.surface,
                                        stroke = 2.dp,
                                    )
                                }
                            }
                        }
                    }
                }
        }
    }
}

/** 待发送附件、引用与计划模式 / 目标。横向滚动，多了也不撑高输入框。 */
@Composable
private fun ComposerChips(
    state: ChatUiState,
    onRemoveAttachment: (String) -> Unit,
    onClearQuote: () -> Unit,
    onRemoveConversation: (String) -> Unit,
    onEditGoal: () -> Unit,
    onClearGoal: () -> Unit,
) {
    val goal = state.goal
    val quote = state.quote
    val conversationRefs = ConversationReferences.active(state.input, state.referencedConversations)
    if (state.attachments.isEmpty() && quote == null && conversationRefs.isEmpty() && goal == null) return

    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .horizontalScroll(screenScroll("ChatScreen.kt:3")),
    ) {
        state.attachments.forEach { attachment ->
            AttachmentChip(attachment = attachment, onRemove = { onRemoveAttachment(attachment.id) })
        }
        if (quote != null) {
            ComposerChip(label = "引用：${quote.text}", onRemove = onClearQuote)
        }
        conversationRefs.forEach { ref ->
            ComposerChip(label = "@${ref.title}", onRemove = { onRemoveConversation(ref.sessionId) })
        }
        if (goal != null) {
            ComposerChip(label = "目标：$goal", onClick = onEditGoal, onRemove = onClearGoal)
        }
    }
}

@Composable
private fun AttachmentChip(attachment: PendingAttachment, onRemove: () -> Unit) {
    val thumbnail = remember(attachment.path) {
        if (!attachment.isImage) return@remember null
        runCatching {
            android.graphics.BitmapFactory.decodeFile(
                attachment.path,
                android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 },
            )?.asImageBitmap()
        }.getOrNull()
    }

    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(AppRadius.Small),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 4.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        ) {
            if (thumbnail != null) {
                Image(
                    bitmap = thumbnail,
                    contentDescription = attachment.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(26.dp).clip(RoundedCornerShape(AppRadius.Tiny)),
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(AppRadius.Tiny))
                        .background(MaterialTheme.colorScheme.surface),
                ) {
                    Text(
                        attachment.extensionLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.width(6.dp))

            Text(
                attachment.name,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 110.dp),
            )

            Spacer(Modifier.width(4.dp))

            Text(
                "×",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.clickable(onClick = onRemove).padding(horizontal = 2.dp),
            )
        }
    }
}

@Composable
private fun ComposerChip(
    label: String,
    onClick: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(AppRadius.Small),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Text(
                label,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .widthIn(max = 160.dp)
                    .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
            )
            if (onRemove != null) {
                Spacer(Modifier.width(4.dp))
                Text(
                    "×",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.clickable(onClick = onRemove).padding(horizontal = 2.dp),
                )
            }
        }
    }
}

/** 目标对话框。清空文本并确认等于取消目标。 */
@Composable
private fun GoalDialog(initial: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(AppRadius.Large),
        title = { Text("本会话目标", fontSize = 17.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(
                    "目标会写进系统提示，七七每轮都按它推进。清空并确认就是取消目标。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shape = RoundedCornerShape(AppRadius.Medium),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        textStyle = LocalTextStyle.current.copy(
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 72.dp)
                            .padding(12.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/**
 * 聊天背景图。没设图时什么都不画，保持原来的纯色底。
 *
 * 图片铺满整页但压在消息下面；遮罩与模糊都在这里应用，
 * 因为它们是「背景怎么显示」的事，和具体消息无关。
 */
@Composable
private fun ChatBackground(appearance: com.qiqi.agent.data.AppearanceSettings) {
    if (appearance.backgroundImage.isEmpty()) return

    val bitmap = remember(appearance.backgroundImage) {
        val file = java.io.File(appearance.backgroundImage)
        if (!file.isFile) return@remember null
        runCatching {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(file.absolutePath, bounds)
            val sample = if (bounds.outWidth > 1080) 2 else 1
            android.graphics.BitmapFactory.decodeFile(
                file.absolutePath,
                android.graphics.BitmapFactory.Options().apply { inSampleSize = sample },
            )?.asImageBitmap()
        }.getOrNull()
    } ?: return

    androidx.compose.foundation.Image(
        bitmap = bitmap,
        contentDescription = null,
        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (appearance.backgroundBlur > 0f) {
                    Modifier.blur(appearance.backgroundBlur.dp)
                } else Modifier
            ),
    )
    if (appearance.backgroundDim > 0f) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = appearance.backgroundDim)),
        )
    }
}

@Composable
private fun BlackPill(label: String, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.primary,
        shape = CircleShape,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
        )
    }
}

/**
 * 屏幕交接卡：模型遇到密码/验证码/支付时把屏幕交给用户，
 * 用户亲自完成操作后点「完成了」交还。
 */
@Composable
private fun HandOverCard(
    handOver: PendingHandOver,
    onComplete: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("该你了", fontWeight = FontWeight.SemiBold) },
        text = {
            Column {
                Text("七七需要你亲自完成这一步：", fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                Text(handOver.toolLabel(), fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = handOver.arguments.take(300),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "请直接在当前应用中输入密码、验证码或完成支付。完成后回到七七点「完成了」。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = onCancel) { Text("取消任务") }
                TextButton(onClick = onComplete) { Text("完成了") }
            }
        },
    )
}

private fun PendingHandOver.toolLabel(): String = when (toolName) {
    "tap_mark", "tap" -> "点击屏幕"
    "input_text" -> "输入内容"
    "shell" -> "执行命令"
    else -> toolName
}

@Composable
private fun ApprovalDialog(approval: PendingApproval, onDecision: (ApprovalDecision) -> Unit) {
    Dialog(
        onDismissRequest = { onDecision(ApprovalDecision.DENY) },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { onDecision(ApprovalDecision.DENY) },
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .shadow(20.dp, RoundedCornerShape(topStart = AppRadius.Large, topEnd = AppRadius.Large), clip = false)
                    .clip(RoundedCornerShape(topStart = AppRadius.Large, topEnd = AppRadius.Large))
                    .background(MaterialTheme.colorScheme.surface)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(36.dp)
                        .height(4.dp)
                        .background(
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                            RoundedCornerShape(50),
                        ),
                )
                Spacer(Modifier.height(12.dp))
                ApprovalBody(approval)
                Spacer(Modifier.height(16.dp))
                ApprovalActions(approval, onDecision)
            }
        }
    }
}

/** 把 data:image/...;base64,xxx 解码成 Bitmap。解码失败返回 null，不崩界面。 */
private fun decodeDataUrl(dataUrl: String): android.graphics.Bitmap? = runCatching {
    val base64 = dataUrl.substringAfter("base64,", "")
    if (base64.isEmpty()) return null
    val bytes = android.util.Base64.decode(base64, android.util.Base64.DEFAULT)
    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}.getOrNull()

/** 一次性提示条，2 秒后自动消失。 */
@Composable
private fun ToastBar(text: String, onDismiss: () -> Unit) {
    LaunchedEffect(text) {
        kotlinx.coroutines.delay(1800)
        onDismiss()
    }
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(
            color = MaterialTheme.colorScheme.primary,
            shape = RoundedCornerShape(50),
            modifier = Modifier.padding(vertical = 6.dp),
        ) {
            Text(
                text = text,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

/** Bot 的 SOUL.md / MEMORY.md 修改时间；文件不存在时给 0，卡片上就不显示日期。 */
private fun botFileStamp(viewModel: ChatViewModel, botId: String, soul: Boolean): Long {
    val context = viewModel.getApplication<android.app.Application>()
    val file = if (soul) com.qiqi.agent.data.BotFiles.soul(context, botId)
    else com.qiqi.agent.data.BotFiles.memory(context, botId)
    return if (file.exists()) file.lastModified() else 0L
}

/** 发送后多久内把原样回来的文本当成输入法回声。 */
private const val ECHO_WINDOW_MS = 800L
