package com.roamly.app.data.repository

import com.roamly.app.data.net.getJson
import com.roamly.app.domain.repository.PlaceSearchRepository
import com.roamly.app.model.PlaceSuggestion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

/** City search with Open-Meteo geocoding and city photos from Wikipedia; both are free and key-less. */
@Singleton
class PlaceSearchRepositoryImpl @Inject constructor() : PlaceSearchRepository {

    private val photoCache = ConcurrentHashMap<String, String>()
    private val missingPhotos = ConcurrentHashMap.newKeySet<String>()

    override suspend fun searchCities(query: String): List<PlaceSuggestion> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2) return@withContext emptyList()
        try {
            val url = "https://geocoding-api.open-meteo.com/v1/search?count=8&language=${com.roamly.app.util.currentLanguage.tag}&format=json&name=" +
                URLEncoder.encode(q, "UTF-8")
            getJson(url).jsonObject["results"]?.jsonArray.orEmpty()
                .map { it.jsonObject }
                .mapNotNull { r ->
                    val name = r.str("name") ?: return@mapNotNull null
                    val country = r.str("country") ?: return@mapNotNull null
                    PlaceSuggestion(city = name, country = country, region = r.str("admin1"))
                }
                .distinctBy { Triple(it.city, it.country, it.region) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    override suspend fun cityPhotoUrl(wikiTitle: String): String? {
        photoCache[wikiTitle]?.let { return it }
        if (wikiTitle in missingPhotos) return null
        val found = withContext(Dispatchers.IO) {
            // English first (the catalog uses English titles); Turkish for names typed in Turkish.
            listOf("en", "tr").firstNotNullOfOrNull { lang ->
                try {
                    val title = URLEncoder.encode(wikiTitle.replace(' ', '_'), "UTF-8")
                    val obj = getJson("https://$lang.wikipedia.org/api/rest_v1/page/summary/$title").jsonObject
                    // The thumbnail is small; ask Wikimedia for a wider rendition of the same image.
                    obj["thumbnail"]?.jsonObject?.str("source")?.replace(Regex("/\\d+px-"), "/800px-")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }
        }
        if (found != null) photoCache[wikiTitle] = found else missingPhotos += wikiTitle
        return found
    }

    override suspend fun geocodePlace(query: String, centerLat: Double, centerLon: Double): Pair<Double, Double>? =
        withContext(Dispatchers.IO) {
            try {
                val d = 0.3
                val bbox = "${centerLon - d},${centerLat - d},${centerLon + d},${centerLat + d}"
                val url = "https://photon.komoot.io/api/?limit=1&lat=$centerLat&lon=$centerLon&bbox=$bbox&q=" +
                    URLEncoder.encode(query, "UTF-8")
                val coords = getJson(url).jsonObject["features"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("geometry")?.jsonObject?.get("coordinates")?.jsonArray
                val lon = (coords?.getOrNull(0) as? JsonPrimitive)?.content?.toDoubleOrNull()
                val lat = (coords?.getOrNull(1) as? JsonPrimitive)?.content?.toDoubleOrNull()
                if (lat != null && lon != null) lat to lon else null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
}
