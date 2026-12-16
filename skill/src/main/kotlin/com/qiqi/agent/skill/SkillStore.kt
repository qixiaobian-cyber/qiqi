package com.qiqi.agent.skill

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 技能仓库：磁盘上的目录扫描与安装。
 *
 * 「文件即配置」——技能就是 `<skillsRoot>/<id>/SKILL.md`，用户可以用任何编辑器改，
 * 也可以从 GitHub 或 ZIP 装。应用只负责扫描和读取，不维护额外的元数据。
 */
class SkillStore(private val root: File) {

    private val prefsFile = File(root, ".disabled")

    init {
        if (!root.exists()) root.mkdirs()
    }

    /** 停用的技能 id。存成一个文件而不是给每个技能加元数据，技能目录保持可整目录拷走。 */
    fun disabledIds(): Set<String> =
        runCatching { prefsFile.readLines().map { it.trim() }.filter { it.isNotEmpty() }.toSet() }
            .getOrElse { emptySet() }

    fun setEnabled(id: String, enabled: Boolean) {
        val current = disabledIds().toMutableSet()
        if (enabled) current.remove(id) else current.add(id)
        prefsFile.writeText(current.joinToString("\n"))
    }

    /** 扫描所有技能目录。解析失败的目录跳过，不影响其他技能。 */
    fun list(): List<Skill> {
        val disabled = disabledIds()
        val dirs = root.listFiles { file -> file.isDirectory } ?: return emptyList()
        return dirs.mapNotNull { dir -> load(dir) }
            .map { it.copy(enabled = it.id !in disabled) }
            .sortedBy { it.name }
    }

    fun load(dir: File): Skill? {
        val skillFile = File(dir, "SKILL.md")
        if (!skillFile.exists()) return null
        val content = runCatching { skillFile.readText() }.getOrNull() ?: return null
        val parsed = SkillParser.parse(content, dir.name) ?: return null
        return Skill(
            id = dir.name,
            name = parsed.name,
            description = parsed.description,
            body = parsed.body,
            directory = dir,
        )
    }

    fun find(id: String): Skill? = list().firstOrNull { it.id == id }

    /**
     * 从 ZIP 安装。返回安装的技能 id 列表。
     *
     * 支持两种包结构：根目录直接是 SKILL.md，或外面套一层目录
     * （GitHub 下载的 zip 通常是这样）。
     */
    fun installZip(zipFile: File, pathPrefix: String? = null): Result<List<String>> = runCatching {
        val temp = File(root, ".importing-${System.currentTimeMillis()}")
        temp.mkdirs()
        try {
            extract(zipFile, temp)
            val installed = mutableListOf<String>()

            // 找所有 SKILL.md，其所在目录即为技能根
            val skillFiles = temp.walkTopDown()
                .filter { it.isFile && it.name == "SKILL.md" }
                .filter { pathPrefix.isNullOrBlank() || it.relativeTo(temp).path.startsWith(pathPrefix.trim('/')) }
                .toList()

            if (skillFiles.isEmpty()) {
                throw IllegalArgumentException(
                    if (pathPrefix.isNullOrBlank()) "压缩包里没有找到 SKILL.md"
                    else "压缩包里 $pathPrefix 下没有找到 SKILL.md"
                )
            }

            skillFiles.forEach { file ->
                val sourceDir = file.parentFile
                val id = sourceDir.name.takeIf { it.isNotBlank() && it != temp.name }
                    ?: "skill-${System.currentTimeMillis()}"
                val target = File(root, id)
                if (target.exists()) target.deleteRecursively()
                sourceDir.copyRecursively(target, overwrite = true)
                installed += id
            }
            installed
        } finally {
            temp.deleteRecursively()
        }
    }

    /**
     * 只读 ZIP 里的技能，不安装。返回 技能 id → SKILL.md 内容。
     *
     * 「检查更新」靠它比对内容：下载新包后逐字对比，没变就不用覆盖用户的目录。
     */
    fun inspectZip(zipFile: File, pathPrefix: String? = null): Result<Map<String, String>> = runCatching {
        val temp = File(root, ".inspecting-${System.currentTimeMillis()}")
        temp.mkdirs()
        try {
            extract(zipFile, temp)
            temp.walkTopDown()
                .filter { it.isFile && it.name == "SKILL.md" }
                .filter { pathPrefix.isNullOrBlank() || it.relativeTo(temp).path.startsWith(pathPrefix.trim('/')) }
                .associate { file ->
                    val id = file.parentFile.name
                    id to file.readText()
                }
        } finally {
            temp.deleteRecursively()
        }
    }

    /**
     * 把技能打成 ZIP，每个技能一个顶层目录，与 [installZip] 的输入格式一致。
     *
     * ids 为空时导出全部；返回实际写出的技能 id。
     */
    fun exportZip(outFile: File, ids: List<String> = emptyList()): Result<List<String>> = runCatching {
        val targets = if (ids.isEmpty()) list() else ids.mapNotNull { find(it) }
        if (targets.isEmpty()) throw IllegalArgumentException("没有可导出的技能")

        outFile.parentFile?.mkdirs()
        ZipOutputStream(outFile.outputStream().buffered()).use { zip ->
            targets.forEach { skill ->
                val base = skill.directory.toPath()
                val files = skill.directory.walkTopDown()
                    .filter { it.isFile && it.name != SOURCE_FILE }
                    .toList()
                files.forEach { file ->
                    val relative = base.relativize(file.toPath()).toString().replace(File.separatorChar, '/')
                    zip.putNextEntry(ZipEntry("${skill.id}/$relative"))
                    file.inputStream().buffered().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        targets.map { it.id }
    }

    /** 记下技能来自哪个地址，供「检查更新」重下。 */
    fun setSource(id: String, url: String) {
        val dir = File(root, id)
        if (!dir.exists()) return
        File(dir, SOURCE_FILE).writeText(url.trim())
    }

    /** 有来源地址的技能：id → 地址。 */
    fun sources(): Map<String, String> {
        val dirs = root.listFiles { file -> file.isDirectory } ?: return emptyMap()
        return dirs.mapNotNull { dir ->
            val file = File(dir, SOURCE_FILE)
            if (!file.isFile) return@mapNotNull null
            val url = runCatching { file.readText().trim() }.getOrNull().orEmpty()
            if (url.isEmpty()) null else dir.name to url
        }.toMap()
    }

    fun uninstall(id: String): Boolean {
        val dir = File(root, id)
        if (!dir.exists()) return false
        val removed = dir.deleteRecursively()
        if (removed) setEnabled(id, true)
        return removed
    }

    /**
     * 直接用一份 SKILL.md 文本安装。
     *
     * 用户从网页复制一段技能内容时走这条路，不必先打成 zip。
     * 目录名用技能名归一下，避开路径分隔符与奇怪字符。
     */
    fun installText(content: String, fallbackName: String = "skill"): Result<String> = runCatching {
        val parsed = SkillParser.parse(content, fallbackName)
            ?: throw IllegalArgumentException("内容不是有效的 SKILL.md")
        if (parsed.name.isBlank()) throw IllegalArgumentException("技能缺少 name")

        val id = sanitizeId(parsed.name, fallbackName)
        val target = File(root, id)
        if (target.exists()) target.deleteRecursively()
        target.mkdirs()
        File(target, "SKILL.md").writeText(content)
        setEnabled(id, true)
        id
    }

    private fun sanitizeId(name: String, fallback: String): String {
        val cleaned = name.lowercase()
            .map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '-' }
            .joinToString("")
            .trim('-', '_')
            .take(48)
        return cleaned.ifBlank { "skill-${System.currentTimeMillis()}" }
            .ifBlank { fallback }
    }

    private fun extract(zip: File, target: File) {
        ZipInputStream(zip.inputStream().buffered()).use { input ->
            var entry = input.nextEntry
            while (entry != null) {
                // 防 zip slip：条目路径不得逃出目标目录
                val outFile = File(target, entry.name)
                if (!outFile.canonicalPath.startsWith(target.canonicalPath)) {
                    throw SecurityException("压缩包包含越界路径：${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    outFile.outputStream().buffered().use { output -> input.copyTo(output) }
                }
                input.closeEntry()
                entry = input.nextEntry
            }
        }
    }

    /**
     * 生成注入系统提示的技能索引。
     *
     * 只列名称与描述——正文可能很长，全部塞进提示会挤占上下文。
     * 模型需要细节时用 read_skill 工具按需读取。
     */
    private companion object {
        /** 记录来源地址的文件名。用点开头，与 .disabled 一起被导出跳过。 */
        const val SOURCE_FILE = ".source"
    }

    fun promptIndex(): String {
        val skills = list().filter { it.enabled }
        if (skills.isEmpty()) return ""
        return buildString {
            appendLine("可用技能（需要细节时用 read_skill 读取正文）：")
            skills.forEach { appendLine(it.toPromptEntry()) }
        }
    }
}
