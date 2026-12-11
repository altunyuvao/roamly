package com.roamly.app.data.repository

import com.roamly.app.domain.repository.BuddyRepository
import com.roamly.app.model.BuddyError
import com.roamly.app.model.BuddyException
import com.roamly.app.model.Interest
import com.roamly.app.model.TravelStyle
import com.roamly.app.model.TripBuddy
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.time.LocalDate
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

private val SESSION_ERROR_CODES = setOf("PGRST301", "PGRST302", "PGRST303")

/** Calls the find_trip_buddies database function; it decides who is visible, never the app. */
class BuddyRepositoryImpl @Inject constructor(
    private val postgrest: Postgrest,
) : BuddyRepository {

    override suspend fun findBuddies(tripId: String): Result<List<TripBuddy>> = try {
        val rows = postgrest.rpc(
            function = "find_trip_buddies",
            parameters = buildJsonObject { put("p_trip_id", tripId) },
        ).decodeList<BuddyDto>()
        Result.success(rows.map { it.toBuddy() })
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val error = when (e) {
            is PostgrestRestException -> if (e.code in SESSION_ERROR_CODES) BuddyError.NotSignedIn else BuddyError.Unknown
            is IOException -> BuddyError.Network
            else -> BuddyError.Unknown
        }
        Result.failure(BuddyException(error, e))
    }
}

@Serializable
private data class BuddyDto(
    @SerialName("buddy_user_id") val userId: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("travel_style") val travelStyle: String? = null,
    val city: String? = null,
    val bio: String? = null,
    @SerialName("trip_start") val tripStart: String,
    @SerialName("trip_end") val tripEnd: String,
    @SerialName("overlap_days") val overlapDays: Int,
    @SerialName("shared_interests") val sharedInterests: List<String> = emptyList(),
) {
    fun toBuddy() = TripBuddy(
        userId = userId,
        displayName = displayName,
        travelStyle = TravelStyle.fromValue(travelStyle),
        city = city?.takeIf { it.isNotBlank() },
        bio = bio?.takeIf { it.isNotBlank() },
        tripStart = LocalDate.parse(tripStart),
        tripEnd = LocalDate.parse(tripEnd),
        overlapDays = overlapDays,
        sharedInterests = sharedInterests.mapNotNull { Interest.fromKey(it) },
    )
}
