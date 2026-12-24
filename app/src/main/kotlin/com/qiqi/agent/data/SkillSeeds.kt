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
            if (!dir.exists()) copy(context, "$ASSET_ROOT/$id", dir, overwrite = false)
            done += id
        }
        migrateBuiltinMusic(context, root, prefs)
        prefs.edit().putStringSet(KEY_SEEDED, done).apply()
        seedMusicRuntime(context)
    }

    /**
     * v1.1.0 的内置 music 技能把沙箱当宿主文件系统，还让模型逐条装依赖，
     * 实际会一直报错并绕圈。只把仍是随包内置旧版（未改成用户自定义）的 SKILL.md
     * 覆盖为 v2；用户自己改过的技能不覆盖。
     */
    private fun migrateBuiltinMusic(context: Context, root: File, prefs: android.content.SharedPreferences) {
        val key = "music_skill_v2"
        if (prefs.getBoolean(key, false)) return
        prefs.edit().putBoolean(key, true).apply()

        val dir = File(root, "music")
        val skill = File(dir, "SKILL.md")
        val isOldBuiltin = !skill.exists() ||
            runCatching { skill.readText() }
                .getOrDefault("")
                .contains("沙箱里：脚本与输出都放在 /root") ||
            runCatching { skill.readText() }
                .getOrDefault("")
                .contains("**沙箱才是执行环境**")

        if (!dir.exists() || isOldBuiltin) {
            copy(context, "$ASSET_ROOT/music", dir, overwrite = true)
        }
    }

    /**
     * 把 music 的运行时脚本放进沙箱 home。沙箱里 /root 就是这里的 home，
     * 脚本可直接用，不需要模型再执行宿主路径拷贝。
     */
    private fun seedMusicRuntime(context: Context) {
        val home = File(context.filesDir, "sandbox/home").apply { mkdirs() }
        runCatching { copyAsset(context, "$ASSET_ROOT/music/scripts/music.py", File(home, "music.py"), overwrite = true) }
        runCatching { copyAsset(context, "$ASSET_ROOT/music/scripts/setup.sh", File(home, "music-setup.sh"), overwrite = true) }
    }

    private fun copy(context: Context, assetPath: String, target: File, overwrite: Boolean): Boolean {
        val children = context.assets.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            target.parentFile?.mkdirs()
            if (target.exists() && !overwrite) return true
            return runCatching {
                context.assets.open(assetPath).use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
                true
            }.getOrDefault(false)
        }
        target.mkdirs()
        return children.map { copy(context, "$assetPath/$it", File(target, it), overwrite) }.any { it }
    }

    private fun copyAsset(context: Context, assetPath: String, target: File, overwrite: Boolean): Boolean {
        target.parentFile?.mkdirs()
        if (target.exists() && !overwrite) return true
        return runCatching {
            context.assets.open(assetPath).use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
            true
        }.getOrDefault(false)
    }
}
