package com.roamly.app.data.repository

import com.roamly.app.domain.repository.ProfileRepository
import com.roamly.app.model.BudgetPreference
import com.roamly.app.model.Profile
import com.roamly.app.model.ProfileError
import com.roamly.app.model.ProfileException
import com.roamly.app.model.ProfileUpdate
import com.roamly.app.model.TravelStyle
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

private const val PROFILES_TABLE = "profiles"
private const val UNIQUE_VIOLATION = "23505"

// PostgREST codes for a missing or expired JWT.
private val SESSION_ERROR_CODES = setOf("PGRST301", "PGRST302", "PGRST303")

/** Reads and writes public.profiles. RLS limits every request to the signed-in user's own row. */
class ProfileRepositoryImpl @Inject constructor(
    private val auth: Auth,
    private val postgrest: Postgrest,
    private val storage: io.github.jan.supabase.storage.Storage,
) : ProfileRepository {

    override suspend fun getMyProfile(): Result<Profile?> = runProfileCatching {
        val userId = currentUserId()
        postgrest.from(PROFILES_TABLE)
            .select { filter { eq("id", userId) } }
            .decodeSingleOrNull<ProfileDto>()
            ?.toProfile()
    }

    override suspend fun uploadAvatar(jpeg: ByteArray): Result<String> = runProfileCatching {
        val userId = currentUserId()
        val bucket = storage.from("avatars")
        val path = "$userId/avatar.jpg"
        bucket.upload(path, jpeg) { upsert = true }
        // The file name never changes, so a version number makes the app fetch the new picture.
        val url = bucket.publicUrl(path) + "?v=" + System.currentTimeMillis()
        postgrest.from(PROFILES_TABLE).update({ set("avatar_url", url) }) { filter { eq("id", userId) } }
        url
    }

    override suspend fun saveMyProfile(update: ProfileUpdate): Result<Profile> = runProfileCatching {
        val userId = currentUserId()
        val row = ProfileWriteDto(
            id = userId,
            fullName = update.fullName,
            username = update.username,
            bio = update.bio,
            city = update.city,
            travelStyle = update.travelStyle?.value,
            budgetPreference = update.budgetPreference?.value,
        )
        // Update first so an existing row is never duplicated; insert only when the user has no row yet.
        val saved = postgrest.from(PROFILES_TABLE)
            .update(row) {
                select()
                filter { eq("id", userId) }
            }
            .decodeSingleOrNull<ProfileDto>()
            ?: postgrest.from(PROFILES_TABLE)
                .insert(row) { select() }
                .decodeSingle<ProfileDto>()
        saved.toProfile()
    }

    /** The profile id always comes from the authenticated session, never from user input. */
    private fun currentUserId(): String =
        auth.currentUserOrNull()?.id ?: throw ProfileException(ProfileError.NotSignedIn)

    private inline fun <T> runProfileCatching(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: ProfileException) {
        Result.failure(e)
    } catch (e: Exception) {
        Result.failure(ProfileException(e.toProfileError(), e))
    }
}

private fun Exception.toProfileError(): ProfileError = when (this) {
    is PostgrestRestException -> when {
        code == UNIQUE_VIOLATION && (error.contains("username") || details.toString().contains("username")) ->
            ProfileError.UsernameTaken
        code in SESSION_ERROR_CODES -> ProfileError.NotSignedIn
        else -> ProfileError.Unknown
    }
    // Covers supabase-kt's HttpRequestException and Ktor timeouts.
    is IOException -> ProfileError.Network
    else -> ProfileError.Unknown
}

@Serializable
private data class ProfileDto(
    val id: String,
    @SerialName("full_name") val fullName: String? = null,
    val username: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val bio: String? = null,
    val city: String? = null,
    @SerialName("travel_style") val travelStyle: String? = null,
    @SerialName("budget_preference") val budgetPreference: String? = null,
) {
    fun toProfile() = Profile(
        id = id,
        fullName = fullName,
        username = username,
        avatarUrl = avatarUrl,
        bio = bio,
        city = city,
        travelStyle = TravelStyle.fromValue(travelStyle),
        budgetPreference = BudgetPreference.fromValue(budgetPreference),
    )
}

/**
 * The columns the app writes. No defaults, so cleared fields are sent as null. avatar_url,
 * created_at and updated_at are left to the database.
 */
@Serializable
private data class ProfileWriteDto(
    val id: String,
    @SerialName("full_name") val fullName: String,
    val username: String,
    val bio: String?,
    val city: String?,
    @SerialName("travel_style") val travelStyle: String?,
    @SerialName("budget_preference") val budgetPreference: String?,
)
