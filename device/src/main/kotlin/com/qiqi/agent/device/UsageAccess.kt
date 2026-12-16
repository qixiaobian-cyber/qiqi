package com.qiqi.agent.device

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.provider.Settings
import java.util.Calendar

/** 一条「今天用了多久」。 */
data class AppUsage(
    val packageName: String,
    val label: String,
    val minutes: Long,
    val lastUsedAt: Long,
)

/**
 * 安卓的使用情况访问权限（病娇模式的数据源）。
 *
 * 这个权限不能弹窗申请，只能在系统设置里手动打开，所以全部操作都要先探测、
 * 没权限时给引导。
 */
object UsageAccess {

    /** 是否已授权。 */
    fun canRead(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val uid = Process.myUid()
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, uid, context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, uid, context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** 跳到系统的「使用情况访问」列表；部分机型还要再点一次本应用。 */
    fun openSettings(context: Context) {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /**
     * 今天各应用的前台时长，按分钟降序。
     *
     * 只统计今天零点以后、且确实在前台待过的应用；系统组件（没有启动入口的）
     * 也保留——用户问「我手机都干嘛了」时，微信、抖音、B 站之外的系统界面
     * 同样是答案的一部分。
     */
    fun today(context: Context, limit: Int = 10): List<AppUsage> {
        if (!canRead(context)) return emptyList()
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyList()
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val stats = runCatching {
            manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, System.currentTimeMillis())
        }.getOrNull().orEmpty()

        val pm = context.packageManager
        return stats.asSequence()
            .filter { it.totalTimeInForeground > 0 }
            .groupBy { it.packageName }
            .map { (pkg, list) ->
                val millis = list.sumOf { it.totalTimeInForeground }
                val last = list.maxOf { it.lastTimeUsed }
                AppUsage(
                    packageName = pkg,
                    label = runCatching {
                        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                    }.getOrDefault(pkg),
                    minutes = millis / 60_000L,
                    lastUsedAt = last,
                )
            }
            .filter { it.minutes > 0 }
            .sortedByDescending { it.minutes }
            .take(limit)
            .toList()
    }

    /** 给模型看的紧凑文本。 */
    fun describe(context: Context, limit: Int = 10): String {
        if (!canRead(context)) return "没有使用情况访问权限，无法读取今天的应用使用时长。"
        val rows = today(context, limit)
        if (rows.isEmpty()) return "今天还没有记录到应用使用时长。"
        return rows.joinToString("\n") { "${it.label} ${it.minutes} 分钟" }
    }
}
