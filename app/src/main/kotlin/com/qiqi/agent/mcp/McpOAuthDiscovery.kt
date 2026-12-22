package com.qiqi.agent.mcp

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * 远程 MCP 的 OAuth 自动发现。
 *
 * 目录里的应用只给了一个 MCP 地址（如 https://mcp.notion.com/mcp），
 * 授权地址、token 地址、client_id 都得现问：
 * 1. 取 `/.well-known/oauth-protected-resource` 找到授权服务器
 * 2. 取授权服务器的 `/.well-known/oauth-authorization-server`
 * 3. 有 registration_endpoint 就动态注册一个客户端，拿 client_id
 *
 * 这是 MCP 规范里的标准发现流程，不依赖任何预置配置。
 */
object McpOAuthDiscovery {

    data class Discovered(
        val authUrl: String,
        val tokenUrl: String,
        val clientId: String,
        val scope: String = "",
    )

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun discover(serverUrl: String, redirectUri: String): Discovered =
        withContext(Dispatchers.IO) {
            val origin = originOf(serverUrl)
            val resource = getJson("$origin/.well-known/oauth-protected-resource")
                ?: getJson("$origin/.well-known/oauth-protected-resource/mcp")
            val authServers = resource?.get("authorization_servers")?.jsonArray
                ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                .orEmpty()
            val issuer = authServers.firstOrNull() ?: origin

            val meta = getJson("$issuer/.well-known/oauth-authorization-server")
                ?: getJson("$issuer/.well-known/openid-configuration")
                ?: error("没有找到授权服务器信息（$issuer）")
            val authUrl = meta["authorization_endpoint"]?.jsonPrimitive?.contentOrNull
                ?: error("授权服务器没有给出授权地址")
            val tokenUrl = meta["token_endpoint"]?.jsonPrimitive?.contentOrNull
                ?: error("授权服务器没有给出 token 地址")
            val registration = meta["registration_endpoint"]?.jsonPrimitive?.contentOrNull

            val scopes = meta["scopes_supported"]?.jsonArray
                ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                .orEmpty()
            val preferred = resource?.get("scopes_supported")?.jsonArray
                ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                .orEmpty()
            val scope = (preferred.ifEmpty { scopes }).joinToString(" ")

            val clientId = if (registration != null) {
                register(registration, redirectUri) ?: error("动态注册客户端失败")
            } else {
                error("该服务要求预先注册客户端，暂不支持自动接入")
            }
            Discovered(authUrl, tokenUrl, clientId, scope)
        }

    private fun originOf(url: String): String {
        val uri = android.net.Uri.parse(url)
        val scheme = uri.scheme ?: "https"
        val host = uri.host ?: return url.trimEnd('/')
        val port = if (uri.port > 0) ":${uri.port}" else ""
        return "$scheme://$host$port"
    }

    private fun getJson(url: String): JsonObject? {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .get()
            .build()
        return runCatching {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val text = response.body?.string().orEmpty()
                json.parseToJsonElement(text).jsonObject
            }
        }.getOrNull()
    }

    private fun register(registrationUrl: String, redirectUri: String): String? {
        val body = buildJsonObject {
            put("client_name", "七七")
            put("redirect_uris", kotlinx.serialization.json.buildJsonArray {
                add(kotlinx.serialization.json.JsonPrimitive(redirectUri))
            })
            put("grant_types", kotlinx.serialization.json.buildJsonArray {
                add(kotlinx.serialization.json.JsonPrimitive("authorization_code"))
                add(kotlinx.serialization.json.JsonPrimitive("refresh_token"))
            })
            put("response_types", kotlinx.serialization.json.buildJsonArray {
                add(kotlinx.serialization.json.JsonPrimitive("code"))
            })
            put("token_endpoint_auth_method", "none")
        }
        val request = Request.Builder()
            .url(registrationUrl)
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return runCatching {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val text = response.body?.string().orEmpty()
                json.parseToJsonElement(text).jsonObject["client_id"]
                    ?.jsonPrimitive?.contentOrNull
            }
        }.getOrNull()
    }
}
