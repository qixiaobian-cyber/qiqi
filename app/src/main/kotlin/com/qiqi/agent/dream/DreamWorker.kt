package com.qiqi.agent.dream

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** 后台跑一次每日复盘。节奏由 WorkManager 的周期任务维持，不在任务内部续排。 */
class DreamWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return runCatching { DreamRunner(applicationContext).run(manual = false) }.fold(
            onSuccess = { Result.success() },
            onFailure = { error ->
                when {
                    // 没配模型重试多少次都一样，等用户配好；下一轮周期自己会到
                    error is DreamNotConfiguredException -> Result.failure()
                    // 单次模型故障给一次重试；仍失败就等下一轮，不让周期中断
                    runAttemptCount < 2 -> Result.retry()
                    else -> Result.failure()
                }
            },
        )
    }
}

/**
 * 梦境复盘的调度。
 *
 * 为什么用周期任务而不是「一次性任务跑完再续排下一班」：
 * 续排要么 REPLACE 掉正在收尾的自己，要么用 APPEND 把自己挂成父节点——而 WorkManager
 * 里父任务一旦返回 failure，子任务会被一并标记 FAILED 且永不执行，正好砸掉「失败后仍要
 * 排下一班」这条路。周期任务的生命周期是 ENQUEUED -> RUNNING -> ENQUEUED，按定义不会
 * 进入 FAILED 终态，单轮返回 failure 也只是等下一轮。
 *
 * 下一轮基于「上次计划时间 + 周期」推进，不会因单次延迟累积漂移；只有跨夏令时时钟偏移
 * 会让实际执行时间前后差一小时，对「醒来看到复盘」没有实质影响。
 */
object DreamScheduler {

    const val UNIQUE_DAILY = "qiqi_dream_daily"

    /**
     * 设置变化时对齐开关。
     *
     * 用 KEEP：已有未完成的同名周期任务就保留，不重置已对齐的凌晨；任务被取消后
     * （不再算 pending）会重新插入。不用 UPDATE：它可能忽略 initialDelay 而让任务立即跑，
     * 那样每次启动 App 都会突尤跑一次复盘。
     */
    fun sync(context: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) {
            wm.cancelUniqueWork(UNIQUE_DAILY)
            return
        }
        wm.enqueueUniquePeriodicWork(
            UNIQUE_DAILY,
            ExistingPeriodicWorkPolicy.KEEP,
            dailyRequest(),
        )
    }

    private fun dailyRequest() = PeriodicWorkRequestBuilder<DreamWorker>(1, TimeUnit.DAYS)
        .setInitialDelay(
            DreamText.nextRunDelay(System.currentTimeMillis()),
            TimeUnit.MILLISECONDS,
        )
        .build()
}
