package com.qiqi.agent.provider

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

data class ModelMetadata(
    val id: String,
    val kind: ModelKind? = null,
    val capabilities: Set<ModelCapability>? = null,
    val inputModalities: Set<ModelModality>? = null,
    val outputModalities: Set<ModelModality>? = null,
    val contextWindow: Int? = null,
    val maxOutputTokens: Int? = null,
) {
    fun applyTo(model: ModelProfile): ModelProfile = model.copy(
        kind = kind ?: model.kind,
        capabilities = capabilities ?: model.capabilities,
        inputModalities = inputModalities ?: model.inputModalities,
        outputModalities = outputModalities ?: model.outputModalities,
        contextWindow = contextWindow ?: model.contextWindow,
        maxOutputTokens = maxOutputTokens ?: model.maxOutputTokens,
    )

    fun profile(): ModelProfile = applyTo(
        inferModelMetadata(id).applyTo(ModelProfile(id = id, name = id)),
    )

    fun merge(fallback: ModelMetadata): ModelMetadata = copy(
        kind = kind ?: fallback.kind,
        capabilities = capabilities ?: fallback.capabilities,
        inputModalities = inputModalities ?: fallback.inputModalities,
        outputModalities = outputModalities ?: fallback.outputModalities,
        contextWindow = contextWindow ?: fallback.contextWindow,
        maxOutputTokens = maxOutputTokens ?: fallback.maxOutputTokens,
    )

    val hasDetails: Boolean
        get() = kind != null || capabilities != null || inputModalities != null ||
            outputModalities != null || contextWindow != null || maxOutputTokens != null
}

fun inferModelMetadata(id: String): ModelMetadata {
    val name = id.substringAfterLast('/').lowercase()
    val text = setOf(ModelModality.TEXT)
    val image = text + ModelModality.IMAGE
    val videoGenerator = name.startsWith("wan") && ("i2v" in name || "image-to-video" in name)
    if (videoGenerator) return ModelMetadata(
        id = id,
        kind = ModelKind.VIDEO,
        capabilities = emptySet(),
        inputModalities = image,
        outputModalities = setOf(ModelModality.VIDEO),
    )
    val imageGenerator = listOf(
        "gpt-image", "dall-e", "flux", "stable-diffusion", "sdxl", "seedream",
        "kolors", "imagen-", "ideogram", "recraft", "hidream", "cogview", "qwen-image",
    ).any(name::startsWith)
    if (imageGenerator) return ModelMetadata(
        id = id, kind = ModelKind.IMAGE, capabilities = emptySet(),
        inputModalities = if (name.startsWith("gpt-image") || "edit" in name) image else text,
        outputModalities = setOf(ModelModality.IMAGE),
    )
    if (name.startsWith("nano-banana") || (name.startsWith("gemini-") && "-image" in name)) {
        return ModelMetadata(id, ModelKind.CHAT, emptySet(), image, image)
    }
    if ("embedding" in name || name.startsWith("bge-") || name.startsWith("text-embedding")) {
        return ModelMetadata(id, ModelKind.EMBEDDING, emptySet(), text, text)
    }
    val knownChat = listOf(
        "gpt-", "chatgpt-", "o1", "o3", "o4", "claude-", "gemini-", "deepseek-",
        "qwen", "glm-", "kimi-", "moonshot-", "llama-", "mistral-", "pixtral-",
    ).any(name::startsWith)
    val vision = listOf("gpt-4o", "gpt-4.1", "gpt-5", "o3", "o4", "claude-", "gemini-", "pixtral-")
        .any(name::startsWith) || "-vl" in name || "vision" in name
    val reasoning = "reasoner" in name || "thinking" in name ||
        listOf("o1", "o3", "o4", "deepseek-r1", "gpt-5").any(name::startsWith)
    if (!knownChat && !vision && !reasoning) return ModelMetadata(id)
    return ModelMetadata(
        id = id,
        kind = ModelKind.CHAT,
        capabilities = buildSet {
            if (name.startsWith("gpt-") || name.startsWith("claude-") || name.startsWith("gemini-") || name.startsWith("qwen")) {
                add(ModelCapability.TOOLS)
            }
            if (reasoning) add(ModelCapability.REASONING)
        },
        inputModalities = if (vision) image else text,
        outputModalities = text,
    )
}

internal fun parseModelMetadata(protocol: ProviderProtocol, body: String): List<ModelMetadata> {
    val root = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return emptyList()
    val entries = root[if (protocol == ProviderProtocol.GEMINI) "models" else "data"] as? JsonArray
        ?: return emptyList()
    return entries.mapNotNull { element ->
        val entry = element as? JsonObject ?: return@mapNotNull null
        val id = entry.text(if (protocol == ProviderProtocol.GEMINI) "name" else "id")
            ?.removePrefix("models/")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val architecture = entry["architecture"] as? JsonObject
        val limits = entry["top_provider"] as? JsonObject
        val input = entry.modalities("input_modalities", "inputModalities") ?: architecture?.modalities("input_modalities")
            ?: architecture?.modalitySide(input = true)
        val output = entry.modalities("output_modalities", "outputModalities") ?: architecture?.modalities("output_modalities")
            ?: architecture?.modalitySide(input = false)
        val parameters = entry.strings("supported_parameters")
        val declaredCapabilities = entry.strings("capabilities")
        val capabilityObject = entry["capabilities"] as? JsonObject
        val capabilityNames = parameters ?: declaredCapabilities
        val capabilities = if (capabilityNames != null) buildSet {
            if (capabilityNames.any { it in setOf("tools", "tool_choice", "function_calling") }) add(ModelCapability.TOOLS)
            if (capabilityNames.any { it in setOf("reasoning", "reasoning_effort", "thinking") }) add(ModelCapability.REASONING)
        } else capabilityObject?.let { flags ->
            buildSet {
                if (flags.enabled("tools", "function_calling")) add(ModelCapability.TOOLS)
                if (flags.enabled("reasoning", "thinking")) add(ModelCapability.REASONING)
            }
        }
        val type = entry.text("type") ?: entry.text("kind")
        val methods = entry.strings("supportedGenerationMethods").orEmpty()
        val kind = when {
            type in setOf("embedding", "embeddings") || methods.any { it == "embedContent" || it == "batchEmbedContents" } -> ModelKind.EMBEDDING
            type in setOf("image", "image-generation") -> ModelKind.IMAGE
            type in setOf("video", "video-generation") || methods.any { it.contains("generateVideo", ignoreCase = true) } -> ModelKind.VIDEO
            type in setOf("chat", "text") -> ModelKind.CHAT
            output != null -> when {
                ModelModality.VIDEO in output -> ModelKind.VIDEO
                ModelModality.IMAGE in output && ModelModality.TEXT !in output -> ModelKind.IMAGE
                else -> ModelKind.CHAT
            }
            methods.any { it.equals("generateImages", ignoreCase = true) } -> ModelKind.IMAGE
            else -> null
        }
        ModelMetadata(
            id = id,
            kind = kind,
            capabilities = capabilities,
            inputModalities = input,
            outputModalities = output ?: when (kind) {
                ModelKind.IMAGE -> setOf(ModelModality.IMAGE)
                ModelKind.VIDEO -> setOf(ModelModality.VIDEO)
                else -> null
            },
            contextWindow = entry.positiveInt("context_length", "context_window", "inputTokenLimit", "max_input_tokens"),
            maxOutputTokens = entry.positiveInt("max_output_tokens", "outputTokenLimit", "max_tokens")
                ?: limits?.positiveInt("max_completion_tokens"),
        )
    }.distinctBy { it.id }.sortedBy { it.id }
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.strings(key: String): List<String>? = (this[key] as? JsonArray)?.mapNotNull {
    (it as? JsonPrimitive)?.contentOrNull
}

private fun JsonObject.modalities(vararg keys: String): Set<ModelModality>? {
    val values = keys.firstNotNullOfOrNull { strings(it) } ?: return null
    return ModelModality.from(values)
}

private fun JsonObject.modalitySide(input: Boolean): Set<ModelModality>? {
    val modality = text("modality") ?: return null
    val side = modality.split("->").getOrNull(if (input) 0 else 1) ?: return null
    if (side.isBlank()) return emptySet()
    val values = side.split('+').map { it.trim().lowercase() }
    if (values.isEmpty()) return null
    return ModelModality.from(values)
}

private fun JsonObject.positiveInt(vararg keys: String): Int? = keys.firstNotNullOfOrNull {
    (this[it] as? JsonPrimitive)?.intOrNull?.takeIf { value -> value > 0 }
}

private fun JsonObject.enabled(vararg keys: String): Boolean = keys.any {
    val value: JsonElement? = this[it]
    (value as? JsonPrimitive)?.booleanOrNull == true ||
        ((value as? JsonObject)?.get("supported") as? JsonPrimitive)?.booleanOrNull == true
}
