package com.roamly.app.model

/** An AI-generated plan for one trip. [text] is the Turkish plan exactly as the Edge Function returned it. */
data class AiTripPlan(
    val tripId: String,
    val text: String,
    /** The structured plan (days and parts) as a JSON string; null for plain-text plans. */
    val json: String? = null,
)

/** Backend-agnostic AI plan failures the UI knows how to explain. */
enum class AiPlanError {
    NotSignedIn,
    NotFound,
    QuotaExceeded,
    AiServiceUnavailable,
    Network,
    EmptyResponse,
    Unknown,
}

class AiPlanException(val error: AiPlanError, cause: Throwable? = null) : Exception(error.name, cause)

/** A plan place whose position was found. */
data class FoundPlace(val name: String, val category: String, val lat: Double, val lon: Double, val day: Int?)
