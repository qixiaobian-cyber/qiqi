package com.qiqi.agent.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlin.math.min
import kotlin.math.pow

/**
 * 「生命」的运行态：这个角色上一次主动说话、上次被回复、当前 24 小时窗口里说了几次。
 *
 * 与 [Bot] 分开存：主动消息每次触发都要写一次，塞进 bots.json 会让整份配置跟着抖动。
 */
@Serializable
data class ProactiveState(
    val lastSentAt: Long = 0L,
    val lastUserAt: Long = 0L,
    /** 24 小时滚动窗口的起点；过期就重新计数。 */
    val windowStart: Long = 0L,
    val sentInWindow: Int = 0,
    /** 连续主动了几次（用户一回复就归零），用来决定下一次等多久。 */
    val chain: Int = 0,
    /** 已经排好的下一次触发时间，服务重启后接着用。 */
    val nextAt: Long = 0L,
    /** 全天候主动：今天额外那一次的时间点，以及它属于哪一天。 */
    val slotAt: Long = 0L,
    val slotDay: Long = 0L,
)

/**
 * 主动消息的时间算法。
 *
 * 爱语的做法可以归纳成三件事：首轮在一个基准间隔上随机浮动，之后每轮把自己的间隔
 * 乘 1.3 往后拖（封顶 3 倍），用户一回复就回到首轮；再加一道 24 小时窗口的次数上限。
 * 这样刚聊完很快会有一次「我还想说」，之后越来越安静，不会变成定时骚扰。
 */
object ProactivePlan {

    const val MINUTES_MIN = 5
    const val MINUTES_MAX = 240
    const val MINUTES_DEFAULT = 20

    const val PER_DAY_MIN = 1
    const val PER_DAY_MAX = 20
    const val PER_DAY_DEFAULT = 3

    const val WINDOW_MS = 24 * 60 * 60 * 1000L

    /** 每多主动一次，间隔乘这个系数。 */
    const val CHAIN_FACTOR = 1.3

    /** 间隔最多放大到基准的几倍。 */
    const val CHAIN_CAP = 3.0

    fun clampMinutes(value: Int): Int = value.coerceIn(MINUTES_MIN, MINUTES_MAX)

    fun clampPerDay(value: Int): Int = value.coerceIn(PER_DAY_MIN, PER_DAY_MAX)

    /**
     * 下一次等多久。
     *
     * [chain] 是已经连续主动的次数：0 表示用户刚说过话，按基准 × 随机浮动；
     * 之后按 1.3 的幂往后拖，封顶 3 倍。[random] 取 0..1。
     */
    fun nextDelayMs(baseMinutes: Int, chain: Int, random: Double): Long {
        val base = clampMinutes(baseMinutes) * 60_000L
        val jitter = 1.0 + random.coerceIn(0.0, 1.0) * 0.3
        val grown = if (chain <= 0) 1.0 else min(CHAIN_FACTOR.pow(chain.toDouble()), CHAIN_CAP)
        return (base * jitter * grown).toLong().coerceAtLeast(60_000L)
    }

    /** 窗口过期就把计数归零并换一个新窗口。 */
    fun rollWindow(state: ProactiveState, now: Long): ProactiveState =
        if (state.windowStart == 0L || now - state.windowStart >= WINDOW_MS) {
            state.copy(windowStart = now, sentInWindow = 0)
        } else {
            state
        }

    /** 这个窗口里还有没有额度。 */
    fun canSend(state: ProactiveState, perDay: Int, now: Long): Boolean =
        rollWindow(state, now).sentInWindow < clampPerDay(perDay)

    fun onSent(state: ProactiveState, now: Long): ProactiveState {
        val rolled = rollWindow(state, now)
        return rolled.copy(
            lastSentAt = now,
            sentInWindow = rolled.sentInWindow + 1,
            chain = rolled.chain + 1,
        )
    }

    /** 用户回话了：递增链归零，下一次回到最短的等待。 */
    fun onUserReply(state: ProactiveState, now: Long): ProactiveState =
        rollWindow(state, now).copy(lastUserAt = now, chain = 0)

    /** 离开多久了（给「时间感知」用）。 */
    fun awayMinutes(state: ProactiveState, now: Long): Long {
        val since = if (state.lastUserAt > 0L) state.lastUserAt else state.lastSentAt
        if (since == 0L) return 0L
        return ((now - since) / 60_000L).coerceAtLeast(0L)
    }

    /** 当天零点，用来给「全天候」按天去重。 */
    fun dayStart(now: Long): Long {
        val zone = ZoneId.systemDefault()
        return Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            .atStartOfDay(zone).toInstant().toEpochMilli()
    }

    /**
     * 全天候主动：每天在 10:00–22:00 之间挑一个时间点。
     *
     * 用 botId 与日期做种子，同一个角色在同一天里时间稳定（重启不会换点），
     * 不同角色不同天又会错开。
     */
    fun dailySlot(botId: String, now: Long): Long {
        val zone = ZoneId.systemDefault()
        val day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val seed = (botId.hashCode().toLong() * 31 + day.toEpochDay()).and(0x7FFF_FFFFL)
        val start = day.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val span = 12 * 60 * 60_000L
        return start + (kotlin.random.Random(seed).nextDouble() * span).toLong()
    }
}

/** 主动消息运行态的落盘：一个文件按 botId 存多条，读写都加锁。 */
class ProactiveStore(private val file: File) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val serializer = MapSerializer(String.serializer(), ProactiveState.serializer())

    fun load(botId: String): ProactiveState {
        val all = readAll()
        return all[botId] ?: ProactiveState()
    }

    fun save(botId: String, state: ProactiveState) {
        synchronized(lock) {
            val all = readAll().toMutableMap()
            all[botId] = state
            writeAll(all)
        }
    }

    /** 断开某个 Bot 的生命时把它那条清掉。 */
    fun clear(botId: String) {
        synchronized(lock) {
            val all = readAll().toMutableMap()
            if (all.remove(botId) != null) writeAll(all)
        }
    }

    private fun readAll(): Map<String, ProactiveState> {
        if (!file.exists()) return emptyMap()
        return runCatching { json.decodeFromString(serializer, file.readText()) }
            .getOrElse { emptyMap() }
    }

    private fun writeAll(all: Map<String, ProactiveState>) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(serializer, all))
        }
    }
}
