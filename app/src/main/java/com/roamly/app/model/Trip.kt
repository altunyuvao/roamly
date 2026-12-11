package com.roamly.app.model

import java.time.LocalDate

/** A row of public.trips. [userId] is always the authenticated user's id. */
data class Trip(
    val id: String,
    val userId: String,
    val destinationCity: String,
    val destinationCountry: String,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val budget: TripBudget,
    val notes: String?,
    /** Opt-in to be found by (and to find) other travellers on the same dates; see find_trip_buddies. */
    val lookingForBuddy: Boolean = false,
)

/** The user-editable trip fields. Neither the id nor the owner is part of it. */
data class TripDraft(
    val destinationCity: String,
    val destinationCountry: String,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val budget: TripBudget,
    val notes: String?,
)

/** [value] is what is stored in trips.budget_preference (the column allows only these values). */
enum class TripBudget(val value: String) {
    Low("low"),
    Medium("medium"),
    High("high"),
    ;

    companion object {
        fun fromValue(value: String?): TripBudget? = entries.firstOrNull { it.value == value }
    }
}

/** Backend-agnostic trip failures the UI knows how to explain. */
enum class TripError {
    NotSignedIn,
    NotFound,
    Network,
    Unknown,
}

class TripException(val error: TripError, cause: Throwable? = null) : Exception(error.name, cause)
