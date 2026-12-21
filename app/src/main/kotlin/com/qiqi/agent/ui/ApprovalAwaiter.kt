package com.qiqi.agent.ui

import com.qiqi.agent.core.loop.ApprovalDecision
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.withContext

internal suspend fun awaitToolApproval(
    responses: ReceiveChannel<ApprovalDecision>,
    showFloating: suspend () -> Boolean,
    showInline: () -> Unit,
    dismiss: suspend () -> Unit,
): ApprovalDecision = try {
    val floatingShown = try {
        showFloating()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: RuntimeException) {
        false
    }
    if (!floatingShown) showInline()
    responses.receive()
} finally {
    withContext(NonCancellable) { dismiss() }
}
