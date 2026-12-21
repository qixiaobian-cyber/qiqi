package com.qiqi.agent.life

/**
 * 由单一线程调用的桌宠窗口生命周期协调器。
 *
 * 它不持有 Android 窗口，只保证同一身份复用、换身份先拆旧资源，以及创建未就绪时保留清理句柄。
 */
internal class PetWindowLifecycle<R>(
    private val close: (R) -> Boolean,
) {
    data class Creation<R>(val resource: R, val ready: Boolean)

    private data class Active<R>(
        val identity: String,
        val resource: R,
        val ready: Boolean,
    )

    private var active: Active<R>? = null

    val currentIdentity: String?
        get() = active?.identity

    val current: R?
        get() = active?.resource

    /** 返回已有资源，或在旧资源成功关闭后创建并登记新资源。 */
    fun ensure(identity: String, create: () -> Creation<R>?): R? {
        val existing = active
        if (existing != null) {
            if (existing.identity == identity) return existing.resource.takeIf { existing.ready }
            if (!closeAndForget(existing)) return null
        }

        val created = runCatching { create() }.getOrNull() ?: return null
        active = Active(identity, created.resource, created.ready)
        return created.resource.takeIf { created.ready }
    }

    /** 关闭当前资源；关闭失败时保留引用，避免下一次创建第二个窗口。 */
    fun clear(): Boolean {
        val existing = active ?: return true
        return closeAndForget(existing)
    }

    private fun closeAndForget(existing: Active<R>): Boolean {
        val closed = runCatching { close(existing.resource) }.getOrDefault(false)
        if (closed && active === existing) active = null
        return closed
    }
}
