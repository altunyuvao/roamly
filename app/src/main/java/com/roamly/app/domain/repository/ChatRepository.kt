package com.roamly.app.domain.repository

import com.roamly.app.model.ChatMessage
import com.roamly.app.model.Conversation

/** Messages between travel buddies. Failures are returned as [com.roamly.app.model.BuddyException]. */
interface ChatRepository {
    suspend fun conversations(): Result<List<Conversation>>

    /** The conversation with [partnerId], oldest first. */
    suspend fun messages(partnerId: String): Result<List<ChatMessage>>

    suspend fun send(partnerId: String, body: String): Result<Unit>

    /** Marks everything [partnerId] sent to the user as read. */
    suspend fun markRead(partnerId: String): Result<Unit>
}
