package com.roamly.app.domain.repository

import com.roamly.app.model.AiTripPlan

interface AiPlanRepository {
    /** The plan generated earlier in this app session, if any. Plans are not persisted yet. */
    fun getCachedPlan(tripId: String): AiTripPlan?

    /** Asks the "generate-trip-plan" Edge Function for a plan; only the trip id is sent. */
    suspend fun generatePlan(tripId: String): Result<AiTripPlan>
}
