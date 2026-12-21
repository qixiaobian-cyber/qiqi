package com.qiqi.agent.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.nio.file.Files
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest

class ScheduledTaskTest {

    /** 固定时区，避免测试机时区不同导致断言漂移。 */
    private val zone = ZoneId.of("Asia/Shanghai")

    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        LocalDate.of(y, m, d).atTime(h, min).atZone(zone).toInstant().toEpochMilli()

    private fun daily(hour: Int, minute: Int) = ScheduledTask(
        id = "t",
        name = "日报",
        prompt = "总结今天的消息",
        trigger = TaskTrigger.DAILY,
        hour = hour,
        minute = minute,
        timeZone = zone.id,
    )

    @Test
    fun `每日触发时今天的时刻还没到就排在今天`() {
        val now = at(2026, 3, 10, 8, 0)
        val next = daily(23, 59).nextRunAt(now)
        assertEquals(at(2026, 3, 10, 23, 59), next)
    }

    @Test
    fun `每日触发时今天的时刻已过就排到明天`() {
        val now = at(2026, 3, 10, 8, 0)
        val next = daily(7, 0).nextRunAt(now)
        assertEquals(at(2026, 3, 11, 7, 0), next)
    }

    @Test
    fun `每日触发的预览连续五天且每天同一时刻`() {
        val now = at(2026, 3, 10, 8, 0)
        val runs = daily(9, 30).nextRuns(now, count = 5)
        assertEquals(5, runs.size)
        assertEquals(
            listOf(
                at(2026, 3, 10, 9, 30),
                at(2026, 3, 11, 9, 30),
                at(2026, 3, 12, 9, 30),
                at(2026, 3, 13, 9, 30),
                at(2026, 3, 14, 9, 30),
            ),
            runs,
        )
    }

    @Test
    fun `间隔触发就是当前时间加间隔`() {
        val task = ScheduledTask(
            id = "t",
            name = "巡检",
            prompt = "检查",
            trigger = TaskTrigger.INTERVAL,
            intervalMinutes = 30,
        )
        assertEquals(1_000_000L + 30 * 60_000L, task.nextRunAt(1_000_000L))
    }

    @Test
    fun `一次性任务到点前有下一次，到点后为空`() {
        val now = at(2026, 3, 10, 8, 0)
        val task = ScheduledTask(
            id = "t",
            name = "提醒喝水",
            prompt = "提醒用户喝水",
            trigger = TaskTrigger.ONCE,
            runAt = now + 3 * 60_000L,
        )
        assertEquals(now + 3 * 60_000L, task.nextRunAt(now))
        assertNull(task.nextRunAt(now + 3 * 60_000L))
    }

    @Test
    fun `时区不同则触发时刻不同`() {
        val now = at(2026, 3, 10, 8, 0)
        val shanghai = daily(9, 0)
        val utc = shanghai.copy(timeZone = "UTC")
        assertEquals(at(2026, 3, 10, 9, 0), shanghai.nextRunAt(now))
        // UTC 09:00 是上海 17:00
        assertEquals(at(2026, 3, 10, 17, 0), utc.nextRunAt(now))
    }

    @Test
    fun `时区写错时退回设备时区而不是崩溃`() {
        val task = daily(9, 0).copy(timeZone = "Not/AZone")
        assertEquals(ZoneId.systemDefault(), task.zone)
    }

    @Test
    fun `触发规则的中文描述`() {
        assertEquals("每天 09:05", daily(9, 5).describeTrigger())
        assertEquals(
            "每 2 小时",
            ScheduledTask("t", "n", "p", trigger = TaskTrigger.INTERVAL, intervalMinutes = 120)
                .describeTrigger(),
        )
        assertEquals(
            "每 45 分钟",
            ScheduledTask("t", "n", "p", trigger = TaskTrigger.INTERVAL, intervalMinutes = 45)
                .describeTrigger(),
        )
    }

    @Test
    fun `投递目标默认为仅通知且新建对话必须显式选择`() {
        assertEquals("仅通知", daily(9, 0).describeDelivery())
        assertEquals("指定对话", daily(9, 0).copy(sessionId = "s1").describeDelivery())
        assertEquals("每次新建对话", daily(9, 0).copy(createSession = true).describeDelivery())
    }
}

class TaskStoreTest {

    private fun store(): Pair<TaskStore, java.io.File> {
        val dir = Files.createTempDirectory("tasks").toFile()
        return TaskStore(java.io.File(dir, "tasks.json")) to dir
    }

    private fun task(id: String, name: String = id) = ScheduledTask(
        id = id,
        name = name,
        prompt = "p",
    )

    private fun run(startedAt: Long, ok: Boolean = true) = TaskRun(
        startedAt = startedAt,
        finishedAt = startedAt + 1_000,
        ok = ok,
        output = "done",
    )

    @Test
    fun `保存后能读回，同 id 是覆盖不是追加`() = runTest {
        val (store, _) = store()
        store.save(task("a", "第一次"))
        store.save(task("b"))
        store.save(task("a", "第二次"))

        val all = store.list()
        assertEquals(2, all.size)
        assertEquals("第二次", all.first { it.id == "a" }.name)
    }

    @Test
    fun `删除只删指定任务`() = runTest {
        val (store, _) = store()
        store.save(task("a"))
        store.save(task("b"))
        store.delete("a")
        assertEquals(listOf("b"), store.list().map { it.id })
    }

    @Test
    fun `记录运行会同时更新 lastRun 和历史`() = runTest {
        val (store, _) = store()
        store.save(task("a"))
        store.recordRun("a", run(1_000, ok = false))

        val saved = store.find("a")!!
        assertEquals(1_000L, saved.lastRun?.startedAt)
        assertEquals(false, saved.lastRun?.ok)
        assertEquals(1, saved.runs.size)
    }

    @Test
    fun `并发记录运行不会丢历史`() = runTest {
        val (store, dir) = store()
        val secondStore = TaskStore(java.io.File(dir, "tasks.json"))
        store.save(task("a"))

        (0 until 16).map { index ->
            val target = if (index % 2 == 0) store else secondStore
            async(Dispatchers.IO) { target.recordRun("a", run(index.toLong())) }
        }.awaitAll()

        val saved = store.find("a")!!
        assertEquals(16, saved.runs.size)
        assertEquals((0L until 16L).toSet(), saved.runs.map { it.startedAt }.toSet())
        assertTrue(saved.lastRun?.startedAt?.let { it in 0L until 16L } == true)
    }

    @Test
    fun `一次性任务记录运行时同时停用并保留运行记录`() = runTest {
        val (store, _) = store()
        store.save(task("a").copy(trigger = TaskTrigger.ONCE, runAt = 1L))

        store.recordRun("a", run(1_000), disableAfterRun = true)

        val saved = store.find("a")!!
        assertTrue(!saved.enabled)
        assertEquals(1_000L, saved.lastRun?.startedAt)
        assertEquals(1_000L, saved.runs.single().startedAt)
    }

    @Test
    fun `运行历史只保留最近二十条`() = runTest {
        val (store, _) = store()
        store.save(task("a"))
        repeat(TaskStore.MAX_RUNS + 5) { i -> store.recordRun("a", run(i.toLong())) }

        val runs = store.find("a")!!.runs
        assertEquals(TaskStore.MAX_RUNS, runs.size)
        assertEquals((TaskStore.MAX_RUNS + 4).toLong(), runs.last().startedAt)
        assertEquals(5L, runs.first().startedAt)
    }

    @Test
    fun `记录不存在的任务不会凭空创建`() = runTest {
        val (store, _) = store()
        store.recordRun("nope", run(1_000))
        assertTrue(store.list().isEmpty())
    }

    @Test
    fun `文件损坏时当作空列表而不是崩溃`() = runTest {
        val (store, dir) = store()
        java.io.File(dir, "tasks.json").writeText("{ this is not json")
        assertTrue(store.list().isEmpty())
    }

    @Test
    fun `旧格式多出来的字段被忽略`() = runTest {
        val (store, dir) = store()
        java.io.File(dir, "tasks.json").writeText(
            """[{"id":"a","name":"旧任务","prompt":"p","appendToSession":true,"trigger":"DAILY"}]""",
        )
        val all = store.list()
        assertEquals(1, all.size)
        assertEquals("旧任务", all[0].name)
    }
}

class UnattendedApprovalTest {

    private fun call() = com.qiqi.agent.core.model.ToolCall(
        id = "c1",
        name = "read_file",
        arguments = "{}",
    )

    @Test
    fun `只读操作放行`() = runTest {
        val decision = UnattendedApproval.request(
            call(),
            com.qiqi.agent.core.model.ToolRisk.READ_ONLY,
            com.qiqi.agent.core.loop.CallAssessment(
                risk = com.qiqi.agent.core.model.ToolRisk.READ_ONLY,
                sessionKey = "read_file",
            ),
        )
        assertEquals(com.qiqi.agent.core.loop.ApprovalDecision.ALLOW_ONCE, decision)
    }

    @Test
    fun `写操作在无人值守时拒绝`() = runTest {
        // 定时任务在后台跑，用户不在场，没人能确认这些动作
        listOf(
            com.qiqi.agent.core.model.ToolRisk.SENSITIVE_READ,
            com.qiqi.agent.core.model.ToolRisk.SENSITIVE_WRITE,
            com.qiqi.agent.core.model.ToolRisk.IRREVERSIBLE,
        ).forEach { risk ->
            val decision = UnattendedApproval.request(
                call(),
                risk,
                com.qiqi.agent.core.loop.CallAssessment(risk = risk, sessionKey = "read_file"),
            )
            assertEquals(
                "风险 $risk 应被拒绝",
                com.qiqi.agent.core.loop.ApprovalDecision.DENY,
                decision,
            )
        }
    }
}

class TaskBotIdentityTest {

    @get:Rule
    val tmp = org.junit.rules.TemporaryFolder()

    private fun store() = TaskStore(tmp.newFolder().resolve("tasks.json"))

    @Test
    fun `botId 会随任务一起落盘并读回`() = runTest {
        val store = store()
        val task = ScheduledTask(
            id = "t1",
            name = "早报",
            prompt = "整理昨天的工作",
            trigger = TaskTrigger.DAILY,
            hour = 8,
            botId = "bot-work",
        )
        store.save(task)

        assertEquals("bot-work", store.find("t1")?.botId)
    }

    @Test
    fun `旧任务没有 botId 时读回为 null`() = runTest {
        val file = tmp.newFolder().resolve("tasks.json")
        // 手写一份没有 botId 键的 JSON，模拟旧版本数据
        file.writeText(
            """[{"id":"old","name":"n","prompt":"p","trigger":"DAILY","hour":9,"minute":0,"enabled":true,"createdAt":1}]""",
        )
        val task = TaskStore(file).list().single()
        assertNull(task.botId)
    }
}

class ScheduleBotDefaultTest {

    @Test
    fun `未指定 botId 时使用当前 Bot`() {
        assertEquals("bot-current", resolveScheduleBotId(null, "bot-current", emptySet()).getOrThrow())
    }

    @Test
    fun `显式指定存在的 botId 时优先使用该 Bot`() {
        assertEquals(
            "bot-other",
            resolveScheduleBotId("bot-other", "bot-current", setOf("bot-current", "bot-other"))
                .getOrThrow(),
        )
    }

    @Test
    fun `显式指定不存在的 botId 时返回错误且不回退`() {
        val result = resolveScheduleBotId("missing", "bot-current", setOf("bot-current"))
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("missing") == true)
    }

    @Test
    fun `没有当前 Bot 时不猜其他 Bot`() {
        assertNull(resolveScheduleBotId(null, null, setOf("bot-only")).getOrThrow())
    }
}

class TaskEventTriggerTest {

    private fun eventTask(event: TaskEvent) = ScheduledTask(
        id = "e",
        name = "插电提醒",
        prompt = "提醒用户拔掉充电器",
        trigger = TaskTrigger.EVENT,
        event = event,
    )

    @Test
    fun `事件任务没有可预估的下一次`() {
        assertNull(eventTask(TaskEvent.POWER_ON).nextRunAt(1_000_000L))
        assertTrue(eventTask(TaskEvent.POWER_ON).nextRuns(1_000_000L, count = 5).isEmpty())
    }

    @Test
    fun `事件任务的中文描述`() {
        assertEquals("事件 · 插上电源时", eventTask(TaskEvent.POWER_ON).describeTrigger())
        assertEquals("事件 · 电量低时", eventTask(TaskEvent.BATTERY_LOW).describeTrigger())
    }

    @Test
    fun `事件 key 与枚举互转`() {
        assertEquals(TaskEvent.POWER_OFF, TaskEvent.fromKey("power_off"))
        assertNull(TaskEvent.fromKey("wifi"))
        assertNull(TaskEvent.fromKey(null))
        TaskEvent.entries.forEach { assertEquals(it, TaskEvent.fromKey(it.key)) }
    }

    @Test
    fun `广播 action 映射到事件类型`() {
        assertEquals(TaskEvent.BOOT, TaskEventReceiver.eventOf(android.content.Intent.ACTION_BOOT_COMPLETED))
        assertEquals(TaskEvent.POWER_ON, TaskEventReceiver.eventOf(android.content.Intent.ACTION_POWER_CONNECTED))
        assertEquals(TaskEvent.POWER_OFF, TaskEventReceiver.eventOf(android.content.Intent.ACTION_POWER_DISCONNECTED))
        assertEquals(TaskEvent.BATTERY_LOW, TaskEventReceiver.eventOf(android.content.Intent.ACTION_BATTERY_LOW))
        assertNull(TaskEventReceiver.eventOf(android.content.Intent.ACTION_SCREEN_ON))
    }
}
