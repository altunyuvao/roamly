package com.roamly.app.model

import java.time.LocalDate

/**
 * Another traveller who is going to the same city on overlapping dates and also opted in.
 * Only what the find_trip_buddies function returns is ever shown: no e-mail, no full name.
 */
data class TripBuddy(
    val userId: String,
    val displayName: String,
    val travelStyle: TravelStyle?,
    val city: String?,
    val bio: String?,
    val tripStart: LocalDate,
    val tripEnd: LocalDate,
    val overlapDays: Int,
    val sharedInterests: List<Interest>,
)

enum class BuddyError { NotSignedIn, Network, Unknown }

class BuddyException(val error: BuddyError, cause: Throwable? = null) : Exception(error.name, cause)
