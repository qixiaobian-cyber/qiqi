package com.qiqi.agent.device

/**
 * 设备操控的能力等级。
 *
 * 阶梯而不是开关：上层可用时优先用上层（API 直连最稳），不可用时逐级下降。
 * 降级必须是显式的——调用方要能告诉用户「哪一级没开、怎么开」。
 */
enum class ControlTier {
    /** 无障碍服务：节点树 + 手势 + 截图（API 30+）。 */
    ACCESSIBILITY,

    /** Shizuku：ADB 级权限，可 screencap / input / am，绕过无障碍的限制。 */
    SHIZUKU,

    /** 两者都不可用。 */
    NONE,
}

/** 当前设备的实际能力。用于向模型声明可用工具，也用于界面提示。 */
data class DeviceCapabilities(
    val accessibilityEnabled: Boolean = false,
    /** API 30+ 才能用 AccessibilityService.takeScreenshot()。 */
    val canTakeScreenshot: Boolean = false,
    val shizukuAvailable: Boolean = false,
    val shizukuGranted: Boolean = false,
    val screenWidth: Int = 0,
    val screenHeight: Int = 0,
    /** 日历读写权限是否都拿到了；没有就不给日历工具。 */
    val calendarReady: Boolean = false,
    /** 使用情况访问权限是否已授予。 */
    val usageAccessReady: Boolean = false,
) {
    val tier: ControlTier
        get() = when {
            accessibilityEnabled -> ControlTier.ACCESSIBILITY
            shizukuAvailable && shizukuGranted -> ControlTier.SHIZUKU
            else -> ControlTier.NONE
        }

    val canControlScreen: Boolean get() = tier != ControlTier.NONE

    /** 为什么不能用，直接给用户看的文案。 */
    fun explainUnavailable(): String = when {
        canControlScreen -> ""
        shizukuAvailable && !shizukuGranted ->
            "Shizuku 已安装但未授权，请打开 Shizuku 应用授予七七权限"
        else ->
            "需要开启无障碍服务才能操控手机：设置 → 无障碍 → 已下载的应用 → 七七"
    }
}
