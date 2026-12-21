package com.qiqi.agent.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class ChatRunQueue(private val scope: CoroutineScope) {
    private val mutex = Mutex()
    var current: Job? = null
        private set

    fun replace(block: suspend () -> Unit): Job {
        current?.cancel()
        val next = scope.launch(start = CoroutineStart.LAZY) {
            mutex.withLock { block() }
        }
        current = next
        next.start()
        return next
    }

    fun cancel() {
        current?.cancel()
    }

    fun hasReplacement(job: Job?): Boolean = current !== job && current?.isActive == true
}
