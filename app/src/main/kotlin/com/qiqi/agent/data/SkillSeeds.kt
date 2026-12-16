package com.qiqi.agent.data

import android.content.Context
import java.io.File

/**
 * 随包内置的技能。
 *
 * 首次启动把 assets/skills 下的目录复制到 skills 根目录，之后完全归用户所有：
 * 复制过的 id 记在 prefs 里，用户删掉不会每次启动又冒出来；目录已存在则不覆盖，
 * 免得把用户改过的 SKILL.md 冲掉。
 */
object SkillSeeds {

    private const val PREFS = "qiqi_skills"
    private const val KEY_SEEDED = "seeded"
    private const val ASSET_ROOT = "skills"

    fun seed(context: Context, root: File = File(context.filesDir, "skills")) {
        val ids = context.assets.list(ASSET_ROOT).orEmpty()
        if (ids.isEmpty()) return

        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val done = prefs.getStringSet(KEY_SEEDED, emptySet()).orEmpty().toMutableSet()

        ids.forEach { id ->
            if (id in done) return@forEach
            val dir = File(root, id)
            if (!dir.exists()) copy(context, "$ASSET_ROOT/$id", dir)
            done += id
        }
        prefs.edit().putStringSet(KEY_SEEDED, done).apply()
    }

    private fun copy(context: Context, assetPath: String, target: File): Boolean {
        val children = context.assets.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            target.parentFile?.mkdirs()
            return runCatching {
                context.assets.open(assetPath).use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
                true
            }.getOrDefault(false)
        }
        target.mkdirs()
        return children.map { copy(context, "$assetPath/$it", File(target, it)) }.any { it }
    }
}
