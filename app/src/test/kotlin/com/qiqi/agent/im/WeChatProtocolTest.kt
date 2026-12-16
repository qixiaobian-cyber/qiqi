package com.qiqi.agent.im

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.int
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class WeChatProtocolTest {

    @Test
    fun `normalizeBaseUrl 补协议并去尾斜杠`() {
        assertEquals(
            "https://ilinkai.weixin.qq.com",
            WeChatProtocol.normalizeBaseUrl("ilinkai.weixin.qq.com/"),
        )
        assertEquals(
            "https://ilinkai.weixin.qq.com",
            WeChatProtocol.normalizeBaseUrl("https://ilinkai.weixin.qq.com/"),
        )
        assertEquals(WeChatProtocol.DEFAULT_BASE_URL, WeChatProtocol.normalizeBaseUrl("  "))
    }

    @Test
    fun `randomUin 是十进制串的 base64`() {
        val uin = WeChatProtocol.randomUin()
        val decoded = String(Base64.getDecoder().decode(uin), Charsets.UTF_8)
        assertTrue(decoded.all(Char::isDigit))
        val value = decoded.toLong()
        assertTrue(value in 0..0xFFFF_FFFFL)
    }

    @Test
    fun `clientVersion 按 0x00MMNNPP 编码`() {
        assertEquals("68109", WeChatProtocol.clientVersion(1, 10, 13))
        assertEquals("1", WeChatProtocol.clientVersion(0, 0, 1))
    }

    @Test
    fun `splitText 短文本原样返回`() {
        assertEquals(listOf("你好"), WeChatProtocol.splitText("你好"))
        assertEquals(emptyList<String>(), WeChatProtocol.splitText("   "))
    }

    @Test
    fun `splitText 在空行处断开且不丢字`() {
        val first = "a".repeat(1500)
        val second = "b".repeat(1500)
        val chunks = WeChatProtocol.splitText("$first\n\n$second")
        assertEquals(2, chunks.size)
        assertEquals(first, chunks[0])
        assertEquals(second, chunks[1])
    }

    @Test
    fun `splitText 没有断点时硬切且覆盖全部内容`() {
        val text = "x".repeat(4500)
        val chunks = WeChatProtocol.splitText(text)
        assertEquals(3, chunks.size)
        chunks.forEach { assertTrue(it.length <= WeChatProtocol.MAX_TEXT) }
        assertEquals(text, chunks.joinToString(""))
    }

    @Test
    fun `parseQrStatus 处理等待与重定向`() {
        val wait = WeChatProtocol.parseQrStatus(
            WeChatProtocol.parseObject("""{"status":"wait"}""")!!,
        )
        assertEquals("wait", wait.status)
        assertNull(wait.credentials)

        val redirect = WeChatProtocol.parseQrStatus(
            WeChatProtocol.parseObject(
                """{"status":"scaned_but_redirect","redirect_host":"ilinkai2.weixin.qq.com"}""",
            )!!,
        )
        assertEquals("ilinkai2.weixin.qq.com", redirect.redirectHost)
    }

    @Test
    fun `parseQrStatus 确认后带出完整凭证`() {
        val status = WeChatProtocol.parseQrStatus(
            WeChatProtocol.parseObject(
                """
                {"status":"confirmed","bot_token":"ilinkbot_x","ilink_bot_id":"abc@im.bot",
                 "ilink_user_id":"u@im.wechat","baseurl":"ilinkai.weixin.qq.com"}
                """.trimIndent(),
            )!!,
        )
        val credentials = status.credentials
        assertNotNull(credentials)
        assertEquals("ilinkbot_x", credentials!!.token)
        assertEquals("abc@im.bot", credentials.botId)
        assertEquals("u@im.wechat", credentials.userId)
        assertEquals(WeChatProtocol.DEFAULT_BASE_URL, credentials.baseUrl)
    }

    @Test
    fun `parseUpdates 解析文本消息并跳过自己发的`() {
        val batch = WeChatProtocol.parseUpdates(
            WeChatProtocol.parseObject(
                """
                {"ret":0,"get_updates_buf":"next","msgs":[
                  {"message_id":1,"from_user_id":"u@im.wechat","context_token":"ctx","message_type":1,
                   "item_list":[{"type":1,"text_item":{"text":"在吗"}}]},
                  {"message_id":2,"from_user_id":"bot@im.bot","context_token":"ctx2","message_type":2,
                   "item_list":[{"type":1,"text_item":{"text":"在"}}]}
                ]}
                """.trimIndent(),
            )!!,
        )
        assertEquals("next", batch.cursor)
        assertEquals(1, batch.messages.size)
        assertEquals("在吗", batch.messages[0].text)
        assertEquals("ctx", batch.messages[0].contextToken)
        assertTrue(!batch.sessionExpired)
    }

    @Test
    fun `parseMessage 跳过生成中的消息`() {
        val generating = WeChatProtocol.parseMessage(
            WeChatProtocol.parseObject(
                """
                {"message_id":3,"from_user_id":"u@im.wechat","context_token":"ctx",
                 "message_type":1,"message_state":1,
                 "item_list":[{"type":1,"text_item":{"text":"半"}}]}
                """.trimIndent(),
            )!!,
        )
        assertNull(generating)

        val finished = WeChatProtocol.parseMessage(
            WeChatProtocol.parseObject(
                """
                {"message_id":4,"from_user_id":"u@im.wechat","context_token":"ctx",
                 "message_type":1,"message_state":2,
                 "item_list":[{"type":1,"text_item":{"text":"完整"}}]}
                """.trimIndent(),
            )!!,
        )
        assertEquals("完整", finished!!.text)
    }

    @Test
    fun `parseUpdates 把媒体消息标记出来`() {        val message = WeChatProtocol.parseMessage(
            WeChatProtocol.parseObject(
                """
                {"message_id":9,"from_user_id":"u@im.wechat","context_token":"ctx","message_type":1,
                 "item_list":[{"type":2,"image_item":{}}]}
                """.trimIndent(),
            )!!,
        )!!
        assertTrue(message.hasMedia)
        assertEquals("", message.text)
    }

    @Test
    fun `parseUpdates 识别 -14 会话失效`() {
        val batch = WeChatProtocol.parseUpdates(
            WeChatProtocol.parseObject("""{"ret":-14,"errcode":-14,"errmsg":"session timeout"}""")!!,
        )
        assertTrue(batch.sessionExpired)
    }

    @Test
    fun `buildSendBody 带上会话令牌与 bot 身份`() {
        val body = WeChatProtocol.buildSendBody(
            toUserId = "u@im.wechat",
            contextToken = "ctx",
            text = "好呀",
            channelVersion = "1.10.13",
            clientId = "qiqi-weixin:1-abc",
        )
        val msg = body["msg"]!!.jsonObject
        assertEquals("u@im.wechat", msg["to_user_id"]!!.jsonPrimitive.content)
        assertEquals("ctx", msg["context_token"]!!.jsonPrimitive.content)
        assertEquals(2, msg["message_type"]!!.jsonPrimitive.int)
        assertEquals(2, msg["message_state"]!!.jsonPrimitive.int)
        val item = msg["item_list"]!!.jsonArray[0].jsonObject
        assertEquals(1, item["type"]!!.jsonPrimitive.int)
        assertEquals("好呀", item["text_item"]!!.jsonObject["text"]!!.jsonPrimitive.content)
        assertEquals("1.10.13", body["base_info"]!!.jsonObject["channel_version"]!!.jsonPrimitive.content)
    }

    @Test
    fun `buildSendBody 支持生成中与完成两种状态`() {
        val generating = WeChatProtocol.buildSendBody(
            toUserId = "u@im.wechat",
            contextToken = "ctx",
            text = "缓存(Captured)",
            channelVersion = "2.4.10",
            clientId = "c1",
            messageState = WeChatProtocol.STATE_GENERATING,
        )
        assertEquals(
            1,
            generating["msg"]!!.jsonObject["message_state"]!!.jsonPrimitive.int,
        )
    }

    @Test
    fun `judgeSend 只有 message_id 才算送达`() {
        val delivered = WeChatProtocol.judgeSend(
            200,
            WeChatProtocol.parseObject("""{"message_id":7495842118583015944}"""),
        )
        assertTrue(delivered.accepted)
        assertTrue(delivered.delivered)

        val acceptedOnly = WeChatProtocol.judgeSend(200, WeChatProtocol.parseObject("""{"ret":0}"""))
        assertTrue(acceptedOnly.accepted)
        assertEquals(false, acceptedOnly.delivered)

        val expired = WeChatProtocol.judgeSend(
            200,
            WeChatProtocol.parseObject("""{"errcode":-14,"errmsg":"session timeout"}"""),
        )
        assertEquals(false, expired.accepted)
        assertTrue(expired.detail.contains("-14"))

        assertEquals(false, WeChatProtocol.judgeSend(502, null).accepted)
    }

    @Test
    fun `buildQrCodeBody 最多带十个本机 token`() {
        val body = WeChatProtocol.buildQrCodeBody((1..12).map { "t$it" })
        assertEquals(10, body["local_token_list"]!!.jsonArray.size)
    }
}
