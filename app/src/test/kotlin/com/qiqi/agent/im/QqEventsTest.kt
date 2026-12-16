package com.qiqi.agent.im

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QqEventsTest {

    private fun payload(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test
    fun `私聊消息解析出 openid 与 msg_id`() {
        val event = QqEvents.parse(
            payload(
                """
                {"op":0,"s":42,"t":"C2C_MESSAGE_CREATE","d":{
                  "id":"MSGID123",
                  "content":" 帮我查下天气 ",
                  "author":{"user_openid":"USER_A"}
                }}
                """.trimIndent()
            )
        )
        assertEquals(QqEvent.Kind.C2C, event?.kind)
        assertEquals("USER_A", event?.openId)
        assertEquals("帮我查下天气", event?.text)
        assertEquals("MSGID123", event?.messageId)
    }

    @Test
    fun `群聊只接 @ 消息且用 group_openid 回复`() {
        val event = QqEvents.parse(
            payload(
                """
                {"op":0,"s":43,"t":"GROUP_AT_MESSAGE_CREATE","d":{
                  "id":"MSGID456",
                  "content":"群里问一句",
                  "group_openid":"GROUP_X",
                  "author":{"member_openid":"MEMBER_Y"}
                }}
                """.trimIndent()
            )
        )
        assertEquals(QqEvent.Kind.GROUP_AT, event?.kind)
        assertEquals("GROUP_X", event?.openId)
        assertEquals("MEMBER_Y", event?.senderLabel)
        assertEquals("MSGID456", event?.messageId)
    }

    @Test
    fun `非消息事件与空文本都不处理`() {
        assertNull(QqEvents.parse(payload("""{"op":0,"s":1,"t":"READY","d":{}}""")))
        assertNull(
            QqEvents.parse(
                payload(
                    """{"op":0,"s":2,"t":"C2C_MESSAGE_CREATE","d":{"id":"A","content":"   ","author":{"user_openid":"U"}}}"""
                )
            )
        )
    }

    @Test
    fun `心跳间隔取 Hello 帧里的值 缺省四十五秒`() {
        assertEquals(45000L, QqEvents.heartbeatInterval(payload("""{"op":10,"d":{"heartbeat_interval":45000}}""")))
        assertEquals(45000L, QqEvents.heartbeatInterval(payload("""{"op":10,"d":{}}""")))
    }

    @Test
    fun `渠道 id 映射到枚举 未知返回 null`() {
        assertEquals(ImChannel.TELEGRAM, ImChannel.of("telegram"))
        assertEquals(ImChannel.QQ, ImChannel.of("qq"))
        assertNull(ImChannel.of("wechat2"))
        assertTrue(ImChannel.WECHAT.available)
        assertTrue(ImChannel.FEISHU.available.not())
        assertTrue(ImChannel.TELEGRAM.available && ImChannel.QQ.available)
    }

    @Test
    fun `凭证形状校验挡住明显写错的输入`() {
        assertTrue(TelegramClient.looksValid("123456789:AAHdqTcvCH1vGWJxfSeofSAs0K5PALDsaw1"))
        assertTrue(!TelegramClient.looksValid("123456789"))
        assertTrue(!TelegramClient.looksValid("abc:def"))
        assertTrue(QqClient.looksValid("102005927", "abcdefghijklmnopqrstuvwxyz012345"))
        assertTrue(!QqClient.looksValid("abc", "abcdefghijklmnopqrstuvwxyz012345"))
        assertTrue(!QqClient.looksValid("102005927", "short"))
    }
}
