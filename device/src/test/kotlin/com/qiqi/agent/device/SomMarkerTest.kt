package com.qiqi.agent.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SomMarkerTest {

    private fun node(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        label: String = "",
        clickable: Boolean = true,
        editable: Boolean = false,
        scrollable: Boolean = false,
        visible: Boolean = true,
    ) = UiNode(
        left = left,
        top = top,
        right = right,
        bottom = bottom,
        label = label,
        clickable = clickable,
        editable = editable,
        scrollable = scrollable,
        visible = visible,
    )

    @Test
    fun `过滤不可见与无面积元素`() {
        val nodes = listOf(
            node(0, 0, 100, 100),
            node(0, 0, 0, 0),
            node(0, 0, 100, 100, visible = false),
            node(0, 0, 100, 100, clickable = false, editable = false, scrollable = false),
        )
        val marks = SomMarker.buildMarks(nodes, 1080, 1920)
        assertEquals(1, marks.size)
    }

    @Test
    fun `过滤过小元素`() {
        val nodes = listOf(
            node(0, 0, 4, 4),
            node(0, 0, 100, 100),
        )
        val marks = SomMarker.buildMarks(nodes, 1080, 1920)
        assertEquals(1, marks.size)
        assertEquals(100, marks.single().node.right)
    }

    @Test
    fun `相同矩形只保留最内层元素`() {
        // 容器与子控件常共享同一矩形，重复标注会让模型选错
        val nodes = listOf(
            node(10, 10, 200, 100, label = "容器"),
            node(10, 10, 200, 100, label = "按钮"),
        )
        val marks = SomMarker.buildMarks(nodes, 1080, 1920)
        assertEquals(1, marks.size)
    }

    @Test
    fun `相同矩形优先保留可编辑元素`() {
        val nodes = listOf(
            node(10, 10, 200, 100, label = "可点", clickable = true),
            node(10, 10, 200, 100, label = "输入", clickable = false, editable = true),
        )
        val marks = SomMarker.buildMarks(nodes, 1080, 1920)
        assertEquals("输入", marks.single().node.label)
    }

    @Test
    fun `编号从 1 开始且按位置排序`() {
        val nodes = listOf(
            node(0, 500, 100, 600, label = "下"),
            node(0, 0, 100, 100, label = "上"),
        )
        val marks = SomMarker.buildMarks(nodes, 1080, 1920)
        assertEquals(listOf(1, 2), marks.map { it.index })
        assertEquals("上", marks[0].node.label)
        assertEquals("下", marks[1].node.label)
    }

    @Test
    fun `标注数量有上限`() {
        val nodes = (0 until 200).map { i ->
            node(0, i * 20, 100, i * 20 + 15)
        }
        val marks = SomMarker.buildMarks(nodes, 1080, 1920)
        assertTrue(marks.size <= SomMarker.MAX_MARKS)
    }

    @Test
    fun `超出屏幕的元素被过滤`() {
        val nodes = listOf(
            node(0, 0, 100, 100),
            node(2000, 0, 2100, 100),
        )
        val marks = SomMarker.buildMarks(nodes, 1080, 1920)
        assertEquals(1, marks.size)
    }

    @Test
    fun `描述文本包含编号与坐标`() {
        val nodes = listOf(node(100, 200, 300, 260, label = "登录"))
        val marks = SomMarker.buildMarks(nodes, 1080, 1920)
        val text = SomMarker.describe(marks)
        assertTrue(text.contains("#1"))
        assertTrue(text.contains("登录"))
        assertTrue(text.contains("200,230"))
    }

    @Test
    fun `空元素清单给出明确提示`() {
        val text = SomMarker.describe(emptyList())
        assertTrue(text.contains("没有找到"))
    }

    @Test
    fun `元素中心点计算正确`() {
        val n = node(100, 200, 300, 400)
        assertEquals(200, n.centerX)
        assertEquals(300, n.centerY)
    }

    @Test
    fun `不可用元素不标注`() {
        val nodes = listOf(node(0, 0, 100, 100, visible = false))
        assertFalse(nodes.single().isMarkable())
        assertTrue(SomMarker.buildMarks(nodes, 1080, 1920).isEmpty())
    }
}
