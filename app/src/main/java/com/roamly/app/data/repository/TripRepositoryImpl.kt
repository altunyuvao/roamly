package com.roamly.app.data.repository

import com.roamly.app.domain.repository.TripRepository
import com.roamly.app.model.Trip
import com.roamly.app.model.TripBudget
import com.roamly.app.model.TripDraft
import com.roamly.app.model.TripError
import com.roamly.app.model.TripException
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

private const val TRIPS_TABLE = "trips"

// PostgREST codes for a missing or expired JWT.
private val SESSION_ERROR_CODES = setOf("PGRST301", "PGRST302", "PGRST303")

/**
 * Reads and writes public.trips. Every query also filters on the session's user id, on top of RLS,
 * and the user id written on insert is always the session's, never a caller-supplied one.
 */
class TripRepositoryImpl @Inject constructor(
    private val auth: Auth,
    private val postgrest: Postgrest,
) : TripRepository {

    override suspend fun getMyTrips(): Result<List<Trip>> = runTripCatching {
        val userId = currentUserId()
        postgrest.from(TRIPS_TABLE)
            .select {
                filter { eq("user_id", userId) }
                order("start_date", Order.ASCENDING)
                order("end_date", Order.ASCENDING)
            }
            .decodeList<TripDto>()
            .map { it.toTrip() }
    }

    override suspend fun getTrip(id: String): Result<Trip> = runTripCatching {
        val userId = currentUserId()
        postgrest.from(TRIPS_TABLE)
            .select {
                filter {
                    eq("id", id)
                    eq("user_id", userId)
                }
            }
            .decodeSingleOrNull<TripDto>()
            ?.toTrip()
            ?: throw TripException(TripError.NotFound)
    }

    override suspend fun createTrip(draft: TripDraft): Result<Trip> = runTripCatching {
        val userId = currentUserId()
        postgrest.from(TRIPS_TABLE)
            .insert(TripInsertDto.of(userId, draft)) { select() }
            .decodeSingle<TripDto>()
            .toTrip()
    }

    override suspend fun updateTrip(id: String, draft: TripDraft): Result<Trip> = runTripCatching {
        val userId = currentUserId()
        // user_id is not in the payload, so the owner can't change; the filter pins id and owner.
        postgrest.from(TRIPS_TABLE)
            .update(TripUpdateDto.of(draft)) {
                select()
                filter {
                    eq("id", id)
                    eq("user_id", userId)
                }
            }
            .decodeSingleOrNull<TripDto>()
            ?.toTrip()
            ?: throw TripException(TripError.NotFound)
    }

    override suspend fun setLookingForBuddy(id: String, value: Boolean): Result<Trip> = runTripCatching {
        val userId = currentUserId()
        postgrest.from(TRIPS_TABLE)
            .update(BuddyFlagUpdateDto(value)) {
                select()
                filter {
                    eq("id", id)
                    eq("user_id", userId)
                }
            }
            .decodeSingleOrNull<TripDto>()
            ?.toTrip()
            ?: throw TripException(TripError.NotFound)
    }

    override suspend fun deleteTrip(id: String): Result<Unit> = runTripCatching {
        val userId = currentUserId()
        val deleted = postgrest.from(TRIPS_TABLE)
            .delete {
                select()
                filter {
                    eq("id", id)
                    eq("user_id", userId)
                }
            }
            .decodeList<TripDto>()
        if (deleted.isEmpty()) throw TripException(TripError.NotFound)
    }

    /** The owner id always comes from the authenticated session, never from user input. */
    private fun currentUserId(): String =
        auth.currentUserOrNull()?.id ?: throw TripException(TripError.NotSignedIn)

    private inline fun <T> runTripCatching(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: TripException) {
        Result.failure(e)
    } catch (e: Exception) {
        Result.failure(TripException(e.toTripError(), e))
    }
}

private fun Exception.toTripError(): TripError = when (this) {
    is PostgrestRestException ->
        if (code in SESSION_ERROR_CODES) TripError.NotSignedIn else TripError.Unknown
    // Covers supabase-kt's HttpRequestException and Ktor timeouts.
    is IOException -> TripError.Network
    else -> TripError.Unknown
}

@Serializable
private data class TripDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("destination_city") val destinationCity: String,
    @SerialName("destination_country") val destinationCountry: String,
    @SerialName("start_date") val startDate: String,
    @SerialName("end_date") val endDate: String,
    @SerialName("budget_preference") val budgetPreference: String,
    val notes: String? = null,
    @SerialName("looking_for_buddy") val lookingForBuddy: Boolean = false,
) {
    fun toTrip(): Trip = Trip(
        id = id,
        userId = userId,
        destinationCity = destinationCity,
        destinationCountry = destinationCountry,
        // A DATE column comes back as yyyy-MM-dd.
        startDate = LocalDate.parse(startDate),
        endDate = LocalDate.parse(endDate),
        budget = TripBudget.fromValue(budgetPreference) ?: TripBudget.Medium,
        notes = notes,
        lookingForBuddy = lookingForBuddy,
    )
}

@Serializable
private data class BuddyFlagUpdateDto(@SerialName("looking_for_buddy") val lookingForBuddy: Boolean)

/** No defaults: a cleared note is sent as null. id and created_at are left to the database. */
@Serializable
private data class TripInsertDto(
    @SerialName("user_id") val userId: String,
    @SerialName("destination_city") val destinationCity: String,
    @SerialName("destination_country") val destinationCountry: String,
    @SerialName("start_date") val startDate: String,
    @SerialName("end_date") val endDate: String,
    @SerialName("budget_preference") val budgetPreference: String,
    val notes: String?,
) {
    companion object {
        fun of(userId: String, d: TripDraft) = TripInsertDto(
            userId = userId,
            destinationCity = d.destinationCity,
            destinationCountry = d.destinationCountry,
            startDate = d.startDate.toString(),
            endDate = d.endDate.toString(),
            budgetPreference = d.budget.value,
            notes = d.notes,
        )
    }
}

@Serializable
private data class TripUpdateDto(
    @SerialName("destination_city") val destinationCity: String,
    @SerialName("destination_country") val destinationCountry: String,
    @SerialName("start_date") val startDate: String,
    @SerialName("end_date") val endDate: String,
    @SerialName("budget_preference") val budgetPreference: String,
    val notes: String?,
    @SerialName("updated_at") val updatedAt: String,
) {
    companion object {
        fun of(d: TripDraft) = TripUpdateDto(
            destinationCity = d.destinationCity,
            destinationCountry = d.destinationCountry,
            startDate = d.startDate.toString(),
            endDate = d.endDate.toString(),
            budgetPreference = d.budget.value,
            notes = d.notes,
            updatedAt = Instant.now().toString(),
        )
    }
}
