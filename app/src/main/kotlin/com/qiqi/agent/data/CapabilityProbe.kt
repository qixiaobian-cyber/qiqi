package com.qiqi.agent.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.WindowManager
import com.qiqi.agent.device.DeviceCapabilities
import com.qiqi.agent.device.QiQiAccessibilityService

/** 探测设备能力，并给出跳转到对应系统设置页的入口。 */
object CapabilityProbe {

    fun detect(context: Context): DeviceCapabilities {
        val accessibilityEnabled = isAccessibilityEnabled(context)
        val metrics = screenSize(context)
        return DeviceCapabilities(
            accessibilityEnabled = accessibilityEnabled,
            canTakeScreenshot = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R,
            shizukuAvailable = false,
            shizukuGranted = false,
            screenWidth = metrics.first,
            screenHeight = metrics.second,
            calendarReady = com.qiqi.agent.device.CalendarTools.ready(context),
            usageAccessReady = com.qiqi.agent.device.UsageAccess.canRead(context),
        )
    }

    /** 无障碍服务是否已启用（看系统设置里的授权列表，而不是服务是否在运行）。 */
    fun isAccessibilityEnabled(context: Context): Boolean {
        val expected = ComponentName(context, QiQiAccessibilityService::class.java)
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        return enabled.split(':').any { entry ->
            ComponentName.unflattenFromString(entry) == expected
        }
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    private fun screenSize(context: Context): Pair<Int, Int> {
        val manager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        manager.defaultDisplay.getRealMetrics(metrics)
        return metrics.widthPixels to metrics.heightPixels
    }
}
