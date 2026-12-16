package com.qiqi.agent.device

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo

/**
 * 已安装应用的查询与启动。
 *
 * 为什么要单独做：没有这个工具时，模型想打开「便签」只能按 Home 回桌面再去找图标，
 * 而桌面图标的位置每次都可能不同，于是变成「回桌面 → 找不到 → 再回桌面」的死循环。
 * 直接按应用名启动是唯一可靠的方式。
 */
class AppLauncher(private val context: Context) {

    data class AppInfo(
        val packageName: String,
        val label: String,
    )

    /** 所有可启动的应用，按名称排序。结果缓存，桌面很少变动。 */
    @Volatile
    private var cached: List<AppInfo> = emptyList()

    fun installedApps(refresh: Boolean = false): List<AppInfo> {
        if (!refresh && cached.isNotEmpty()) return cached
        val manager = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved: List<ResolveInfo> = manager.queryIntentActivities(
            intent,
            PackageManager.MATCH_ALL,
        )
        cached = resolved.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val label = info.loadLabel(manager)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
            AppInfo(pkg, label)
        }.distinctBy { it.packageName }.sortedBy { it.label }
        return cached
    }

    /**
     * 按名称或包名查找应用。
     *
     * 匹配顺序：包名精确 → 名称精确 → 名称忽略大小写精确 → 名称包含 → 反向包含。
     * 单字查询不做包含匹配：「相」会命中「相册」「相机」「相片」一堆无关应用，
     * 让模型选错，不如直接报找不到。
     */
    fun find(query: String): AppInfo? {
        val q = query.trim()
        if (q.isEmpty()) return null
        val apps = installedApps()

        apps.firstOrNull { it.packageName == q }?.let { return it }
        apps.firstOrNull { it.label == q }?.let { return it }
        apps.firstOrNull { it.label.equals(q, ignoreCase = true) }?.let { return it }

        // 短查询不参与模糊匹配，避免歧义命中
        if (q.length < MIN_FUZZY_LENGTH) return null

        apps.firstOrNull { it.label.contains(q, ignoreCase = true) }?.let { return it }
        apps.firstOrNull { it.packageName.contains(q, ignoreCase = true) }?.let { return it }
        apps.firstOrNull { q.contains(it.label, ignoreCase = true) && it.label.length >= MIN_FUZZY_LENGTH }
            ?.let { return it }
        return null
    }

    /** 名称相近的候选，用于查找失败时给模型可执行的建议。 */
    fun suggest(query: String, limit: Int = 5): List<AppInfo> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return installedApps()
            .filter { app ->
                app.label.contains(q, ignoreCase = true) ||
                    q.contains(app.label, ignoreCase = true) ||
                    app.label.any { ch -> q.contains(ch) }
            }
            .take(limit)
    }

    /** 启动应用。返回是否成功发出启动意图。 */
    fun launch(packageName: String): Boolean {
        val manager = context.packageManager
        val intent = manager.getLaunchIntentForPackage(packageName)
            ?: Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(packageName)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /** 模糊匹配的最小查询长度。短于这个长度只做精确匹配。 */
    private val MIN_FUZZY_LENGTH = 2

    /** 给模型看的应用清单，只列名称与包名，控制长度。 */
    fun describe(limit: Int = 120): String {
        val apps = installedApps()
        if (apps.isEmpty()) return "没有查询到可启动的应用。"
        val shown = apps.take(limit)
        return buildString {
            appendLine("已安装 ${apps.size} 个可启动应用：")
            shown.forEach { appendLine("- ${it.label} (${it.packageName})") }
            if (apps.size > limit) append("…还有 ${apps.size - limit} 个")
        }
    }
}
