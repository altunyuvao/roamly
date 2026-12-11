package com.roamly.app.domain.repository

import com.roamly.app.model.Interest

/** The signed-in user's interests. Failures are returned as [com.roamly.app.model.InterestsException]. */
interface InterestsRepository {
    /** The interests currently stored for the user. Unknown keys in the database are ignored. */
    suspend fun getMyInterests(): Result<Set<Interest>>

    /**
     * Makes the stored interests equal [selected]: inserts the newly selected ones and deletes the
     * deselected ones, leaving unchanged rows alone. Returns the stored set on success.
     */
    suspend fun saveMyInterests(selected: Set<Interest>): Result<Set<Interest>>
}
