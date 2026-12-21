package com.qiqi.agent.ui

import com.qiqi.agent.core.loop.ApprovalDecision
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ApprovalAwaiterTest {

    @Test
    fun `悬浮窗没显示出来就退回应用内确认`() = runTest {
        val responses = Channel<ApprovalDecision>(Channel.BUFFERED)
        var inlineShown = false
        val decision = launch {
            awaitToolApproval(
                responses = responses,
                showFloating = { false },
                showInline = { inlineShown = true },
                dismiss = {},
            )
        }
        withTimeout(5_000) { while (!inlineShown) kotlinx.coroutines.yield() }
        responses.send(ApprovalDecision.ALLOW_ONCE)
        decision.join()
        assertTrue(inlineShown)
        assertFalse(responses.isClosedForReceive)
    }

    @Test
    fun `悬浮窗抛异常同样退回应用内`() = runTest {
        val responses = Channel<ApprovalDecision>(Channel.BUFFERED)
        var inlineShown = false
        val decision = launch {
            awaitToolApproval(
                responses = responses,
                showFloating = { error("addView failed") },
                showInline = { inlineShown = true },
                dismiss = {},
            )
        }
        withTimeout(5_000) { while (!inlineShown) kotlinx.coroutines.yield() }
        responses.send(ApprovalDecision.DENY)
        decision.join()
        assertTrue(inlineShown)
    }

    @Test
    fun `悬浮窗显示成功时不再弹应用内确认`() = runTest {
        val responses = Channel<ApprovalDecision>(Channel.BUFFERED)
        val shown = CompletableDeferred<Boolean>()
        var inlineShown = false
        val decision = launch {
            awaitToolApproval(
                responses = responses,
                showFloating = { shown.complete(true); true },
                showInline = { inlineShown = true },
                dismiss = {},
            )
        }
        withTimeout(5_000) { shown.await() }
        responses.send(ApprovalDecision.ALLOW_SESSION)
        decision.join()
        assertFalse(inlineShown)
    }

    @Test
    fun `被取消时也要收起悬浮窗`() = runTest {
        val responses = Channel<ApprovalDecision>(Channel.BUFFERED)
        val shown = CompletableDeferred<Boolean>()
        val dismissed = CompletableDeferred<Boolean>()
        val decision = launch {
            awaitToolApproval(
                responses = responses,
                showFloating = { shown.complete(true); true },
                showInline = {},
                dismiss = { dismissed.complete(true) },
            )
        }
        withTimeout(5_000) { shown.await() }
        decision.cancel()
        decision.join()
        assertEquals(true, dismissed.await())
    }
}
