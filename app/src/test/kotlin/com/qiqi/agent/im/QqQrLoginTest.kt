package com.qiqi.agent.im

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class QqQrLoginTest {

    /** 按官方布局加密：12 字节 IV + ciphertext + 16 字节 GCM tag。 */
    private fun encrypt(secret: String, key: ByteArray): String {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(128, iv),
        )
        // JCE 的 doFinal 会把 tag 接在密文后面，正好符合官方的「IV + ct + tag」布局
        val payload = cipher.doFinal(secret.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(iv + payload)
    }

    @Test
    fun `用任务密钥解出 AppSecret`() {
        val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val encrypted = encrypt("super-secret-value", key)
        assertEquals(
            "super-secret-value",
            QqQrLogin.decryptSecret(encrypted, Base64.getEncoder().encodeToString(key)),
        )
    }

    @Test
    fun `密钥不匹配或密文损坏时返回 null 而不是抛异常`() {
        val key = ByteArray(32) { it.toByte() }
        val encrypted = encrypt("secret", key)
        val wrongKey = Base64.getEncoder().encodeToString(ByteArray(32) { (it + 1).toByte() })
        assertNull(QqQrLogin.decryptSecret(encrypted, wrongKey))
        assertNull(QqQrLogin.decryptSecret("not-base64!!", Base64.getEncoder().encodeToString(key)))
        assertNull(QqQrLogin.decryptSecret(encrypted, "short-key"))
        // 只有 IV，没有密文与 tag
        assertNull(
            QqQrLogin.decryptSecret(
                Base64.getEncoder().encodeToString(ByteArray(12)),
                Base64.getEncoder().encodeToString(key),
            ),
        )
    }

    @Test
    fun `扫码链接带 task_id 与 source，_wv 为 2`() {
        val url = QqQrLogin.connectUrl("abc123")
        assertTrue(url.startsWith("https://q.qq.com/qqbot/openclaw/connect.html?"))
        assertTrue(url.contains("task_id=abc123"))
        assertTrue(url.contains("source=qiqi"))
        assertTrue(url.contains("_wv=2"))
        // task_id 来自远端，必须转义
        assertTrue(QqQrLogin.connectUrl("a&b=c").contains("task_id=a%26b%3Dc"))
    }
}
