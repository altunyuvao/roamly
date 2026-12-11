package com.roamly.app.domain.repository

import com.roamly.app.model.PlaceSuggestion

interface PlaceSearchRepository {
    /** Cities matching [query], best match first; an empty list when nothing matches or the lookup fails. */
    suspend fun searchCities(query: String): List<PlaceSuggestion>

    /** A photo URL for the English Wikipedia article [wikiTitle], or null. Results are cached. */
    suspend fun cityPhotoUrl(wikiTitle: String): String?
}
