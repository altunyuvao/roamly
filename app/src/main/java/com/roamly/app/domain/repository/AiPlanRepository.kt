package com.roamly.app.domain.repository

import com.roamly.app.model.AiTripPlan

interface AiPlanRepository {
    /** The plan generated or loaded earlier in this app session, if any. */
    fun getCachedPlan(tripId: String): AiTripPlan?

    /**
     * The plan saved for this trip in the database (memory first). Null when there is none or it
     * can't be read right now; the caller then falls back to generating a new one.
     */
    suspend fun loadSavedPlan(tripId: String): AiTripPlan?

    /**
     * Asks the "generate-trip-plan" Edge Function for a plan; only the trip id is sent. A successful
     * plan is also saved to the database, replacing any earlier plan for the same trip.
     */
    suspend fun generatePlan(tripId: String): Result<AiTripPlan>

    /**
     * Rewrites only [day] of the saved plan ("generate-trip-plan" with a day), following the optional
     * [instruction] (e.g. "rainy day, indoor places"). The merged plan replaces the saved one.
     */
    suspend fun regenerateDay(tripId: String, day: Int, instruction: String): Result<AiTripPlan>

    /**
     * Stores places found on the phone into the saved plan (adds them to "places", empties "unplaced") so
     * the lookup is done only once. [places] are (name, category, lat, lon, day).
     */
    suspend fun savePlacesIntoPlan(tripId: String, places: List<com.roamly.app.model.FoundPlace>)

    /** Saves a plan the user accepted (for example an assistant proposal) as the trip's current plan. */
    suspend fun applyPlan(tripId: String, text: String, json: String): Result<Unit>
}
