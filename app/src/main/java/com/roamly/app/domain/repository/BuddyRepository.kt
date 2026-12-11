package com.roamly.app.domain.repository

import com.roamly.app.model.TripBuddy

interface BuddyRepository {
    /**
     * Travellers heading to the same city on overlapping dates, best match first. Empty unless the
     * caller opted in for this trip too (the database enforces that).
     */
    suspend fun findBuddies(tripId: String): Result<List<TripBuddy>>
}
