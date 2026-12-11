package com.roamly.app.domain.repository

import com.roamly.app.model.AiPlanError

data class ChatTurn(val fromUser: Boolean, val text: String)

/** Failures are returned as [com.roamly.app.model.AiPlanException]. */
interface AssistantRepository {
    /** Sends the conversation so far (last turn from the user) and returns the assistant's reply. */
    suspend fun reply(history: List<ChatTurn>, tripId: String?): Result<String>
}
