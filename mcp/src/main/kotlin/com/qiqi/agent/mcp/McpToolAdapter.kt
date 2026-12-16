package com.qiqi.agent.mcp

import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.core.tool.Tool
import com.qiqi.agent.core.tool.ToolRegistry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.buildJsonObject

/** 服务器配置。用户在设置里填的就是这些。 */
data class McpServerConfig(
    val id: String,
    val name: String,
    val url: String = "",
    val headers: Map<String, String> = emptyMap(),
    val command: List<String> = emptyList(),
    val env: Map<String, String> = emptyMap(),
    val enabled: Boolean = true,
    /** 认证方式：none / bearer / oauth。 */
    val authType: String = "none",
    /** OAuth：授权服务器地址，例如 https://auth.example.com/authorize */
    val authUrl: String = "",
    /** OAuth：获取 token 的地址，例如 https://auth.example.com/token */
    val tokenUrl: String = "",
    /** OAuth：客户端 id。 */
    val clientId: String = "",
    /** OAuth：客户端密钥（公开客户端可空）。 */
    val clientSecret: String = "",
    /** OAuth：回调地址，应用注册的 redirect_uri。 */
    val redirectUri: String = "qiqi://mcp/callback",
    /** OAuth：请求的 scope，空格分隔。 */
    val scope: String = "",
    /** OAuth：已获取的 access token，连接时自动刷新。 */
    val accessToken: String = "",
    /** OAuth：refresh token，用于 access token 过期后刷新。 */
    val refreshToken: String = "",
) {
    val isHttp: Boolean get() = url.isNotBlank()
    val isStdio: Boolean get() = command.isNotEmpty()
    val isValid: Boolean get() = isHttp || isStdio
}

/**
 * 把一个 MCP 服务器上的工具包装成普通 Tool。
 *
 * 工具名加服务器前缀（`notion__search`），避免多个服务器出现同名工具时互相覆盖。
 * 前缀用双下划线是因为 MCP 工具名本身可能含单下划线。
 */
class McpToolAdapter(
    private val client: McpClient,
    private val serverId: String,
    private val serverName: String,
    private val info: McpToolInfo,
    private val requireApproval: Boolean,
) : Tool {

    override val spec = ToolSpec(
        name = qualify(serverId, info.name),
        description = buildString {
            append(info.description.ifBlank { info.name })
            append("（来自 MCP 服务器「$serverName」）")
        },
        parameters = info.inputSchema,
        risk = if (requireApproval) ToolRisk.SENSITIVE_WRITE else ToolRisk.READ_ONLY,
    )

    override suspend fun execute(arguments: String): ToolResult {
        val parsed: JsonObject = if (arguments.isBlank()) {
            buildJsonObject { }
        } else {
            runCatching { Json.parseToJsonElement(arguments).jsonObject }.getOrElse {
                return ToolResult("", "参数不是合法 JSON：${it.message}", isError = true)
            }
        }
        return try {
            val result = client.callTool(info.name, parsed)
            ToolResult("", result.text, isError = result.isError)
        } catch (e: McpException) {
            ToolResult("", "MCP 调用失败：${e.message}", isError = true)
        }
    }

    companion object {
        fun qualify(serverId: String, toolName: String): String = "${serverId}__$toolName"
    }
}

/** 一个已连接的服务器。 */
class McpConnection(
    val config: McpServerConfig,
    val client: McpClient,
    val tools: List<McpToolInfo>,
) {
    fun toRegistry(requireApproval: Boolean): ToolRegistry = ToolRegistry(
        tools.map { info ->
            McpToolAdapter(client, config.id, config.name, info, requireApproval)
        }
    )
}

/**
 * 管理所有 MCP 服务器的连接生命周期。
 *
 * 连接失败不能影响其他服务器：一个配错的地址不该让整个应用不可用，
 * 所以每个服务器的错误单独记录，界面按服务器展示状态。
 */
class McpManager {

    private val connections = mutableMapOf<String, McpConnection>()
    private val errors = mutableMapOf<String, String>()

    /** 连接一个服务器并发现其工具。失败时记录错误并返回 null。 */
    suspend fun connect(config: McpServerConfig, requireApproval: Boolean = false): McpConnection? {
        if (!config.isValid) {
            errors[config.id] = "配置不完整：需要地址或启动命令"
            return null
        }
        disconnect(config.id)

        val transport = if (config.isHttp) {
            HttpTransport(config.url, config.headers)
        } else {
            StdioTransport(config.command, env = config.env)
        }
        val client = McpClient(transport)

        return try {
            val tools = client.listTools()
            val connection = McpConnection(config, client, tools)
            connections[config.id] = connection
            errors.remove(config.id)
            connection
        } catch (e: Exception) {
            errors[config.id] = e.message ?: "连接失败"
            runCatching { client.close() }
            null
        }
    }

    /** 断开连接。close 是挂起函数，必须在协程里调用。 */
    suspend fun disconnect(serverId: String) {
        connections.remove(serverId)?.let { connection ->
            runCatching { connection.client.close() }
        }
    }

    suspend fun disconnectAll() {
        connections.keys.toList().forEach { disconnect(it) }
    }

    fun connection(serverId: String): McpConnection? = connections[serverId]

    fun error(serverId: String): String? = errors[serverId]

    fun connectedServers(): List<McpConnection> = connections.values.toList()

    /** 把所有已连接服务器的工具合成一个注册表。 */
    fun registry(requireApproval: Boolean = false): ToolRegistry {
        val tools = connections.values.flatMap { connection ->
            connection.tools.map { info ->
                McpToolAdapter(
                    client = connection.client,
                    serverId = connection.config.id,
                    serverName = connection.config.name,
                    info = info,
                    requireApproval = requireApproval,
                )
            }
        }
        return ToolRegistry(tools)
    }

    /** 工具总数，用于界面展示。 */
    fun toolCount(): Int = connections.values.sumOf { it.tools.size }

    /** 已连接服务器的 id 集合。 */
    fun connectedIds(): Set<String> = connections.keys.toSet()

    /** 某个服务器提供的工具；未连接时为空。供 mcp_list_servers 使用。 */
    fun registryOf(serverId: String): List<com.qiqi.agent.core.tool.Tool> {
        val connection = connections[serverId] ?: return emptyList()
        return connection.tools.map { info ->
            McpToolAdapter(connection.client, serverId, connection.config.name, info, requireApproval = false)
        }
    }
}
