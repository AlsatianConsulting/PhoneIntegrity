package dev.alsatianconsulting.phoneintegrity.util

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object AppJson {
    val instance: Json = Json {
        prettyPrint = false
        encodeDefaults = true
        explicitNulls = false
        ignoreUnknownKeys = true
    }
}

object CanonicalJson {
    fun canonicalize(element: JsonElement): String = when (element) {
        is JsonObject -> element.entries.sortedBy { it.key }
            .joinToString(separator = ",", prefix = "{", postfix = "}") { (key, value) ->
                "${quote(key)}:${canonicalize(value)}"
            }
        is JsonArray -> element.joinToString(separator = ",", prefix = "[", postfix = "]") { canonicalize(it) }
        is JsonPrimitive -> element.toString()
    }

    fun simplePayload(vararg pairs: Pair<String, String>): JsonObject = buildJsonObject {
        pairs.forEach { (key, value) -> put(key, value) }
    }

    private fun quote(value: String): String = Json.encodeToString(kotlinx.serialization.serializer(), value)
}
