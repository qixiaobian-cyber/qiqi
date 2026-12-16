package com.qiqi.agent.memory

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * 记忆的作用域。
 *
 * 四层，一层比一层窄：
 * - [GLOBAL] 应用级，跨 Bot 的公共偏好；
 * - [BOT] 某个 Bot 的长期记忆；它的各个对话共用这一层；
 * - [GROUP] 某个群聊的长期记忆；
 * - [CONVERSATION] 单个对话自己的记忆。
 *
 * 注入只带「当前对话 + 所属 Bot（或群）」，同 Bot 其它对话的记忆不会自动出现——
 * 想读要显式检索，这就是「一般不查阅，除非用户要求」的落点。
 */
sealed interface MemoryScope {
    val key: String

    data object Global : MemoryScope {
        override val key: String get() = "global"
    }

    data class Bot(val botId: String) : MemoryScope {
        override val key: String get() = "bot:$botId"
    }

    data class Group(val groupId: String) : MemoryScope {
        override val key: String get() = "group:$groupId"
    }

    data class Conversation(val sessionId: String) : MemoryScope {
        override val key: String get() = "conv:$sessionId"
    }

    companion object {
        fun of(key: String): MemoryScope? = when {
            key == "global" -> Global
            key.startsWith("bot:") -> Bot(key.removePrefix("bot:"))
            key.startsWith("group:") -> Group(key.removePrefix("group:"))
            key.startsWith("conv:") -> Conversation(key.removePrefix("conv:"))
            else -> null
        }
    }
}

/** 一条记忆。文本永远可读——不用向量，坏掉的记忆是看不见的债务。 */
@Serializable
data class MemoryItem(
    val id: String,
    val text: String,
    /** fact / preference / event / impression，只用于分类展示与提示词措辞。 */
    val kind: String = KIND_FACT,
    /** 1 容易忘、2 一般、3 重要（衰减更慢）。 */
    val heat: Int = 2,
    /** 谁说的/关于谁，可用于「这是小八的记忆」这类区分。 */
    val who: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    /** 最近一次被注入或检索到的时间，衰减从这一刻重新算。 */
    val lastAccessAt: Long = 0L,
    /** 被强化的次数（重复提到、重复写入）。 */
    val hits: Int = 0,
    /** 固定条目不看衰减，永远注入。 */
    val pinned: Boolean = false,
    /** 软删除：留痕便于回溯，不再注入与检索。 */
    val retired: Boolean = false,
    /** 来自哪个对话，便于用户点回去查证。 */
    val source: String = "",
) {
    companion object {
        const val KIND_FACT = "fact"
        const val KIND_PREFERENCE = "preference"
        const val KIND_EVENT = "event"
        const val KIND_IMPRESSION = "impression"

        val KINDS = listOf(KIND_FACT, KIND_PREFERENCE, KIND_EVENT, KIND_IMPRESSION)
    }
}

/** 检索结果：条目 + 分数 + 它在哪一层。 */
data class MemoryHit(
    val item: MemoryItem,
    val score: Double,
    val scope: MemoryScope,
)

/** 写入结果：新插入还是命中已有条目被强化。 */
data class RememberResult(val item: MemoryItem, val merged: Boolean)

/**
 * 本地记忆引擎。
 *
 * 设计取向借的是 dsh-memory-engine 那套：明文 JSON、遗忘曲线、关键词关联、可检索可改。
 * 但它没有向量库——**每条记忆都必须能被读懂**，检索靠关键词与中文二元组，
 * 搜不中时宁可搜不中，也不要给出一个解释不了的结果。
 */
class MemoryEngine(
    private val dir: File,
    private val now: () -> Long = { System.currentTimeMillis() },
) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    /** 每个作用域一个文件。文件名不能带冒号（Windows 与 SAF 都会出事），编码成 #。 */
    private fun fileOf(scope: MemoryScope): File =
        File(dir, scope.key.replace(':', '#').replace('/', '_') + ".json")

    private fun scopeOf(fileName: String): MemoryScope? =
        MemoryScope.of(fileName.removeSuffix(".json").replace('#', ':'))

    fun items(scope: MemoryScope, includeRetired: Boolean = false): List<MemoryItem> {
        val all = read(scope)
        return if (includeRetired) all else all.filterNot { it.retired }
    }

    /**
     * 记一条。
     *
     * 和已有条目太像（二元组 Jaccard ≥ [DEDUPE_THRESHOLD]）时不新增，而是强化旧条目：
     * 同一件事反复说，应该是「更牢」而不是「十条一样的」。
     */
    fun remember(
        scope: MemoryScope,
        text: String,
        kind: String = MemoryItem.KIND_FACT,
        heat: Int = 2,
        who: String = "",
        source: String = "",
        pinned: Boolean = false,
    ): RememberResult {
        val clean = text.trim()
        require(clean.isNotEmpty()) { "记忆内容不能为空" }
        if (containsSensitive(clean)) {
            throw IllegalArgumentException("这条内容包含密码/验证码/证件号这类信息，不写进记忆")
        }
        val timestamp = now()
        val current = read(scope)
        val similar = current
            .filterNot { it.retired }
            .map { it to similarity(it.text, clean) }
            .filter { it.second >= DEDUPE_THRESHOLD }
            .maxByOrNull { it.second }
            ?.first
        if (similar != null) {
            val merged = similar.copy(
                hits = similar.hits + 1,
                heat = max(similar.heat, heat.coerceIn(1, 3)),
                updatedAt = timestamp,
                lastAccessAt = timestamp,
                text = if (clean.length > similar.text.length) clean else similar.text,
                pinned = similar.pinned || pinned,
            )
            write(scope, current.map { if (it.id == merged.id) merged else it })
            return RememberResult(merged, merged = true)
        }

        val item = MemoryItem(
            id = UUID.randomUUID().toString().take(8),
            text = clean.take(MAX_TEXT),
            kind = kind.takeIf { it in MemoryItem.KINDS } ?: MemoryItem.KIND_FACT,
            heat = heat.coerceIn(1, 3),
            who = who.take(40),
            createdAt = timestamp,
            updatedAt = timestamp,
            lastAccessAt = timestamp,
            pinned = pinned,
            source = source,
        )
        write(scope, prune(current + item))
        return RememberResult(item, merged = false)
    }

    /**
     * 检索。
     *
     * [scopes] 可以给多层：当前对话 + 所属 Bot/群。故意不给「同 Bot 其它对话」——
     * 用户没要求时会话之间不应该互相串。
     */
    fun search(
        scopes: List<MemoryScope>,
        query: String,
        limit: Int = 8,
    ): List<MemoryHit> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val qGrams = bigrams(q)
        val results = mutableListOf<MemoryHit>()
        scopes.forEach { scope ->
            items(scope).forEach { item ->
                val score = matchScore(item.text, q, qGrams)
                if (score <= 0.0) return@forEach
                results += MemoryHit(
                    item = item,
                    score = score * retention(item) * (1.0 + 0.15 * item.hits),
                    scope = scope,
                )
            }
        }
        return results
            .sortedByDescending { it.score }
            .take(limit)
    }

    /** 注入即复习：这批条目算「刚被想起」，衰减重新计时。 */
    fun touch(scope: MemoryScope, ids: Collection<String>) {
        if (ids.isEmpty()) return
        val timestamp = now()
        val current = read(scope)
        if (current.none { it.id in ids }) return
        write(
            scope,
            current.map {
                if (it.id in ids) it.copy(lastAccessAt = timestamp, hits = it.hits + 1) else it
            },
        )
    }

    fun forget(scope: MemoryScope, id: String): Boolean {
        val current = read(scope)
        if (current.none { it.id == id }) return false
        write(scope, current.map { if (it.id == id) it.copy(retired = true) else it })
        return true
    }

    fun pin(scope: MemoryScope, id: String, pinned: Boolean): Boolean {
        val current = read(scope)
        if (current.none { it.id == id }) return false
        write(scope, current.map { if (it.id == id) it.copy(pinned = pinned) else it })
        return true
    }

    fun update(scope: MemoryScope, id: String, text: String): Boolean {
        val clean = text.trim()
        if (clean.isEmpty() || containsSensitive(clean)) return false
        val current = read(scope)
        if (current.none { it.id == id }) return false
        write(
            scope,
            current.map {
                if (it.id == id) it.copy(text = clean.take(MAX_TEXT), updatedAt = now()) else it
            },
        )
        return true
    }

    /**
     * 生成注入块。
     *
     * 只取留存 ≥ [INJECT_THRESHOLD] 的条目，按分数取到字符预算为止；
     * [labels] 决定每层的抬头写什么，例如「本对话」「关于用户」。
     */
    fun promptBlock(
        sections: List<Pair<MemoryScope, String>>,
        budget: Int = PROMPT_BUDGET,
    ): String {
        val out = StringBuilder()
        var left = budget
        sections.forEach section@{ (scope, label) ->
            val picked = items(scope)
                .map { it to retention(it) }
                .filter { (_, retention) -> retention >= INJECT_THRESHOLD }
                .sortedByDescending { (item, retention) ->
                    (if (item.pinned) 2.0 else 1.0) * retention * (1.0 + 0.1 * item.hits)
                }
            if (picked.isEmpty()) return@section
            val lines = mutableListOf<String>()
            picked.forEach line@{ (item, _) ->
                val line = "- ${item.text}"
                if (line.length > left) return@line
                left -= line.length + 1
                lines += line
            }
            if (lines.isNotEmpty()) {
                out.appendLine("【记忆·$label】")
                lines.forEach { out.appendLine(it) }
                touch(scope, picked.map { it.first.id })
            }
        }
        return out.toString().trim()
    }

    /** 当前每个作用域各有多少条可用记忆。 */
    fun stats(): Map<String, Int> {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return emptyMap()
        return files.mapNotNull { file ->
            val scope = scopeOf(file.name) ?: return@mapNotNull null
            val count = runCatching {
                json.decodeFromString(ListSerializer(MemoryItem.serializer()), file.readText())
                    .count { !it.retired }
            }.getOrElse { 0 }
            scope.key to count
        }.toMap()
    }

    // ---------- 衰减 ----------

    /**
     * 留存率：指数衰减，半衰期按重要度分档。
     *
     * 固定条目恒为 1；被强化过的条目按 hit 数把时间轴往反方向拉——
     * 「反复想起来的事」衰退得慢，这是记忆曲线里最朴素的一条。
     */
    fun retention(item: MemoryItem, at: Long = now()): Double {
        if (item.pinned) return 1.0
        val last = max(item.lastAccessAt, item.updatedAt).takeIf { it > 0 } ?: item.createdAt
        if (last <= 0) return 0.0
        val days = (at - last).toDouble() / DAY_MS
        if (days <= 0) return 1.0
        val halfLife = when (item.heat.coerceIn(1, 3)) {
            1 -> 3.0
            3 -> 21.0
            else -> 7.0
        }
        val effectiveDays = days / (1.0 + 0.25 * item.hits)
        return exp(-0.693 * effectiveDays / halfLife).coerceIn(0.0, 1.0)
    }

    /** 超出条数上限时，按「分数最低、且已经很久没被想起」的顺序淘汰。 */
    private fun prune(all: List<MemoryItem>, at: Long = now()): List<MemoryItem> {
        if (all.size <= MAX_ITEMS) return all
        return all.sortedByDescending { item ->
            (if (item.pinned) 2.0 else 1.0) * retention(item, at) * (1.0 + 0.1 * item.hits)
        }.take(MAX_ITEMS)
    }

    // ---------- 存储 ----------

    private fun read(scope: MemoryScope): List<MemoryItem> {
        val file = fileOf(scope)
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(MemoryItem.serializer()), file.readText())
        }.getOrElse { emptyList() }
    }

    private fun write(scope: MemoryScope, items: List<MemoryItem>) {
        val file = fileOf(scope)
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(json.encodeToString(ListSerializer(MemoryItem.serializer()), items))
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    companion object {
        private const val DAY_MS = 24 * 60 * 60 * 1000.0
        private const val MAX_TEXT = 2000
        private const val MAX_ITEMS = 300
        private const val DEDUPE_THRESHOLD = 0.8
        private const val INJECT_THRESHOLD = 0.15
        private const val PROMPT_BUDGET = 1600

        /** 这类内容一律不进记忆：写进去迟早会泄漏到回复里。 */
        private val SENSITIVE = listOf("密码", "验证码", "身份证", "银行卡", "手机号", "私钥", "密钥")

        fun containsSensitive(text: String): Boolean = SENSITIVE.any { text.contains(it) }

        /** 中文按二元组切，英文按词切；检索和去重共用同一套切法。 */
        fun bigrams(text: String): Set<String> {
            val normalized = normalize(text)
            if (normalized.isEmpty()) return emptySet()
            val out = mutableSetOf<String>()
            var i = 0
            while (i < normalized.length) {
                val ch = normalized[i]
                when {
                    ch.isCjk() -> {
                        if (i + 1 < normalized.length && normalized[i + 1].isCjk()) {
                            out += normalized.substring(i, i + 2)
                            i++
                        } else {
                            i++
                        }
                    }

                    ch.isLetterOrDigit() -> {
                        var j = i
                        while (j < normalized.length && normalized[j].isLetterOrDigit() &&
                            !normalized[j].isCjk()
                        ) {
                            j++
                        }
                        val word = normalized.substring(i, j)
                        if (word.length >= 2) out += word
                        i = j
                    }

                    else -> i++
                }
            }
            return out
        }

        /** 全角转半角、统一小写、压掉空白与标点。 */
        fun normalize(text: String): String = buildString {
            text.forEach { raw ->
                val ch = when {
                    raw == '\u3000' -> ' '
                    raw.code in 0xFF01..0xFF5E -> (raw.code - 0xFEE0).toChar()
                    else -> raw
                }
                when {
                    ch.isLetterOrDigit() -> append(ch.lowercaseChar())
                    else -> append(' ')
                }
            }
        }.trim().replace(Regex("\\s+"), " ")

        private fun Char.isCjk(): Boolean = code in 0x4E00..0x9FFF

        /** 两个文本的相似度：二元组 Jaccard。 */
        fun similarity(a: String, b: String): Double {
            val sa = bigrams(a)
            val sb = bigrams(b)
            if (sa.isEmpty() || sb.isEmpty()) return 0.0
            val inter = sa.count { it in sb }
            val union = sa.size + sb.size - inter
            return if (union == 0) 0.0 else inter.toDouble() / union
        }

        /** 命中分：整串包含直接给高分，否则按命中二元组比例算。 */
        fun matchScore(text: String, query: String, queryGrams: Set<String> = bigrams(query)): Double {
            val hay = normalize(text)
            val needle = normalize(query)
            if (needle.isBlank() || hay.isBlank()) return 0.0
            if (hay.contains(needle)) return 1.0
            if (queryGrams.isEmpty()) return 0.0
            val hit = queryGrams.count { it in hay }
            if (hit == 0) return 0.0
            return min(1.0, hit.toDouble() / queryGrams.size) * 0.8
        }
    }
}
