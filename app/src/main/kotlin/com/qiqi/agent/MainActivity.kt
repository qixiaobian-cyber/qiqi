package com.qiqi.agent

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.qiqi.agent.task.TaskNotifier
import com.qiqi.agent.ui.ChatApp
import com.qiqi.agent.ui.ChatViewModel
import com.qiqi.agent.ui.theme.AppearanceHolder
import com.qiqi.agent.ui.theme.QiQiTheme

class MainActivity : ComponentActivity() {

    /** 点通知进来时要打开的会话，由 ChatApp 消费后清空。 */
    private var pendingSession by mutableStateOf<String?>(null)
    /** OAuth 回调：浏览器授权完成后重定向回来，code 在 Intent data 里。 */
    private var pendingOAuth by mutableStateOf<Pair<String, String>?>(null)

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** 日历是「系统日历」工具和读写日程的前提，一次把读与写都要到。 */
    private val calendarPermission =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            // 授权结果不在这里处理：下次进前台 CapabilityProbe 会重新探测，工具随之出现
        }

    /**
     * 技能安装：zip 交给 SkillStore 解包，单个 .md 直接当文本装。
     *
     * 用 SAF 而不是读文件路径：Android 10 起拿不到外部存储的绝对路径，
     * 而 OpenDocument 给的 Uri 可以直接开流，不需要额外权限。
     */
    private val pickSkillFile =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri == null) return@registerForActivityResult
            viewModelRef?.importSkillFile(uri)
        }

    /** 备份导出：CreateDocument 让用户自己挑保存位置，不需要存储权限。 */
    private val createBackupFile =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
            viewModelRef?.cancelBackupPicking()
            if (uri == null) return@registerForActivityResult
            viewModelRef?.writeBackup(uri)
        }

    private val openBackupFile =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            viewModelRef?.cancelBackupPicking()
            if (uri == null) return@registerForActivityResult
            viewModelRef?.readBackup(uri)
        }

    private var viewModelRef: ChatViewModel? = null
    private val oauthClient = com.qiqi.agent.mcp.OAuthClient(this)

    /** 选聊天背景图。只收图片，走系统 Photo Picker。 */
    private val pickBackground =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
            viewModelRef?.cancelBackgroundPicking()
            if (uri == null) return@registerForActivityResult
            viewModelRef?.setChatBackground(uri)
        }

    /** 选 Bot 形象自选视频。只收视频，具体格式/时长/大小由业务层校验。 */
    private val pickFaceClip =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            viewModelRef?.cancelFaceClipPicking()
            if (uri == null) return@registerForActivityResult
            viewModelRef?.acceptFaceClip(uri)
        }

    /** 选 Bot 头像图。走系统 Photo Picker。 */
    private val pickBotAvatar =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
            viewModelRef?.cancelBotAvatarPicking()
            if (uri == null) return@registerForActivityResult
            if (viewModelRef?.setBotAvatarForPicked(uri) != true) {
                viewModelRef?.setBotAvatarImage(uri)
            }
        }

    /** 选应用自己的头像图（设置页顶部那张卡片）。走系统 Photo Picker，和发照片同一套界面。 */
    private val pickProfileAvatar =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
            viewModelRef?.cancelProfileAvatarPicking()
            if (uri == null) return@registerForActivityResult
            viewModelRef?.setProfileAvatarImage(uri)
        }

    /** 选照片发给七七：走系统 Photo Picker（对应图一的「照片/图集」多选界面）。 */
    private val pickPhoto =
        registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(100)) { uris: List<Uri> ->
            viewModelRef?.cancelPhotoPicking()
            if (uris.isEmpty()) return@registerForActivityResult
            viewModelRef?.attachPhotos(uris)
        }

    /** 选任意文件当附件：不限定类型，模型自己判断能不能读。 */
    private val pickAttachment =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            viewModelRef?.cancelFilePicking()
            if (uri == null) return@registerForActivityResult
            viewModelRef?.attachFile(uri)
        }

    /** 相机写入的临时文件。系统相机要求先给一个可写的 Uri。 */
    private var cameraTarget: java.io.File? = null

    private val takePhoto =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { ok: Boolean ->
            val file = cameraTarget
            cameraTarget = null
            viewModelRef?.finishCameraShot(if (ok) file else null)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TaskNotifier.ensureChannel(this)
        pendingSession = intent?.getStringExtra(TaskNotifier.EXTRA_SESSION_ID)
        pendingOAuth = oauthClient.parseCallback(intent)
        askNotificationPermission()
        askCalendarPermission()

        setContent {
            // 外观设置存在进程单例里：主题要包住整棵树，而设置项存在 ViewModel，
            // 中间隔着 setContent，靠它把两者接起来。
            AppearanceHolder.init(applicationContext)
            val appearance by AppearanceHolder.state.collectAsStateWithLifecycle()

            QiQiTheme(settings = appearance) {
                val viewModel: ChatViewModel = viewModel()
                val state by viewModel.state.collectAsStateWithLifecycle()

                LaunchedEffect(viewModel) { viewModelRef = viewModel }
                LaunchedEffect(state.backupPicking) {
                    when (state.backupPicking) {
                        "export" -> createBackupFile.launch("qiqi-backup-${backupStamp()}.zip")
                        "import" -> openBackupFile.launch(arrayOf("application/zip", "*/*"))
                    }
                }

                LaunchedEffect(state.skillPicking) {
                    if (state.skillPicking) {
                        // 先收起标志再拉起选择器，否则用户取消后无法再次触发
                        viewModel.cancelSkillPicking()
                        pickSkillFile.launch(
                            arrayOf("application/zip", "text/markdown", "text/plain", "*/*"),
                        )
                    }
                }

                // 无障碍与悬浮窗权限只能在系统设置里授予，返回时必须重新探测，
                // 否则要手动点「刷新」——那一步不该由用户承担。
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            // Activity 的 onStop 比 ProcessLifecycleOwner 的 700ms 延迟更及时：
                            // 一按 Home 就把桌宠挂回，不用等
                            Lifecycle.Event.ON_START -> viewModel.onAppForeground()
                            Lifecycle.Event.ON_STOP -> viewModel.onAppBackground()
                            Lifecycle.Event.ON_RESUME -> viewModel.refreshCapabilities()
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                LaunchedEffect(state.backgroundPicking) {
                    if (state.backgroundPicking) {
                        pickBackground.launch(
                            androidx.activity.result.PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.ImageOnly,
                            ),
                        )
                    }
                }

                LaunchedEffect(state.avatarPicking) {
                    if (state.avatarPicking) {
                        pickBotAvatar.launch(
                            androidx.activity.result.PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.ImageOnly,
                            ),
                        )
                    }
                }

                LaunchedEffect(state.faceClipPicking) {
                    if (state.faceClipPicking) {
                        viewModel.cancelFaceClipPicking()
                        pickFaceClip.launch(arrayOf("video/mp4", "video/quicktime"))
                    }
                }

                LaunchedEffect(state.profileAvatarPicking) {
                    if (state.profileAvatarPicking) {
                        pickProfileAvatar.launch(
                            androidx.activity.result.PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.ImageOnly,
                            ),
                        )
                    }
                }

                LaunchedEffect(state.photoPicking) {
                    if (state.photoPicking) {
                        pickPhoto.launch(
                            androidx.activity.result.PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.ImageOnly,
                            ),
                        )
                    }
                }

                LaunchedEffect(state.filePicking) {
                    if (state.filePicking) {
                        // 不限定 MIME，并在首次打开时定位到设备存储根目录（对应图二的设备文件页）
                        pickAttachment.launch(arrayOf("*/*"))
                    }
                }

                LaunchedEffect(state.cameraPicking) {
                    if (state.cameraPicking) {
                        viewModel.cancelCameraPicking()
                        launchCamera()
                    }
                }

                // 从通知点进来时直接跳到任务产出的那条会话
                LaunchedEffect(pendingSession) {
                    pendingSession?.let { id ->
                        viewModel.openSession(id)
                        pendingSession = null
                    }
                }

                // 系统返回键：有上一页就退一页，在会话列表时交回系统（退出应用）
                BackHandler(enabled = state.canGoBack) {
                    // 浏览器面板里先退网页历史，退到头再离开面板
                    if (state.current == com.qiqi.agent.ui.Screen.Browser && state.browserPage.canGoBack) {
                        viewModel.browserGoBack()
                    } else {
                        viewModel.back()
                    }
                }

                ChatApp(viewModel, pendingOAuth)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingSession = intent.getStringExtra(TaskNotifier.EXTRA_SESSION_ID)
        pendingOAuth = oauthClient.parseCallback(intent)
    }

    /** 备份文件名里的时间戳：yyyyMMdd-HHmm，按天排序也不会乱。 */
    private fun backupStamp(): String =
        java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US)
            .format(java.util.Date())

    /** Android 13 起通知需要运行时授权，没有它就收不到任务提醒。 */
    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** 日历权限：拒绝过就不再反复弹，用户可以在系统设置里随时补上。 */
    private fun askCalendarPermission() {
        if (com.qiqi.agent.device.CalendarTools.ready(this)) return
        val prefs = getSharedPreferences("qiqi_permissions", MODE_PRIVATE)
        if (prefs.getBoolean(KEY_CALENDAR_ASKED, false)) return
        prefs.edit().putBoolean(KEY_CALENDAR_ASKED, true).apply()
        calendarPermission.launch(
            arrayOf(
                Manifest.permission.READ_CALENDAR,
                Manifest.permission.WRITE_CALENDAR,
            ),
        )
    }

    private companion object {
        const val KEY_CALENDAR_ASKED = "calendar_asked"
    }

    /**
     * 拍照。照片先落到缓存目录，拍完由 ViewModel 搬进工作区；
     * 不声明 CAMERA 权限：声明了却没授权反而会让系统相机报 SecurityException。
     */
    private fun launchCamera() {
        val dir = java.io.File(cacheDir, "camera").apply { mkdirs() }
        val file = java.io.File(dir, "shot-${System.currentTimeMillis()}.jpg")
        cameraTarget = file
        val uri = runCatching {
            androidx.core.content.FileProvider.getUriForFile(
                this,
                "$packageName.fileprovider",
                file,
            )
        }.getOrNull()
        if (uri == null) {
            cameraTarget = null
            viewModelRef?.showToast("无法创建照片文件")
            return
        }
        takePhoto.launch(uri)
    }
}
