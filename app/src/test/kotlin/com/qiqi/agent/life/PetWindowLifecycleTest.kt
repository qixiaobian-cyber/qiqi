package com.qiqi.agent.life

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PetWindowLifecycleTest {

    private data class FakeWindow(val id: String)

    @Test
    fun `重复启动同一身份复用现有窗口`() {
        val closed = mutableListOf<FakeWindow>()
        val lifecycle = PetWindowLifecycle<FakeWindow> { window ->
            closed += window
            true
        }
        val first = FakeWindow("first")
        var creates = 0

        assertSame(first, lifecycle.ensure("bot-a") { creates++; PetWindowLifecycle.Creation(first, ready = true) })
        assertSame(first, lifecycle.ensure("bot-a") {
            creates++
            PetWindowLifecycle.Creation(FakeWindow("second"), ready = true)
        })

        assertEquals(1, creates)
        assertTrue(closed.isEmpty())
        assertEquals("bot-a", lifecycle.currentIdentity)
    }

    @Test
    fun `换身份先关闭旧窗口再登记新窗口`() {
        val closed = mutableListOf<FakeWindow>()
        val lifecycle = PetWindowLifecycle<FakeWindow> { window ->
            closed += window
            true
        }
        val first = FakeWindow("first")
        val second = FakeWindow("second")

        lifecycle.ensure("bot-a") { PetWindowLifecycle.Creation(first, ready = true) }
        assertSame(second, lifecycle.ensure("bot-b") { PetWindowLifecycle.Creation(second, ready = true) })

        assertEquals(listOf(first), closed)
        assertSame(second, lifecycle.current)
        assertEquals("bot-b", lifecycle.currentIdentity)
    }

    @Test
    fun `添加失败保留清理句柄并在清理后接受新请求`() {
        val closed = mutableListOf<FakeWindow>()
        val lifecycle = PetWindowLifecycle<FakeWindow> { window ->
            closed += window
            true
        }
        val failedWindow = FakeWindow("failed-add")
        var creates = 0

        assertNull(lifecycle.ensure("bot-a") {
            creates++
            PetWindowLifecycle.Creation(failedWindow, ready = false)
        })
        assertNull(lifecycle.ensure("bot-a") {
            creates++
            PetWindowLifecycle.Creation(FakeWindow("duplicate"), ready = true)
        })
        // 未就绪的窗口仍占着身份，第二次请求不能又建一个
        assertEquals(1, creates)
        assertSame(failedWindow, lifecycle.current)
        assertTrue(lifecycle.clear())
        assertEquals(listOf(failedWindow), closed)
        assertNull(lifecycle.current)
        assertNull(lifecycle.currentIdentity)

        val window = FakeWindow("recovered")
        assertSame(window, lifecycle.ensure("bot-a") {
            creates++
            PetWindowLifecycle.Creation(window, ready = true)
        })
        assertEquals(2, creates)
        assertSame(window, lifecycle.current)
    }

    @Test
    fun `旧窗口关闭失败时保留引用并阻止新窗口`() {
        val first = FakeWindow("first")
        val lifecycle = PetWindowLifecycle<FakeWindow> { false }
        lifecycle.ensure("bot-a") { PetWindowLifecycle.Creation(first, ready = true) }
        var creates = 0

        assertNull(lifecycle.ensure("bot-b") {
            creates++
            PetWindowLifecycle.Creation(FakeWindow("second"), ready = true)
        })

        assertEquals(0, creates)
        assertSame(first, lifecycle.current)
        assertEquals("bot-a", lifecycle.currentIdentity)
        assertFalse(lifecycle.clear())
    }
}
