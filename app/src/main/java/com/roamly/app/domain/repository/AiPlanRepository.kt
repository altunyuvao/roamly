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
}
