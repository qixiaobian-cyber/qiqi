package com.qiqi.agent.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextUsageTest {

    private fun usage(vararg tokens: Int, window: Int = 100_000): ContextUsage =
        ContextUsage(
            segments = ContextKind.entries
                .take(tokens.size)
                .mapIndexed { index, kind -> ContextSegment(kind, tokens[index]) },
            window = window,
        )

    @Test
    fun `reserve is a quarter of the window`() {
        val usage = usage(1_000, window = 200_000)
        assertEquals(50_000, usage.reserve)
        assertEquals(200_000 - 1_000 - 50_000, usage.remaining)
    }

    @Test
    fun `used sums every segment and percent is over the window`() {
        val usage = usage(30_000, 20_000, window = 100_000)
        assertEquals(50_000, usage.used)
        assertEquals(50f, usage.percent, 0.01f)
        assertEquals(30f, usage.percentOf(30_000), 0.01f)
    }

    @Test
    fun `remaining never goes negative when the window is full`() {
        val usage = usage(90_000, window = 100_000)
        assertEquals(0, usage.remaining)
        assertEquals(0.9f, usage.ratio, 0.0001f)
    }

    @Test
    fun `bars append reserve and remaining after the segments`() {
        val usage = usage(10_000, window = 100_000)
        val bars = usage.bars()
        assertEquals(3, bars.size)
        assertEquals(ContextKind.MESSAGES.color, bars[0].color)
        assertEquals(10_000, bars[0].weight)
        assertEquals(ContextUsage.RESERVE_COLOR, bars[1].color)
        assertEquals(25_000, bars[1].weight)
        assertEquals(ContextUsage.REMAINING_COLOR, bars[2].color)
        assertEquals(65_000, bars[2].weight)
    }

    @Test
    fun `tool tokens fall back to zero when no tool segment exists`() {
        val usage = ContextUsage(segments = emptyList(), window = 100_000)
        assertEquals(0, usage.toolTokens)
        assertEquals(0f, usage.ratio, 0.0001f)
    }

    @Test
    fun `estimate counts cjk per char and latin per four chars`() {
        assertEquals(0, estimateTokens(""))
        assertEquals(1, estimateTokens("abcd"))
        assertEquals(2, estimateTokens("abcde"))
        assertEquals(3, estimateTokens("你好吗"))
    }

    @Test
    fun `format keeps small counts raw and shortens large ones`() {
        assertEquals("302", formatTokenCount(302))
        assertEquals("3.0K", formatTokenCount(3_000))
        assertEquals("59.6K", formatTokenCount(59_600))
        assertEquals("1M", formatTokenCount(1_000_000))
        assertEquals("1.5M", formatTokenCount(1_500_000))
        assertTrue(formatPercent(6f).startsWith("6.0"))
    }
}
