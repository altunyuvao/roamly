package com.roamly.app.data.repository

import com.roamly.app.domain.repository.AssistantReply
import com.roamly.app.domain.repository.AssistantRepository
import com.roamly.app.domain.repository.PlanProposal
import com.roamly.app.domain.repository.ChatTurn
import com.roamly.app.model.AiPlanError
import com.roamly.app.model.AiPlanException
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

private const val FUNCTION_NAME = "trip-assistant"
private val ResponseJson = Json { ignoreUnknownKeys = true }

/** Chat with the "trip-assistant" Edge Function; the Gemini key stays in the function's secrets. */
@Singleton
class AssistantRepositoryImpl @Inject constructor(
    private val client: SupabaseClient,
) : AssistantRepository {

    override suspend fun reply(history: List<ChatTurn>, tripId: String?): Result<AssistantReply> = try {
        val response = client.functions.invoke(
            function = FUNCTION_NAME,
            body = ChatRequest(
                messages = history.map { ChatMessage(if (it.fromUser) "user" else "assistant", it.text) },
                tripId = tripId,
            ),
        )
        if (!response.status.isSuccess()) throw AiPlanException(response.status.value.toError())
        val body = ResponseJson.decodeFromString<ChatResponse>(response.bodyAsText())
        val text = body.reply?.trim().orEmpty()
        if (text.isEmpty()) throw AiPlanException(AiPlanError.EmptyResponse)
        val proposal = body.proposal?.let { p ->
            val planJson = p.planJson?.toString()
            if (body.tripId != null && planJson != null && !p.plan.isNullOrBlank()) {
                PlanProposal(body.tripId, p.summary.orEmpty(), p.plan.trim(), planJson)
            } else {
                null
            }
        }
        Result.success(AssistantReply(text, proposal))
    } catch (e: CancellationException) {
        throw e
    } catch (e: AiPlanException) {
        Result.failure(e)
    } catch (e: RestException) {
        Result.failure(AiPlanException(e.statusCode.toError(), e))
    } catch (e: IOException) {
        Result.failure(AiPlanException(AiPlanError.Network, e))
    } catch (e: Exception) {
        Result.failure(AiPlanException(AiPlanError.Unknown, e))
    }
}

private fun Int.toError(): AiPlanError = when (this) {
    401 -> AiPlanError.NotSignedIn
    404 -> AiPlanError.NotFound
    429 -> AiPlanError.QuotaExceeded
    502 -> AiPlanError.AiServiceUnavailable
    else -> AiPlanError.Unknown
}

@Serializable
private data class ChatMessage(val role: String, val text: String)

@Serializable
private data class ChatRequest(
    val messages: List<ChatMessage>,
    @SerialName("trip_id") val tripId: String? = null,
)

@Serializable
private data class ProposalDto(
    val summary: String? = null,
    val plan: String? = null,
    @SerialName("plan_json") val planJson: kotlinx.serialization.json.JsonElement? = null,
)

@Serializable
private data class ChatResponse(
    val reply: String? = null,
    @SerialName("trip_id") val tripId: String? = null,
    val proposal: ProposalDto? = null,
)
