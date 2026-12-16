package com.qiqi.agent.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProactivePlanTest {

    @Test
    fun `首轮间隔在基准的一到一点三倍之间`() {
        val base = 20 * 60_000L
        val low = ProactivePlan.nextDelayMs(baseMinutes = 20, chain = 0, random = 0.0)
        val high = ProactivePlan.nextDelayMs(baseMinutes = 20, chain = 0, random = 1.0)
        assertTrue(low >= base)
        assertTrue(high <= (base * 1.3).toLong() + 1)
    }

    @Test
    fun `连续主动时按一点三倍拉长并封顶三倍`() {
        val base = 20 * 60_000.0
        val first = ProactivePlan.nextDelayMs(20, chain = 0, random = 0.0)
        val second = ProactivePlan.nextDelayMs(20, chain = 1, random = 0.0)
        val third = ProactivePlan.nextDelayMs(20, chain = 2, random = 0.0)
        val capped = ProactivePlan.nextDelayMs(20, chain = 10, random = 0.0)

        assertTrue(second > first)
        assertTrue(third > second)
        assertTrue(capped <= (base * ProactivePlan.CHAIN_CAP).toLong() + 1)
    }

    @Test
    fun `间隔会被夹到允许范围`() {
        assertEquals(ProactivePlan.MINUTES_MIN, ProactivePlan.clampMinutes(0))
        assertEquals(ProactivePlan.MINUTES_MAX, ProactivePlan.clampMinutes(10_000))
        assertEquals(ProactivePlan.PER_DAY_MIN, ProactivePlan.clampPerDay(-3))
        assertEquals(ProactivePlan.PER_DAY_MAX, ProactivePlan.clampPerDay(999))
    }

    @Test
    fun `二十四小时窗口过期后计数归零`() {
        val start = 1_000_000L
        val state = ProactiveState(windowStart = start, sentInWindow = 3, chain = 2)

        val sameDay = ProactivePlan.canSend(state, perDay = 3, now = start + 60_000L)
        assertFalse(sameDay)

        val nextDay = ProactivePlan.canSend(state, perDay = 3, now = start + ProactivePlan.WINDOW_MS + 1)
        assertTrue(nextDay)

        val rolled = ProactivePlan.rollWindow(state, start + ProactivePlan.WINDOW_MS + 1)
        assertEquals(0, rolled.sentInWindow)
    }

    @Test
    fun `发送一次会记数并推进递增链`() {
        val now = 5_000_000L
        val after = ProactivePlan.onSent(ProactiveState(windowStart = now), now)
        assertEquals(1, after.sentInWindow)
        assertEquals(1, after.chain)
        assertEquals(now, after.lastSentAt)
    }

    @Test
    fun `用户一回复递增链归零`() {
        val state = ProactiveState(chain = 4, sentInWindow = 2, windowStart = 1_000L)
        val after = ProactivePlan.onUserReply(state, 2_000L)
        assertEquals(0, after.chain)
        assertEquals(2_000L, after.lastUserAt)
        // 次数不受回复影响，只受窗口影响
        assertEquals(2, after.sentInWindow)
    }

    @Test
    fun `离开时长按上次互动算`() {
        val state = ProactiveState(lastUserAt = 1_000_000L)
        assertEquals(5, ProactivePlan.awayMinutes(state, 1_000_000L + 5 * 60_000L))
        assertEquals(0, ProactivePlan.awayMinutes(ProactiveState(), 9_999L))
    }

    @Test
    fun `运行态能落盘并读回`() {
        val dir = createTempDir()
        try {
            val store = ProactiveStore(java.io.File(dir, "proactive.json"))
            val state = ProactiveState(chain = 2, sentInWindow = 1, lastSentAt = 42L)
            store.save("bot-1", state)

            val loaded = store.load("bot-1")
            assertEquals(2, loaded.chain)
            assertEquals(1, loaded.sentInWindow)
            assertEquals(42L, loaded.lastSentAt)

            store.clear("bot-1")
            assertEquals(ProactiveState(), store.load("bot-1"))
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun createTempDir(): java.io.File =
        java.nio.file.Files.createTempDirectory("proactive-test").toFile()
}
