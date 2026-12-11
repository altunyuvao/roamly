package com.roamly.app.domain.repository

import com.roamly.app.model.PlaceSuggestion

interface PlaceSearchRepository {
    /** Cities matching [query], best match first; an empty list when nothing matches or the lookup fails. */
    suspend fun searchCities(query: String): List<PlaceSuggestion>

    /** A photo URL for the English Wikipedia article [wikiTitle], or null. Results are cached. */
    suspend fun cityPhotoUrl(wikiTitle: String): String?

    /**
     * Finds [query] (a place name) near the given centre, or null. Used to put the plan's places on the
     * map from the phone, because the cloud servers of the geocoder are unreliable.
     */
    suspend fun geocodePlace(query: String, centerLat: Double, centerLon: Double): Pair<Double, Double>?
}
