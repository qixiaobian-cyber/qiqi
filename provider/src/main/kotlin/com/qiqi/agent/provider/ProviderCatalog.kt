package com.qiqi.agent.provider

/**
 * 内置供应商模板。
 *
 * 只是「新增供应商」时的预填值，用户可改任意字段；运行时以用户保存的
 * [ProviderProfile] 为准，不看这个目录。
 */
data class ProviderPreset(
    val id: String,
    val label: String,
    val protocol: ProviderProtocol,
    val baseUrl: String,
    val suggestedModels: List<String>,
)

object ProviderCatalog {

    val presets: List<ProviderPreset> = listOf(
        ProviderPreset(
            id = "custom",
            label = "自定义供应商",
            protocol = ProviderProtocol.OPENAI,
            baseUrl = "",
            suggestedModels = emptyList(),
        ),
        ProviderPreset(
            id = "deepseek",
            label = "DeepSeek",
            protocol = ProviderProtocol.OPENAI,
            baseUrl = "https://api.deepseek.com/v1",
            suggestedModels = listOf("deepseek-chat", "deepseek-reasoner"),
        ),
        ProviderPreset(
            id = "dashscope",
            label = "通义千问（阿里云百炼）",
            protocol = ProviderProtocol.OPENAI,
            baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
            suggestedModels = listOf("qwen-max", "qwen-plus", "qwen-turbo", "qwen-vl-max"),
        ),
        ProviderPreset(
            id = "moonshot",
            label = "Kimi（月之暗面）",
            protocol = ProviderProtocol.OPENAI,
            baseUrl = "https://api.moonshot.cn/v1",
            suggestedModels = listOf("moonshot-v1-8k", "moonshot-v1-32k", "moonshot-v1-128k"),
        ),
        ProviderPreset(
            id = "zhipu",
            label = "智谱 GLM",
            protocol = ProviderProtocol.OPENAI,
            baseUrl = "https://open.bigmodel.cn/api/paas/v4",
            suggestedModels = listOf("glm-4-plus", "glm-4-air", "glm-4-flash"),
        ),
        ProviderPreset(
            id = "minimax",
            label = "MiniMax",
            protocol = ProviderProtocol.OPENAI,
            baseUrl = "https://api.minimax.chat/v1",
            suggestedModels = listOf("abab6.5s-chat"),
        ),
        ProviderPreset(
            id = "siliconflow",
            label = "硅基流动",
            protocol = ProviderProtocol.OPENAI,
            baseUrl = "https://api.siliconflow.cn/v1",
            suggestedModels = listOf("Qwen/Qwen2.5-72B-Instruct", "deepseek-ai/DeepSeek-V3"),
        ),
        ProviderPreset(
            id = "openai",
            label = "OpenAI",
            protocol = ProviderProtocol.OPENAI,
            baseUrl = "https://api.openai.com/v1",
            suggestedModels = listOf("gpt-4o", "gpt-4o-mini", "o3-mini"),
        ),
        ProviderPreset(
            id = "anthropic",
            label = "Anthropic",
            protocol = ProviderProtocol.ANTHROPIC,
            baseUrl = "https://api.anthropic.com/v1",
            suggestedModels = listOf("claude-sonnet-4-20250514", "claude-opus-4-20250514"),
        ),
        ProviderPreset(
            id = "gemini",
            label = "Google Gemini",
            protocol = ProviderProtocol.GEMINI,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            suggestedModels = listOf("gemini-2.5-pro", "gemini-2.5-flash"),
        ),
        ProviderPreset(
            id = "openrouter",
            label = "OpenRouter",
            protocol = ProviderProtocol.OPENAI,
            baseUrl = "https://openrouter.ai/api/v1",
            suggestedModels = listOf("anthropic/claude-sonnet-4", "openai/gpt-4o"),
        ),
        ProviderPreset(
            id = "ollama",
            label = "Ollama（本机）",
            protocol = ProviderProtocol.OPENAI,
            baseUrl = "http://127.0.0.1:11434/v1",
            suggestedModels = listOf("qwen2.5:7b", "llama3.1:8b"),
        ),
    )

    fun find(id: String): ProviderPreset? = presets.firstOrNull { it.id == id }
}
