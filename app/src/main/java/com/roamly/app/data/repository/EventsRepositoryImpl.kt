package com.roamly.app.data.repository

import com.roamly.app.domain.repository.EventsRepository
import com.roamly.app.model.EventsError
import com.roamly.app.model.EventsException
import com.roamly.app.model.TripEvent
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.functions.functions
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

private const val EVENTS_FUNCTION = "get-trip-events"

private val EventsJson = Json { ignoreUnknownKeys = true }

/** Calls the get-trip-events Edge Function; the Ticketmaster key stays in the function's secrets. */
@Singleton
class EventsRepositoryImpl @Inject constructor(
    private val client: SupabaseClient,
) : EventsRepository {

    override suspend fun loadEvents(tripId: String): Result<List<TripEvent>> = try {
        val response = client.functions.invoke(
            function = EVENTS_FUNCTION,
            body = EventsRequest(tripId = tripId),
        )
        if (!response.status.isSuccess()) throw EventsException(response.status.value.toEventsError())
        val body = EventsJson.decodeFromString<EventsResponse>(response.bodyAsText())
        Result.success(body.events.mapNotNull { it.toDomain() })
    } catch (e: CancellationException) {
        throw e
    } catch (e: EventsException) {
        Result.failure(e)
    } catch (e: RestException) {
        Result.failure(EventsException(e.statusCode.toEventsError(), e))
    } catch (e: IOException) {
        Result.failure(EventsException(EventsError.Network, e))
    } catch (e: Exception) {
        Result.failure(EventsException(EventsError.Unknown, e))
    }
}

private fun Int.toEventsError(): EventsError = when (this) {
    401 -> EventsError.NotSignedIn
    404 -> EventsError.NotFound
    429 -> EventsError.QuotaExceeded
    502 -> EventsError.ServiceUnavailable
    503 -> EventsError.NotConfigured
    else -> EventsError.Unknown
}

@Serializable
private data class EventsRequest(@SerialName("trip_id") val tripId: String)

@Serializable
private data class EventsResponse(val events: List<EventDto> = emptyList())

@Serializable
private data class EventDto(
    val id: String = "",
    val name: String = "",
    val category: String = "",
    val date: String = "",
    val time: String? = null,
    val venue: String? = null,
    val city: String? = null,
    val url: String? = null,
    @SerialName("price_min") val priceMin: Double? = null,
    @SerialName("price_max") val priceMax: Double? = null,
    val currency: String? = null,
) {
    fun toDomain(): TripEvent? {
        if (name.isBlank() || date.isBlank()) return null
        return TripEvent(
            id = id, name = name, category = category, date = date, time = time, venue = venue, city = city,
            // Only http(s) links are ever opened.
            url = url?.takeIf { it.startsWith("https://") || it.startsWith("http://") },
            priceMin = priceMin, priceMax = priceMax, currency = currency,
        )
    }
}
