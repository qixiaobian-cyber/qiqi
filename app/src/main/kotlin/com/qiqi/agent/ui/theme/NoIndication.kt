package com.qiqi.agent.ui.theme

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode

/**
 * 什么都不画的点击指示。
 *
 * 暖米色底上铺一层半透明灰的涟漪，看起来像蒙了脏东西；大片卡片上涟漪还会散成
 * 一片灰雾。全应用统一换成这个，点击只靠页面跳转与状态变化来体现。
 */
object NoIndication : IndicationNodeFactory {

    override fun create(interactionSource: InteractionSource): DelegatableNode = Node()

    private class Node : Modifier.Node(), DrawModifierNode {
        override fun ContentDrawScope.draw() = drawContent()
    }

    // 单例：同一实例即可，不会参与重组比较
    override fun equals(other: Any?): Boolean = other === this

    override fun hashCode(): Int = System.identityHashCode(this)
}
