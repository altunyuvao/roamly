package com.roamly.app.domain.repository

import com.roamly.app.model.AiPlanError

data class ChatTurn(val fromUser: Boolean, val text: String)

/**
 * A change to the saved plan that the assistant prepared (for example "make it cheaper" or "redo day 3").
 * Nothing is saved until the user accepts it; see [AiPlanRepository.applyPlan].
 */
data class PlanProposal(val tripId: String, val summary: String, val planText: String, val planJson: String)

data class AssistantReply(val text: String, val proposal: PlanProposal? = null)

/** Failures are returned as [com.roamly.app.model.AiPlanException]. */
interface AssistantRepository {
    /** Sends the conversation so far (last turn from the user) and returns the assistant's reply. */
    suspend fun reply(history: List<ChatTurn>, tripId: String?): Result<AssistantReply>
}
