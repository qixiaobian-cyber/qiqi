package com.qiqi.agent.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageRowsTest {

    private fun message(
        role: UiMessage.Role,
        text: String = "",
        reasoning: String = "",
        tokens: Int = 0,
        at: Long = 1_700_000_000_000L,
        id: String = "${role}-${text.hashCode()}-${at}",
    ) = UiMessage(
        id = id,
        role = role,
        text = text,
        reasoning = reasoning,
        tokens = tokens,
        at = at,
    )

    @Test
    fun `工具行排在回复正文之前`() {
        // 实际消息顺序：助手正文先建，工具行随后追加，直接渲染工具会落到正文下面
        val rows = buildRows(
            listOf(
                message(UiMessage.Role.USER, "查一下", at = 1000, id = "u1"),
                message(UiMessage.Role.ASSISTANT, "查到了", at = 1001, id = "a1"),
                message(UiMessage.Role.TOOL, "web_search", at = 1002, id = "t1"),
            ),
        )
        assertEquals(
            listOf(UiMessage.Role.USER, UiMessage.Role.TOOL, UiMessage.Role.ASSISTANT),
            rows.map { it.message.role },
        )
        assertEquals(UiMessage.Role.USER, rows.first().message.role)
    }

    @Test
    fun `只有思考的助手行也排在正文之前`() {
        val rows = buildRows(
            listOf(
                message(UiMessage.Role.USER, "查一下", at = 1000, id = "u1"),
                message(UiMessage.Role.ASSISTANT, "答案", at = 1003, id = "a1"),
                message(UiMessage.Role.ASSISTANT, "", at = 1002, id = "a0"),
                message(UiMessage.Role.TOOL, "web_search", at = 1001, id = "t1"),
            ),
        )
        // 过程（工具、只有思考的助手）在正文之前，用户消息始终最前
        assertEquals(UiMessage.Role.USER, rows.first().message.role)
        assertEquals(UiMessage.Role.ASSISTANT, rows.last().message.role)
        assertEquals("答案", rows.last().message.text)
    }

    @Test
    fun `工具组只留一行`() {
        val rows = buildRows(
            listOf(
                message(UiMessage.Role.USER, "帮我看看", at = 1000),
                message(UiMessage.Role.TOOL, "读取文件", at = 1001),
                message(UiMessage.Role.TOOL, "读取文件", at = 1002),
                message(UiMessage.Role.ASSISTANT, "看完了", at = 1003),
            ),
        )
        assertEquals(3, rows.size)
        assertEquals(UiMessage.Role.TOOL, rows[1].message.role)
        assertEquals(2, rows[1].groupedTools.size)
    }

    @Test
    fun `中间的空回复不成行，最后一条留作思考中`() {
        val rows = buildRows(
            listOf(
                message(UiMessage.Role.USER, "写个网页", at = 1000),
                // 只调工具的中间轮：没有正文也没有用量
                message(UiMessage.Role.ASSISTANT, "", at = 1001),
                message(UiMessage.Role.TOOL, "写入文件", at = 1002),
                message(UiMessage.Role.ASSISTANT, "", at = 1003),
            ),
        )
        // 用户 + 工具组 + 最后一条（省略号代表还在想）
        assertEquals(3, rows.size)
        assertEquals(UiMessage.Role.ASSISTANT, rows.last().message.role)
        assertTrue(rows.last().message.text.isEmpty())
    }

    @Test
    fun `空回复若不是最后一条就直接消失`() {
        val rows = buildRows(
            listOf(
                message(UiMessage.Role.ASSISTANT, "", at = 1000),
                message(UiMessage.Role.USER, "在吗", at = 1001),
            ),
        )
        assertEquals(1, rows.size)
        assertEquals(UiMessage.Role.USER, rows.single().message.role)
    }

    @Test
    fun `折叠与展开时，时间签都在轮头之前且只出现一次`() {
        val rows = buildRows(
            listOf(
                message(UiMessage.Role.USER, "你自己发挥", at = 0, id = "u1"),
                message(UiMessage.Role.TOOL, "工具", at = 60_000, id = "t1"),
                message(UiMessage.Role.ASSISTANT, "写好了", at = 60_000, id = "a1"),
            ),
        )
        val processTurns = setOf("u1")

        fun keys(folded: (String) -> Boolean) = buildDisplay(
            rows = rows,
            processTurns = processTurns,
            lastTurn = "u1",
            running = false,
            folded = folded,
        ).map { item ->
            when (item) {
                is DisplayItem.Time -> "time"
                is DisplayItem.Header -> "header"
                is DisplayItem.Message -> "msg:${item.row.message.id}"
            }
        }

        // 有过程的一轮由轮头带时间，收起/展开的头部完全一致
        assertEquals(
            listOf("time", "msg:u1", "header", "msg:a1"),
            keys { true },
        )
        assertEquals(
            listOf("time", "msg:u1", "header", "msg:t1", "msg:a1"),
            keys { false },
        )
    }

    @Test
    fun `没有过程的一轮仍然是时间签加正文`() {
        val rows = buildRows(
            listOf(
                message(UiMessage.Role.USER, "在吗", at = 0, id = "u1"),
                message(UiMessage.Role.ASSISTANT, "在的", at = 70_000, id = "a1"),
            ),
        )
        val keys = buildDisplay(
            rows = rows,
            processTurns = emptySet(),
            lastTurn = "u1",
            running = false,
            folded = { true },
        ).map { item ->
            when (item) {
                is DisplayItem.Time -> "time"
                is DisplayItem.Header -> "header"
                is DisplayItem.Message -> "msg:${item.row.message.id}"
            }
        }
        assertEquals(listOf("time", "msg:u1", "time", "msg:a1"), keys)
    }

    @Test
    fun `一轮内部跨分钟也不在工具与正文之间插时间`() {
        val rows = buildRows(
            listOf(
                message(UiMessage.Role.USER, "你自己发挥", at = 0, id = "u1"),
                message(UiMessage.Role.TOOL, "工具", at = 30_000, id = "t1"),
                message(UiMessage.Role.ASSISTANT, "写好了", at = 70_000, id = "a1"),
            ),
        )
        fun keys(folded: (String) -> Boolean) = buildDisplay(
            rows = rows,
            processTurns = setOf("u1"),
            lastTurn = "u1",
            running = false,
            folded = folded,
        ).map { item ->
            when (item) {
                is DisplayItem.Time -> "time"
                is DisplayItem.Header -> "header"
                is DisplayItem.Message -> "msg:${item.row.message.id}"
            }
        }

        // 一轮之内跨分钟也不插时间，两种状态一致
        assertEquals(
            listOf("time", "msg:u1", "header", "msg:t1", "msg:a1"),
            keys { false },
        )
        assertEquals(
            listOf("time", "msg:u1", "header", "msg:a1"),
            keys { true },
        )
    }

    @Test
    fun `同一轮的过程行共享 turnKey，换一轮就换 key`() {
        val rows = buildRows(
            listOf(
                message(UiMessage.Role.USER, "写个网页", at = 1000, id = "u1"),
                message(UiMessage.Role.ASSISTANT, "", reasoning = "先想结构", at = 1001, id = "a1"),
                message(UiMessage.Role.TOOL, "写入文件", at = 1002, id = "t1"),
                message(UiMessage.Role.ASSISTANT, "好了", at = 1003, id = "a2"),
                message(UiMessage.Role.USER, "再改改", at = 2000, id = "u2"),
                message(UiMessage.Role.ASSISTANT, "改好了", at = 2001, id = "a3"),
            ),
        )
        assertEquals(listOf("u1", "a1", "t1", "a2", "u2", "a3"), rows.map { it.message.id })
        // 第一轮里的思考与工具是「过程」，可以折叠
        assertTrue(rows.first { it.message.id == "a1" }.isProcess)
        assertTrue(rows.first { it.message.id == "t1" }.isProcess)
        // 有正文的回复是结果，不折叠
        assertTrue(!rows.first { it.message.id == "a2" }.isProcess)
        // 所有轮内行共享同一个 key，第二轮换了 key
        assertEquals(setOf("u1"), rows.take(4).map { it.turnKey }.toSet())
        assertEquals("u2", rows.last().turnKey)
    }

    @Test
    fun `连续同角色只留第一张头像`() {
        val rows = buildRows(
            listOf(
                message(UiMessage.Role.USER, "第一句", at = 1000),
                message(UiMessage.Role.USER, "第二句", at = 2000),
                message(UiMessage.Role.ASSISTANT, "回答", at = 3000),
                message(UiMessage.Role.ASSISTANT, "再补一句", at = 4000),
                message(UiMessage.Role.USER, "收到", at = 5000),
            ),
        )
        assertEquals(listOf(true, false, true, false, true), rows.map { it.showAvatar })
    }

    @Test
    fun `连续空行压成一行，正常段落不动`() {
        assertEquals("第一段\n\n第二段", compactBlankLines("第一段\n\n第二段"))
        assertEquals("第一段\n\n第二段", compactBlankLines("第一段\n\n\n\n第二段"))
        assertEquals("第一段\n\n第二段", compactBlankLines("第一段\n\n   \n \n第二段"))
        assertEquals("没有换行", compactBlankLines("没有换行"))
    }

    @Test
    fun `用户消息本身不算过程`() {
        val rows = buildRows(listOf(message(UiMessage.Role.USER, "你好", at = 1000)))
        assertTrue(rows.single().isProcess.not())
    }

    @Test
    fun `只有用量没有正文的助手消息不再占一行`() {
        val rows = buildRows(
            listOf(
                message(UiMessage.Role.ASSISTANT, "", reasoning = "想了想", at = 1000),
                // 中间那条只剩用量、没有正文，后面还有对话，所以不是最后一条
                message(UiMessage.Role.ASSISTANT, "", tokens = 12, at = 2000),
                message(UiMessage.Role.USER, "继续", at = 3000),
            ),
        )
        assertEquals(2, rows.size)
        assertTrue(rows.first().message.reasoning.isNotBlank())
    }

    @Test
    fun `最后一条哪怕是空的也留着当思考提示`() {
        val rows = buildRows(
            listOf(
                message(UiMessage.Role.USER, "在吗", at = 1000),
                message(UiMessage.Role.ASSISTANT, "", at = 2000),
            ),
        )
        assertEquals(2, rows.size)
    }

    @Test
    fun `进行中的一轮点折叠也不会整段消失`() {
        val rows = buildRows(
            listOf(
                message(UiMessage.Role.USER, "你自己发挥", at = 0, id = "u1"),
                message(UiMessage.Role.ASSISTANT, "", reasoning = "先想结构", at = 1000, id = "a1"),
            ),
        )
        val keys = buildDisplay(
            rows = rows,
            processTurns = setOf("u1"),
            lastTurn = "u1",
            running = true,
            folded = { true },
        ).map { item ->
            when (item) {
                is DisplayItem.Time -> "time"
                is DisplayItem.Header -> "header"
                is DisplayItem.Message -> "msg:${item.row.message.id}"
            }
        }
        assertEquals(listOf("time", "msg:u1", "header", "msg:a1"), keys)
    }

    @Test
    fun `底边索引零对应最新正文且时间签仍在轮头上方`() {
        val rows = buildRows(
            listOf(
                message(UiMessage.Role.USER, "继续", at = 0, id = "u1"),
                message(UiMessage.Role.TOOL, "读取", at = 1000, id = "t1"),
                message(UiMessage.Role.ASSISTANT, "完成", at = 2000, id = "a1"),
            ),
        )
        val bottomFirst = buildDisplay(rows, setOf("u1"), "u1", false) { true }.asReversed()
        assertEquals(listOf("a1", "turn:u1", "u1", "time:0"), bottomFirst.map { it.key })
    }

    @Test
    fun `反向列表展开过程后末条正文的底边索引不变`() {
        val rows = buildRows(
            listOf(
                message(UiMessage.Role.USER, "继续", at = 0, id = "u1"),
                message(UiMessage.Role.TOOL, "读取", at = 1000, id = "t1"),
                message(UiMessage.Role.ASSISTANT, "完成", at = 2000, id = "a1"),
            ),
        )
        val folded = buildDisplay(rows, setOf("u1"), "u1", false) { true }.asReversed()
        val expanded = buildDisplay(rows, setOf("u1"), "u1", false) { false }.asReversed()
        assertEquals("a1", folded.first().key)
        assertEquals(folded.first().key, expanded.first().key)
        assertEquals(listOf("a1", "t1", "turn:u1", "u1", "time:0"), expanded.map { it.key })
    }

}