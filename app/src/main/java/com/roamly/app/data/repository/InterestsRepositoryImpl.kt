package com.roamly.app.data.repository

import com.roamly.app.domain.repository.InterestsRepository
import com.roamly.app.model.Interest
import com.roamly.app.model.InterestsError
import com.roamly.app.model.InterestsException
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

private const val INTERESTS_TABLE = "user_interests"

// PostgREST codes for a missing or expired JWT.
private val SESSION_ERROR_CODES = setOf("PGRST301", "PGRST302", "PGRST303")

/** Reads and writes public.user_interests. RLS limits every request to the signed-in user's rows. */
class InterestsRepositoryImpl @Inject constructor(
    private val auth: Auth,
    private val postgrest: Postgrest,
) : InterestsRepository {

    override suspend fun getMyInterests(): Result<Set<Interest>> = runInterestsCatching {
        fetchStored(currentUserId())
    }

    override suspend fun saveMyInterests(selected: Set<Interest>): Result<Set<Interest>> = runInterestsCatching {
        val userId = currentUserId()
        // Diff against the database, not against what the screen loaded, so a stale screen never
        // creates duplicates or re-deletes rows.
        val stored = fetchStored(userId)
        val toInsert = selected - stored
        val toDelete = stored - selected

        if (toInsert.isNotEmpty()) {
            postgrest.from(INTERESTS_TABLE)
                .insert(toInsert.map { InterestWriteDto(userId = userId, interestKey = it.key) })
        }
        if (toDelete.isNotEmpty()) {
            postgrest.from(INTERESTS_TABLE).delete {
                filter {
                    eq("user_id", userId)
                    isIn("interest_key", toDelete.map { it.key })
                }
            }
        }
        // Report what is really stored rather than assuming the writes did what we expect.
        fetchStored(userId)
    }

    private suspend fun fetchStored(userId: String): Set<Interest> =
        postgrest.from(INTERESTS_TABLE)
            .select { filter { eq("user_id", userId) } }
            .decodeList<InterestDto>()
            .mapNotNull { Interest.fromKey(it.interestKey) }
            .toSet()

    /** The user id always comes from the authenticated session, never from user input. */
    private fun currentUserId(): String =
        auth.currentUserOrNull()?.id ?: throw InterestsException(InterestsError.NotSignedIn)

    private inline fun <T> runInterestsCatching(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: InterestsException) {
        Result.failure(e)
    } catch (e: Exception) {
        Result.failure(InterestsException(e.toInterestsError(), e))
    }
}

private fun Exception.toInterestsError(): InterestsError = when (this) {
    is PostgrestRestException ->
        if (code in SESSION_ERROR_CODES) InterestsError.NotSignedIn else InterestsError.Unknown
    // Covers supabase-kt's HttpRequestException and Ktor timeouts.
    is IOException -> InterestsError.Network
    else -> InterestsError.Unknown
}

@Serializable
private data class InterestDto(
    @SerialName("interest_key") val interestKey: String,
)

/** created_at is left to the database default. */
@Serializable
private data class InterestWriteDto(
    @SerialName("user_id") val userId: String,
    @SerialName("interest_key") val interestKey: String,
)
