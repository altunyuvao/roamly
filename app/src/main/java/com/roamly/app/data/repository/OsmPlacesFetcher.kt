package com.roamly.app.data.repository

import com.roamly.app.data.net.postFormJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

private val ENDPOINTS = listOf(
    "https://overpass-api.de/api/interpreter",
    "https://overpass.kumi.systems/api/interpreter",
)

/** Only these OpenStreetMap tags are needed to sort places; everything else is dropped before sending. */
private val KEPT_TAGS = setOf(
    "name", "name:tr", "tourism", "historic", "natural", "leisure", "amenity", "fee", "charge", "wikidata", "wikipedia", "website",
)

/**
 * Runs an OpenStreetMap (Overpass) query from the phone. The cloud servers cannot reach this free service
 * reliably, so the phone fetches the real places and hands them to the planning agents.
 */
@Singleton
class OsmPlacesFetcher @Inject constructor() {

    /** The raw elements of the query result (trimmed to the needed tags), or null when no server answered. */
    suspend fun fetch(query: String): JsonArray? = withContext(Dispatchers.IO) {
        for (endpoint in ENDPOINTS) {
            try {
                val elements = postFormJson(endpoint, "data", query, TIMEOUT_MS).jsonObject["elements"]?.jsonArray
                if (elements != null) return@withContext JsonArray(elements.mapNotNull { compact(it) })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Try the next server.
            }
        }
        null
    }

    private fun compact(element: JsonElement): JsonObject? {
        val obj = element as? JsonObject ?: return null
        val tags = (obj["tags"] as? JsonObject)?.filterKeys { it in KEPT_TAGS }.orEmpty()
        val out = mutableMapOf<String, JsonElement>("tags" to JsonObject(tags))
        (obj["lat"] as? JsonPrimitive)?.let { out["lat"] = it }
        (obj["lon"] as? JsonPrimitive)?.let { out["lon"] = it }
        (obj["center"] as? JsonObject)?.let { out["center"] = it }
        return JsonObject(out)
    }

    private companion object {
        const val TIMEOUT_MS = 20_000
    }
}
