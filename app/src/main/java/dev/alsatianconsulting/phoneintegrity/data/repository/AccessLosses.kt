package dev.alsatianconsulting.phoneintegrity.data.repository

import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent
import dev.alsatianconsulting.phoneintegrity.util.AppJson
import dev.alsatianconsulting.phoneintegrity.util.PermissionAccessLossClassifier
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

object AccessLosses {
    fun lostAccess(event: IntegrityEvent): List<String> {
        val payload = runCatching { AppJson.instance.parseToJsonElement(event.payloadJson).jsonObject }
            .getOrDefault(JsonObject(emptyMap()))
        if (event.eventType in PermissionAccessLossClassifier.eventTypes()) {
            return listOfNotNull((payload["access"] as? JsonPrimitive)?.contentOrNull)
                .filter { it.isNotBlank() }
        }
        if (event.eventType != "permission_state_changed") return emptyList()
        return (payload["lostAccess"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            .filter { it.isNotBlank() }
            .distinct()
    }
}
