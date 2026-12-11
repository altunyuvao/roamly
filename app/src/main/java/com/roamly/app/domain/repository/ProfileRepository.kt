package com.roamly.app.domain.repository

import com.roamly.app.model.Profile
import com.roamly.app.model.ProfileUpdate

/** The signed-in user's profile. Failures are returned as [com.roamly.app.model.ProfileException]. */
interface ProfileRepository {
    /** Returns null when the user has no profile row yet. */
    suspend fun getMyProfile(): Result<Profile?>

    /** Updates the user's profile row, or creates it if there is none yet. */
    suspend fun saveMyProfile(update: ProfileUpdate): Result<Profile>
}
