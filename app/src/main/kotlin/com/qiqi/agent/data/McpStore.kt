package com.qiqi.agent.data

import android.content.Context
import com.qiqi.agent.mcp.McpServerConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class StoredMcpServer(
    val id: String,
    val name: String,
    val url: String = "",
    val headers: Map<String, String> = emptyMap(),
    val command: List<String> = emptyList(),
    val env: Map<String, String> = emptyMap(),
    val enabled: Boolean = true,
    val authType: String = "none",
    val authUrl: String = "",
    val tokenUrl: String = "",
    val clientId: String = "",
    val clientSecret: String = "",
    val redirectUri: String = "qiqi://mcp/callback",
    val scope: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
)

/** MCP 服务器配置的持久化。 */
class McpStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("qiqi_mcp", Context.MODE_PRIVATE)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(): List<McpServerConfig> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<StoredMcpServer>>(raw)
        }.getOrElse { emptyList() }.map { stored ->
            McpServerConfig(
                id = stored.id,
                name = stored.name,
                url = stored.url,
                headers = stored.headers,
                command = stored.command,
                env = stored.env,
                enabled = stored.enabled,
                authType = stored.authType,
                authUrl = stored.authUrl,
                tokenUrl = stored.tokenUrl,
                clientId = stored.clientId,
                clientSecret = stored.clientSecret,
                redirectUri = stored.redirectUri,
                scope = stored.scope,
                accessToken = stored.accessToken,
                refreshToken = stored.refreshToken,
            )
        }
    }

    fun save(servers: List<McpServerConfig>) {
        val stored = servers.map { config ->
            StoredMcpServer(
                id = config.id,
                name = config.name,
                url = config.url,
                headers = config.headers,
                command = config.command,
                env = config.env,
                enabled = config.enabled,
                authType = config.authType,
                authUrl = config.authUrl,
                tokenUrl = config.tokenUrl,
                clientId = config.clientId,
                clientSecret = config.clientSecret,
                redirectUri = config.redirectUri,
                scope = config.scope,
                accessToken = config.accessToken,
                refreshToken = config.refreshToken,
            )
        }
        prefs.edit().putString(
            KEY,
            json.encodeToString(
                kotlinx.serialization.builtins.ListSerializer(StoredMcpServer.serializer()),
                stored,
            ),
        ).apply()
    }

    private companion object {
        const val KEY = "servers"
    }
}
