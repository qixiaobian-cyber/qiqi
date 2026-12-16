package com.qiqi.agent.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** 导出时勾选的项目。 */
data class BackupOptions(
    val chat: Boolean = true,
    val files: Boolean = true,
)

data class BackupResult(
    val files: Int,
    val bytes: Long,
)

/** 备份里的清单，恢复时先看它才知道这份包里有哪些东西。 */
@Serializable
data class BackupManifest(
    val app: String = "qiqi",
    val version: Int = 1,
    val createdAt: Long = 0L,
    val chat: Boolean = false,
    val files: Boolean = false,
    val entries: Int = 0,
)

/**
 * 备份与恢复。
 *
 * 一个 zip，里面就是 `filesDir` 下那几样东西的**原样副本**——没有私有格式：
 * 把 zip 解开就能看到 sessions 目录下的会话 JSON 本身，出问题时用户自己能查。
 *
 * 不备份的：`history.db`（可由会话重建）、缓存、日志。密钥不在文件里（走加密存储），
 * 所以换机恢复后需要重新填 API Key，这是故意的。
 */
class BackupManager(private val context: Context) {

    private val app = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** 写进包里的路径，都相对于 `filesDir`。 */
    private fun chatEntries(): List<File> = buildList {
        val sessions = File(app.filesDir, "sessions")
        addAll(sessions.listFiles { f -> f.isFile && f.name.endsWith(".json") }?.toList().orEmpty())
        listOf("groups.json", "bots.json", "favorites.json", "profile.json").forEach { name ->
            File(app.filesDir, name).takeIf { it.isFile }?.let { add(it) }
        }
        val bots = File(app.filesDir, "bots")
        bots.listFiles { f -> f.isDirectory }?.forEach { dir ->
            listOf("SOUL.md", "MEMORY.md").forEach { name ->
                File(dir, name).takeIf { it.isFile }?.let { add(it) }
            }
        }
        // 头像按 id 平铺在 bot-avatars/，用户头像在 profile/；不在 bots/ 下面
        File(app.filesDir, "bot-avatars")
            .listFiles { f -> f.isFile && f.name.endsWith(".jpg") }
            ?.let { addAll(it) }
        File(app.filesDir, "profile/avatar.jpg").takeIf { it.isFile }?.let { add(it) }
        val engine = File(app.filesDir, "memory-engine")
        addAll(engine.listFiles { f -> f.isFile && f.name.endsWith(".json") }?.toList().orEmpty())
    }

    private fun workspaceDir(): File = File(app.filesDir, "workspace")

    fun export(output: OutputStream, options: BackupOptions): BackupResult {
        var count = 0
        var bytes = 0L
        ZipOutputStream(output).use { zip ->
            // 清单先写：恢复端流式读取时第一眼就能判断这份包是不是七七的
            val pending = buildList {
                if (options.chat) addAll(chatEntries())
                if (options.files) addAll(workspaceDir().walkTopDown().filter { it.isFile }.toList())
            }
            val manifest = BackupManifest(
                createdAt = System.currentTimeMillis(),
                chat = options.chat,
                files = options.files,
                entries = pending.size,
            )
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(json.encodeToString(BackupManifest.serializer(), manifest).toByteArray())
            zip.closeEntry()

            pending.forEach { file ->
                val relative = file.relativeTo(app.filesDir).invariantSeparatorsPath
                zip.putNextEntry(ZipEntry(relative))
                val data = file.readBytes()
                zip.write(data)
                zip.closeEntry()
                count++
                bytes += data.size
            }
        }
        return BackupResult(count, bytes)
    }

    /**
     * 恢复。**覆盖同名文件**，不先清空目录——用户可能只想从包里补回几个会话。
     *
     * 返回写入了多少个文件；包里没有清单或不是七七的备份时抛异常，别把乱七八糟的 zip 灌进 filesDir。
     */
    fun import(input: InputStream): BackupResult {
        var count = 0
        var bytes = 0L
        var manifestSeen = false
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                val relative = entry.name.replace('\\', '/')
                if (relative == MANIFEST) {
                    // 清单存在即可，字段将来变了也不该让旧包恢复不了
                    zip.readBytes()
                    manifestSeen = true
                    continue
                }
                if (!allowed(relative)) continue
                val target = File(app.filesDir, relative)
                // 二次防护：解出来的真实路径必须还在 filesDir 里
                if (!target.canonicalPath.startsWith(app.filesDir.canonicalPath + File.separator)) continue
                target.parentFile?.mkdirs()
                target.outputStream().use { out -> zip.copyTo(out) }
                count++
                bytes += target.length()
            }
        }
        if (!manifestSeen) throw IllegalStateException("这不是七七的备份包（缺少 manifest.json）")
        if (count == 0) throw IllegalStateException("备份包里没有可恢复的内容")
        return BackupResult(count, bytes)
    }

    private fun allowed(relative: String): Boolean = BackupPaths.allowed(relative)

    companion object {
        const val MANIFEST = "manifest.json"
    }
}

/** 恢复时的路径白名单，单独拆出来便于单测。 */
object BackupPaths {

    /** 只接受这几类路径，避免把任意文件写进应用目录。 */
    fun allowed(relative: String): Boolean {
        if (relative.contains("..")) return false
        if (relative.startsWith("/")) return false
        return relative.startsWith("sessions/") ||
            relative.startsWith("bots/") ||
            relative.startsWith("bot-avatars/") ||
            relative.startsWith("profile/") ||
            relative.startsWith("memory-engine/") ||
            relative.startsWith("workspace/") ||
            relative in setOf("groups.json", "bots.json", "favorites.json", "profile.json")
    }
}
