package com.qiqi.agent.task

import android.content.Context
import com.qiqi.agent.data.CloudNotice
import com.qiqi.agent.data.CloudSyncClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 提醒的云端中转。
 *
 * 本地闹钟是主通道：到点由系统唤醒，不需要 App 活着。但手机关机、重装、
 * 系统清掉闹钟时会漏；所以建任务时把「什么时候发、发什么」一并交给服务器，
 * 开机后再按时间窗把漏掉的那几条拉回来补弹。
 *
 * 服务器只存字，不调模型、不生成内容——文案在 Bot 建任务时就写好了。
 */
class CloudNoticeRelay(context: Context) {

    private val app = context.applicationContext
    private val cloud = CloudSyncClient(app)
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    val enabled: Boolean
        get() = cloud.account() != null && cloud.token() != null

    /** 把任务的上传成一条提醒。没登录就静默跳过，不影响本地闹钟。 */
    suspend fun publish(task: ScheduledTask, fireAt: Long?): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!enabled) return@withContext Result.success(Unit)
            val at = fireAt ?: task.nextRunAt() ?: return@withContext Result.success(Unit)
            val notice = CloudNotice(
                id = task.id,
                fireAt = at,
                title = task.noticeHeading(),
                body = task.noticeText(),
                sessionId = task.sessionId.orEmpty(),
            )
            cloud.putNotices(listOf(notice)).map { }
        }

    /** 任务被删或改期时，把旧的那条从服务器撤掉。 */
    suspend fun withdraw(taskId: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext Result.success(Unit)
        cloud.deleteNotices(listOf(taskId))
    }

    /**
     * 补投开机前错过的提醒。
     *
     * 只看「上次检查到现在」这段时间窗，弹完立刻 ack，避免重复打扰。
     * 时间窗限制在 [MAX_CATCHUP_MS] 内，关机很久后不会一次性弹一屏旧提醒。
     */
    suspend fun catchUp(): Int {
        if (!enabled) return 0
        val now = System.currentTimeMillis()
        val since = prefs.getLong(KEY_LAST_SEEN, now - DEFAULT_CATCHUP_MS)
            .coerceAtLeast(now - MAX_CATCHUP_MS)
        val notices = withContext(Dispatchers.IO) { cloud.dueNotices(since, now) }
            .getOrNull().orEmpty()
        if (notices.isEmpty()) {
            prefs.edit().putLong(KEY_LAST_SEEN, now).apply()
            return 0
        }
        var shown = 0
        for (notice in notices) {
            val task = withContext(Dispatchers.IO) { TaskStore(app).find(notice.id) }
            val title = notice.title.ifBlank { task?.name.orEmpty() }
            val body = notice.body.ifBlank { task?.noticeText().orEmpty() }
            if (body.isBlank()) continue
            TaskNotifier.post(
                context = app,
                task = task ?: ScheduledTask(id = notice.id, name = title, prompt = body),
                text = body,
                sessionId = notice.sessionId.ifBlank { null },
                title = title,
            )
            shown++
        }
        withContext(Dispatchers.IO) { cloud.ackNotices(notices.map { it.id }) }
        prefs.edit().putLong(KEY_LAST_SEEN, now).apply()
        return shown
    }

    /** 登录状态变了，把已有任务重新登记一遍或全部撤下。 */
    suspend fun syncAll(tasks: List<ScheduledTask>) = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext
        val upcoming = tasks.filter { it.enabled && it.cloudRelay }
        upcoming.forEach { publish(it, it.nextRunAt()) }
        val liveIds = upcoming.map { it.id }.toSet()
        val stale = tasks.filter { it.id !in liveIds }.map { it.id }
        if (stale.isNotEmpty()) cloud.deleteNotices(stale)
    }

    private companion object {
        const val PREFS = "qiqi_notice_relay"
        const val KEY_LAST_SEEN = "last_seen_at"
        /** 没有记录时只补最近两小时，不翻旧账。 */
        const val DEFAULT_CATCHUP_MS = 2 * 60 * 60 * 1000L
        /** 关机很久后最多补一天，避免一次弹一屏。 */
        const val MAX_CATCHUP_MS = 24 * 60 * 60 * 1000L
    }
}
