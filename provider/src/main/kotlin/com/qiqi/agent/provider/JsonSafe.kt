package com.qiqi.agent.provider

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * 宽容的 JSON 取值。
 *
 * 各家中转网关的返回并不严格：可选字段常常显式给出 `null` 而不是省略。
 * 直接用 `jsonObject` / `jsonArray` 强转会在 `JsonNull` 上抛异常，所以统一
 * 经过这里取值——类型不符时当作「字段不存在」，而不是让整个响应失败。
 */
internal object JsonSafe {

    fun JsonElement?.objOrNull(): JsonObject? = this as? JsonObject

    fun JsonElement?.arrOrNull(): JsonArray? = this as? JsonArray

    fun JsonElement?.strOrNull(): String? {
        val primitive = this as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return primitive.contentOrNull
    }

    fun JsonElement?.intOrNull(): Int? {
        val primitive = this as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return primitive.intOrNull
    }
}
