package com.roamly.app.domain.repository

import com.roamly.app.model.Trip
import com.roamly.app.model.TripDraft

/** The signed-in user's trips. Failures are returned as [com.roamly.app.model.TripException]. */
interface TripRepository {
    /** The user's trips, earliest start date first. */
    suspend fun getMyTrips(): Result<List<Trip>>

    suspend fun getTrip(id: String): Result<Trip>

    /** Creates a trip owned by the signed-in user. */
    suspend fun createTrip(draft: TripDraft): Result<Trip>

    /** Updates the trip's fields. Its id and owner never change. */
    suspend fun updateTrip(id: String, draft: TripDraft): Result<Trip>

    /** Turns "looking for a travel buddy" on or off for one trip. */
    suspend fun setLookingForBuddy(id: String, value: Boolean): Result<Trip>

    suspend fun deleteTrip(id: String): Result<Unit>
}
