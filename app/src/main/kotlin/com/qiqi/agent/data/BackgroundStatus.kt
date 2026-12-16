package com.qiqi.agent.data

import android.Manifest
import android.app.AlarmManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** 后台运行的三项基础权限。 */
data class BackgroundStatus(
    val notifications: Boolean = false,
    val exactAlarms: Boolean = false,
    val batteryUnrestricted: Boolean = false,
) {
    val readyCount: Int
        get() = listOf(notifications, exactAlarms, batteryUnrestricted).count { it }

    val allReady: Boolean get() = readyCount == SIZE

    val summary: String
        get() = when (readyCount) {
            SIZE -> "基础项已完成"
            0 -> "三项都还没开"
            else -> "已完成 $readyCount/$SIZE 项"
        }

    companion object {
        const val SIZE = 3
    }
}

/**
 * 后台存活相关权限的探测与跳转。
 *
 * 只做 Android 原生那三项：通知、精确定时、电池优化。厂商的自启动与后台联网
 * 没有统一接口，只能给出入口让用户自己去点。
 */
object BackgroundProbe {

    fun detect(context: Context): BackgroundStatus {
        val notifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

        val alarms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
        } else {
            true
        }

        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val battery = power.isIgnoringBatteryOptimizations(context.packageName)

        return BackgroundStatus(notifications, alarms, battery)
    }

    /** 厂商名 + 机型，例如 OnePlus PKG110。 */
    fun deviceName(): String {
        val maker = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model = Build.MODEL
        return if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model"
    }

    fun openAppDetails(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun openNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure { openAppDetails(context) }
    }

    fun requestExactAlarms(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            openAppDetails(context)
            return
        }
        val intent = Intent(
            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
            Uri.fromParts("package", context.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure { openAppDetails(context) }
    }

    fun requestIgnoreBattery(context: Context) {
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.fromParts("package", context.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }

    /**
     * 打开厂商的自启动管理页。找不到任何已知入口时退到应用详情，
     * 用户还能从那里继续点进后台权限。
     */
    fun openAutoStart(context: Context) {
        val manager = context.packageManager
        AUTO_START_ENTRIES.forEach { flat ->
            val component = ComponentName.unflattenFromString(flat) ?: return@forEach
            val intent = Intent().setComponent(component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.resolveActivity(manager) == null) return@forEach
            val opened = runCatching { context.startActivity(intent); true }.getOrDefault(false)
            if (opened) return
        }
        openAppDetails(context)
    }

    private val AUTO_START_ENTRIES = listOf(
        "com.miui.securitycenter/com.miui.permcenter.autostart.AutoStartManagementActivity",
        "com.huawei.systemmanager/.startupmgr.ui.StartupNormalAppListActivity",
        "com.hihonor.systemmanager/.startupmgr.ui.StartupNormalAppListActivity",
        "com.coloros.safecenter/.permission.startup.StartupAppListActivity",
        "com.oppo.safe/.permission.startup.StartupAppListActivity",
        "com.vivo.permissionmanager/.activity.BgStartUpManagerActivity",
        "com.iqoo.secure/.safeguard.PurviewTabActivity",
        "com.meizu.safe/.permission.SmartBGActivity",
        "com.samsung.android.lool/.activity.SmActivity",
        "com.letv.android.letvsafe/.AutobootManageActivity",
    )
}
