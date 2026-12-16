package com.qiqi.agent.im

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 支持的 IM 渠道。微信走腾讯官方 iLink Bot（扫码登录），飞书暂未实现。 */
enum class ImChannel(val id: String, val displayName: String, val available: Boolean) {
    TELEGRAM("telegram", "Telegram", true),
    QQ("qq", "QQ", true),
    WECHAT("wechat", "微信", true),
    FEISHU("feishu", "飞书", false);

    companion object {
        fun of(id: String): ImChannel? = entries.firstOrNull { it.id == id }
    }
}

/**
 * 一个渠道的配置。
 *
 * 密钥（token / secret）不进这里，单独存 [ImStore] 的加密偏好；
 * 这份结构只放可展示、可导出的元数据。
 */
@Serializable
data class ImAccount(
    val channelId: String,
    /** Telegram 填 bot token 里的 username 部分不必填；QQ 填 AppID。 */
    val accountId: String = "",
    /** 绑定的 Bot 身份；为空表示跟随当前活跃 Bot。 */
    val botId: String? = null,
    val enabled: Boolean = false,
    /** 最近一次连接结果，给设置页展示，不参与逻辑。 */
    val status: String = "未配置",
    val updatedAt: Long = 0,
) {
    val channel: ImChannel? get() = ImChannel.of(channelId)
}

/** 落盘状态：只保留各渠道一条配置。 */
@Serializable
data class ImState(
    val accounts: List<ImAccount> = emptyList(),
) {
    fun account(channelId: String): ImAccount? = accounts.firstOrNull { it.channelId == channelId }

    /** 设置页那一行显示的摘要。 */
    fun describe(): String {
        val on = accounts.filter { it.enabled && it.channel?.available == true }
        return when {
            on.isEmpty() -> "接入 Telegram、QQ 等渠道"
            else -> on.joinToString("、") { it.channel?.displayName ?: it.channelId } + " 已启用"
        }
    }
}

/**
 * IM 接入的存储。
 *
 * 分成两层：`qiqi_im` 放渠道元数据（可读），`qiqi_im_secrets` 用
 * EncryptedSharedPreferences 放 token / secret。列表页无需解密即可渲染，
 * 密钥只在真正建连时读出来。
 */
class ImStore(context: Context) {

    private val appContext = context.applicationContext
    private val plain = appContext.getSharedPreferences("qiqi_im", Context.MODE_PRIVATE)

    private val secure by lazy {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            "qiqi_im_secrets",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(): ImState {
        val raw = plain.getString(KEY_STATE, null) ?: return ImState()
        return runCatching { json.decodeFromString(ImState.serializer(), raw) }
            .getOrElse { ImState() }
    }

    fun save(state: ImState) {
        plain.edit()
            .putString(KEY_STATE, json.encodeToString(ImState.serializer(), state))
            .apply()
    }

    /** 写入或更新单个渠道配置，其余渠道保持不变。 */
    fun upsert(account: ImAccount): ImState {
        val current = load()
        val existing = current.accounts.firstOrNull { it.channelId == account.channelId }
        val merged = if (existing == null) {
            current.accounts + account
        } else {
            current.accounts.map { if (it.channelId == account.channelId) account else it }
        }
        val next = current.copy(accounts = merged.sortedBy { it.channelId })
        save(next)
        return next
    }

    fun secretKey(channelId: String, field: String): String = "${channelId}_$field"

    fun secret(channelId: String, field: String): String? =
        runCatching { secure.getString(secretKey(channelId, field), null) }.getOrNull()

    fun putSecret(channelId: String, field: String, value: String?) {
        runCatching {
            val editor = secure.edit()
            if (value.isNullOrBlank()) {
                editor.remove(secretKey(channelId, field))
            } else {
                editor.putString(secretKey(channelId, field), value)
            }
            editor.apply()
        }
    }

    /** 清掉某渠道的全部密钥，用于「断开连接」。 */
    fun clearSecrets(channelId: String) {
        runCatching {
            val editor = secure.edit()
            secure.all.keys
                .filter { it.startsWith("${channelId}_") }
                .forEach { editor.remove(it) }
            editor.apply()
        }
    }

    /** 渠道的运行态（游标、账号 ID 一类非敏感值）：不进加密库，也不进 [ImState]。 */
    fun runtime(channelId: String, key: String): String? =
        plain.getString("${channelId}_$key", null)

    fun putRuntime(channelId: String, key: String, value: String?) {
        val editor = plain.edit()
        if (value.isNullOrBlank()) editor.remove("${channelId}_$key")
        else editor.putString("${channelId}_$key", value)
        editor.apply()
    }

    fun clearRuntime(channelId: String) {
        val editor = plain.edit()
        plain.all.keys
            .filter { it.startsWith("${channelId}_") }
            .forEach { editor.remove(it) }
        editor.apply()
    }

    private companion object {
        const val KEY_STATE = "state"
    }
}
