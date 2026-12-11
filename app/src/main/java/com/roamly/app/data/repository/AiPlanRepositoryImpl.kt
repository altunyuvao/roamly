package com.roamly.app.data.repository

import com.roamly.app.domain.repository.AiPlanRepository
import com.roamly.app.model.AiPlanError
import com.roamly.app.model.AiPlanException
import com.roamly.app.model.AiTripPlan
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.functions.functions
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

private const val FUNCTION_NAME = "generate-trip-plan"

private val ResponseJson = Json { ignoreUnknownKeys = true }

/**
 * Calls the Edge Function with the signed-in user's session (the Functions plugin attaches the access
 * token). The Gemini key lives only in the function's secrets. Plans are kept in memory for now.
 */
@Singleton
class AiPlanRepositoryImpl @Inject constructor(
    private val client: SupabaseClient,
) : AiPlanRepository {

    private val cache = ConcurrentHashMap<String, AiTripPlan>()

    override fun getCachedPlan(tripId: String): AiTripPlan? = cache[tripId]

    override suspend fun generatePlan(tripId: String): Result<AiTripPlan> = try {
        val response = client.functions.invoke(
            function = FUNCTION_NAME,
            body = GeneratePlanRequest(tripId = tripId),
        )
        if (!response.status.isSuccess()) throw AiPlanException(response.status.value.toPlanError())
        val plan = ResponseJson.decodeFromString<GeneratePlanResponse>(response.bodyAsText())
            .plan?.trim().orEmpty()
        if (plan.isEmpty()) throw AiPlanException(AiPlanError.EmptyResponse)
        val result = AiTripPlan(tripId = tripId, text = plan)
        cache[tripId] = result
        Result.success(result)
    } catch (e: CancellationException) {
        throw e
    } catch (e: AiPlanException) {
        Result.failure(e)
    } catch (e: RestException) {
        Result.failure(AiPlanException(e.statusCode.toPlanError(), e))
    } catch (e: IOException) {
        // Covers supabase-kt's HttpRequestException and Ktor timeouts.
        Result.failure(AiPlanException(AiPlanError.Network, e))
    } catch (e: Exception) {
        // Includes a body that isn't the expected JSON.
        Result.failure(AiPlanException(AiPlanError.Unknown, e))
    }
}

private fun Int.toPlanError(): AiPlanError = when (this) {
    401 -> AiPlanError.NotSignedIn
    404 -> AiPlanError.NotFound
    429 -> AiPlanError.QuotaExceeded
    502 -> AiPlanError.AiServiceUnavailable
    else -> AiPlanError.Unknown
}

/** The only thing sent to the function: the selected trip's id. */
@Serializable
private data class GeneratePlanRequest(@SerialName("trip_id") val tripId: String)

@Serializable
private data class GeneratePlanResponse(
    @SerialName("trip_id") val tripId: String? = null,
    val plan: String? = null,
)
