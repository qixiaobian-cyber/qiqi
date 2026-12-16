package com.qiqi.agent.mcp

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.buildJsonObject
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * MCP 的 OAuth 授权。
 *
 * 流程与手机端 ChatGPT 一致：
 * 1. 构造授权 URL（含 client_id、redirect_uri、scope），交给浏览器打开
 * 2. 用户在浏览器里登录并同意
 * 3. 服务端重定向到 redirect_uri，URL 里带 code
 * 4. 应用捕获 code，换取 access token
 * 5. access token 过期后用 refresh token 刷新
 *
 * 回调地址用自定义 scheme `qiqi://mcp/callback`，在 AndroidManifest 里注册，
 * 浏览器重定向时系统会把 Intent 派给 MainActivity。
 */
class OAuthClient(
    private val context: Context,
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build(),
) {

    data class Config(
        val authUrl: String,
        val tokenUrl: String,
        val clientId: String,
        val clientSecret: String = "",
        val redirectUri: String = "qiqi://mcp/callback",
        val scope: String = "",
    )

    data class Tokens(
        val accessToken: String,
        val refreshToken: String? = null,
        val expiresIn: Long = 0,
        val obtainedAt: Long = System.currentTimeMillis(),
    )

    /** 构造授权 URL 并让浏览器打开。返回 state 供回调时校验。 */
    fun authorize(config: Config): String {
        val state = java.util.UUID.randomUUID().toString().substring(0, 8)
        val builder = Uri.parse(config.authUrl).buildUpon()
            .appendQueryParameter("client_id", config.clientId)
            .appendQueryParameter("redirect_uri", config.redirectUri)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("state", state)
        if (config.scope.isNotBlank()) {
            builder.appendQueryParameter("scope", config.scope)
        }
        val url = builder.build().toString()
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return state
    }

    /** 从回调 Intent 里提取 code 与 state；不是回调时返回 null。 */
    fun parseCallback(intent: Intent?): Pair<String, String>? {
        val uri = intent?.data ?: return null
        if (uri.scheme != "qiqi" || uri.host != "mcp") return null
        val code = uri.getQueryParameter("code") ?: return null
        val state = uri.getQueryParameter("state") ?: ""
        return code to state
    }

    /** 用授权码换 access token。 */
    suspend fun exchangeCode(config: Config, code: String): Tokens = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", config.redirectUri)
            .add("client_id", config.clientId)
            .apply {
                if (config.clientSecret.isNotBlank()) add("client_secret", config.clientSecret)
            }
            .build()
        val request = Request.Builder()
            .url(config.tokenUrl)
            .post(body)
            .header("Content-Type", "application/x-www-form-urlencoded")
            .build()
        try {
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw McpException("换取 token 失败（HTTP ${response.code}）：${text.take(200)}")
                }
                val json = Json.parseToJsonElement(text).jsonObject
                val access = json["access_token"]?.jsonPrimitive?.contentOrNull
                    ?: throw McpException("响应里没有 access_token：${text.take(200)}")
                val refresh = json["refresh_token"]?.jsonPrimitive?.contentOrNull
                val expiresIn = json["expires_in"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
                Tokens(access, refresh, expiresIn)
            }
        } catch (e: IOException) {
            throw McpException("网络请求失败：${e.message}")
        }
    }

    /** 用 refresh token 刷新 access token。 */
    suspend fun refresh(config: Config, refreshToken: String): Tokens = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .add("client_id", config.clientId)
            .apply {
                if (config.clientSecret.isNotBlank()) add("client_secret", config.clientSecret)
            }
            .build()
        val request = Request.Builder()
            .url(config.tokenUrl)
            .post(body)
            .header("Content-Type", "application/x-www-form-urlencoded")
            .build()
        try {
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw McpException("刷新 token 失败（HTTP ${response.code}）：${text.take(200)}")
                }
                val json = Json.parseToJsonElement(text).jsonObject
                val access = json["access_token"]?.jsonPrimitive?.contentOrNull
                    ?: throw McpException("响应里没有 access_token")
                val newRefresh = json["refresh_token"]?.jsonPrimitive?.contentOrNull
                val expiresIn = json["expires_in"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
                Tokens(access, newRefresh ?: refreshToken, expiresIn)
            }
        } catch (e: IOException) {
            throw McpException("网络请求失败：${e.message}")
        }
    }

    /** access token 是否即将过期（留 60 秒余量）。 */
    fun isExpired(tokens: Tokens): Boolean {
        if (tokens.expiresIn <= 0) return false
        return System.currentTimeMillis() - tokens.obtainedAt >= (tokens.expiresIn - 60) * 1000
    }
}
