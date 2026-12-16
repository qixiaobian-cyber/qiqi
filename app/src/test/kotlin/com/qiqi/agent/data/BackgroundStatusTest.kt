package com.qiqi.agent.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundStatusTest {

    @Test
    fun `readyCount counts enabled items`() {
        assertEquals(0, BackgroundStatus().readyCount)
        assertEquals(1, BackgroundStatus(notifications = true).readyCount)
        assertEquals(1, BackgroundStatus(batteryUnrestricted = true).readyCount)
        assertEquals(2, BackgroundStatus(notifications = true, exactAlarms = true).readyCount)
        assertEquals(3, BackgroundStatus(notifications = true, exactAlarms = true, batteryUnrestricted = true).readyCount)
    }

    @Test
    fun `allReady only when all three enabled`() {
        assertFalse(BackgroundStatus().allReady)
        assertFalse(BackgroundStatus(notifications = true, exactAlarms = true).allReady)
        assertTrue(
            BackgroundStatus(
                notifications = true,
                exactAlarms = true,
                batteryUnrestricted = true,
            ).allReady,
        )
    }

    @Test
    fun `summary covers none partial and full`() {
        assertEquals("三项都还没开", BackgroundStatus().summary)
        assertEquals("已完成 1/3 项", BackgroundStatus(notifications = true).summary)
        assertEquals(
            "已完成 2/3 项",
            BackgroundStatus(exactAlarms = true, batteryUnrestricted = true).summary,
        )
        assertEquals(
            "基础项已完成",
            BackgroundStatus(
                notifications = true,
                exactAlarms = true,
                batteryUnrestricted = true,
            ).summary,
        )
    }
}
