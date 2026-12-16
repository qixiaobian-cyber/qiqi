package com.qiqi.agent.provider

import com.qiqi.agent.provider.JsonSafe.arrOrNull
import com.qiqi.agent.provider.JsonSafe.objOrNull
import com.qiqi.agent.provider.JsonSafe.strOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale

/** 余额查询结果：成功时 [text] 是给人看的一句话，失败时是原因。 */
data class BalanceResult(val ok: Boolean, val text: String)

/**
 * 账户余额查询。
 *
 * 余额接口不在 OpenAI 兼容协议里，各家的路径与字段都不一样，只能按域名挑。
 * 认不出的供应商如实告知，而不是拿一个猜的地址去撞 404。
 */
object BalanceClient {

    private val http: OkHttpClient by lazy { OpenAiClient.defaultClient() }

    private data class Endpoint(val path: String, val parse: (JsonObject) -> String?)

    suspend fun query(profile: ProviderProfile): BalanceResult = withContext(Dispatchers.IO) {
        val endpoint = endpointFor(profile.baseUrl)
            ?: return@withContext BalanceResult(false, "这家供应商没有公开的余额接口")
        val url = rootOf(profile.baseUrl) + endpoint.path
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Authorization", "Bearer ${profile.apiKey.trim()}")
            .build()
        try {
            http.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext BalanceResult(false, "查询失败（HTTP ${response.code}）")
                }
                val json = runCatching { Json.parseToJsonElement(body).objOrNull() }.getOrNull()
                    ?: return@withContext BalanceResult(false, "返回的不是 JSON")
                val text = endpoint.parse(json)
                if (text.isNullOrBlank()) BalanceResult(false, "返回里没有余额字段")
                else BalanceResult(true, text)
            }
        } catch (e: IOException) {
            BalanceResult(false, "网络请求失败：${e.message}")
        }
    }

    /** 去掉末尾的 /v1 之类版本段，余额接口都挂在根上。 */
    internal fun rootOf(baseUrl: String): String {
        var url = baseUrl.trim().trimEnd('/')
        // 先长后短：/api/v1 吃完才轮到 /v1，否则会剩下一个 /api
        listOf("/api/v1", "/v1").forEach { suffix ->
            if (url.endsWith(suffix)) url = url.dropLast(suffix.length)
        }
        return url
    }

    private fun endpointFor(baseUrl: String): Endpoint? {
        val host = runCatching { java.net.URI(baseUrl.trim()).host.orEmpty() }.getOrDefault("")
        return when {
            host.endsWith("deepseek.com") -> Endpoint("/user/balance") { json ->
                val info = json["balance_infos"].arrOrNull()?.firstOrNull()?.objOrNull()
                val total = info?.get("total_balance").strOrNull()
                val currency = info?.get("currency").strOrNull().orEmpty()
                if (total == null) null else "$total $currency".trim()
            }

            host.endsWith("openrouter.ai") -> Endpoint("/api/v1/credits") { json ->
                val data = json["data"].objOrNull()
                val total = data?.get("total_credits").strOrNull()?.toDoubleOrNull()
                val used = data?.get("total_usage").strOrNull()?.toDoubleOrNull()
                if (total == null) null
                else {
                    val left = total - (used ?: 0.0)
                    "$" + String.format(Locale.US, "%.2f", left) + "（已用 $" +
                        String.format(Locale.US, "%.2f", used ?: 0.0) + "）"
                }
            }

            host.endsWith("siliconflow.cn") -> Endpoint("/v1/user/info") { json ->
                val data = json["data"].objOrNull()
                data?.get("totalBalance").strOrNull()?.let { "¥$it" }
                    ?: data?.get("balance").strOrNull()?.let { "¥$it" }
            }

            host.endsWith("moonshot.cn") -> Endpoint("/v1/users/me/balance") { json ->
                val data = json["data"].objOrNull()
                data?.get("available_balance").strOrNull()?.let { "¥$it" }
            }

            else -> null
        }
    }
}
