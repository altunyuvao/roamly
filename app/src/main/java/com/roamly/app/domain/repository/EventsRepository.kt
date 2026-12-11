package com.roamly.app.domain.repository

import com.roamly.app.model.TripEvent

interface EventsRepository {
    /** Events near the trip's destination during the trip's dates. Failures carry an [com.roamly.app.model.EventsException]. */
    suspend fun loadEvents(tripId: String): Result<List<TripEvent>>
}
