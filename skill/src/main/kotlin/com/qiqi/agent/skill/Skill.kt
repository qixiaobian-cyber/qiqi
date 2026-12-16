package com.qiqi.agent.skill

import java.io.File

/**
 * 一个技能。目录结构：
 *
 * ```
 * <skill>/SKILL.md       必需，带 YAML frontmatter
 * <skill>/scripts/...    可选，技能自带的脚本
 * <skill>/references/... 可选，参考资料
 * ```
 */
data class Skill(
    val id: String,
    val name: String,
    val description: String,
    /** SKILL.md 里 frontmatter 之后的正文。 */
    val body: String,
    val directory: File,
    val enabled: Boolean = true,
) {
    /** 注入系统提示时用的文本：只放名称、描述与索引，正文按需加载。 */
    fun toPromptEntry(): String = "- $name：$description"
}

/**
 * SKILL.md 解析。
 *
 * 格式沿用 Agent Skills 约定：文件开头是 `---` 包起来的 YAML 子集，
 * 至少含 name 与 description，其后是 Markdown 正文。
 * 只实现需要的 YAML 子集（`key: value` 与简单列表），不引入 YAML 库。
 */
object SkillParser {

    private val FRONTMATTER = Regex("^---\\s*\\n(.*?)\\n---\\s*\\n(.*)$", RegexOption.DOT_MATCHES_ALL)

    data class Parsed(
        val name: String,
        val description: String,
        val body: String,
        val extra: Map<String, String>,
    )

    /** 解析失败返回 null，调用方跳过该技能而不是崩溃。 */
    fun parse(content: String, fallbackName: String): Parsed? {
        val match = FRONTMATTER.find(content.trimStart())
            ?: return Parsed(
                name = fallbackName,
                description = content.lineSequence().firstOrNull { it.isNotBlank() }
                    ?.removePrefix("#")?.trim().orEmpty(),
                body = content,
                extra = emptyMap(),
            )

        val frontmatter = match.groupValues[1]
        val body = match.groupValues[2]
        val fields = mutableMapOf<String, String>()

        frontmatter.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
            val colon = trimmed.indexOf(':')
            if (colon <= 0) return@forEach
            val key = trimmed.substring(0, colon).trim()
            val value = trimmed.substring(colon + 1).trim()
                .removeSurrounding("\"")
                .removeSurrounding("'")
            fields[key] = value
        }

        val name = fields["name"]?.takeIf { it.isNotBlank() } ?: fallbackName
        val description = fields["description"].orEmpty()
        return Parsed(name, description, body.trim(), fields)
    }
}
