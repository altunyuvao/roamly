package com.roamly.app.ui.map

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A real place (from OpenStreetMap) that the Places agent found for the trip's city. */
data class MapPlace(
    val name: String,
    val category: String,
    val lat: Double,
    val lon: Double,
    /** The plan day this place belongs to, when known. */
    val day: Int? = null,
)

data class MapPoint(val lat: Double, val lon: Double)

/** [center] is the city centre; [places] may be empty when the map data source was unavailable. */
data class MapData(val center: MapPoint?, val places: List<MapPlace>)

private val MapJson = Json { ignoreUnknownKeys = true }

@Serializable
private data class MapDataDto(
    val places: List<PlaceDto> = emptyList(),
    val center: PointDto? = null,
)

@Serializable
private data class PlaceDto(
    val name: String,
    val category: String = "",
    val lat: Double,
    val lon: Double,
    val day: Int? = null,
)

@Serializable
private data class PointDto(val lat: Double, val lon: Double)

/** Reads the places and centre out of the saved structured plan; null when the JSON is unusable. */
fun parseMapData(planJson: String): MapData? = try {
    val dto = MapJson.decodeFromString<MapDataDto>(planJson)
    MapData(
        center = dto.center?.let { MapPoint(it.lat, it.lon) },
        places = dto.places
            .filter { it.name.isNotBlank() && it.lat in -90.0..90.0 && it.lon in -180.0..180.0 }
            .map { MapPlace(it.name, it.category, it.lat, it.lon, it.day) },
    )
} catch (e: IllegalArgumentException) {
    // SerializationException is an IllegalArgumentException.
    null
}
