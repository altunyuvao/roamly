package com.roamly.app.model

/** One concert / show / game from the events function. Every field except id, name and date may be missing. */
data class TripEvent(
    val id: String,
    val name: String,
    val category: String,
    /** ISO date (yyyy-MM-dd) in the event's local time. */
    val date: String,
    /** HH:mm local time, or null when the organiser has not announced one. */
    val time: String?,
    val venue: String?,
    val city: String?,
    val url: String?,
    val priceMin: Double?,
    val priceMax: Double?,
    val currency: String?,
)

enum class EventsError { NotConfigured, QuotaExceeded, ServiceUnavailable, NotFound, NotSignedIn, Network, Unknown }

class EventsException(val error: EventsError, cause: Throwable? = null) : Exception(error.name, cause)
