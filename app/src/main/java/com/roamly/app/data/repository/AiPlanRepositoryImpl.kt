package com.roamly.app.data.repository

import com.roamly.app.domain.repository.AiPlanRepository
import com.roamly.app.model.AiPlanError
import com.roamly.app.model.AiPlanException
import com.roamly.app.model.AiTripPlan
import com.roamly.app.model.FoundPlace
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.Postgrest
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import java.io.IOException
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

private const val FUNCTION_NAME = "generate-trip-plan"
private const val MIN_ELEMENTS = 15
private const val PLANS_TABLE = "trip_plans"

private val ResponseJson = Json { ignoreUnknownKeys = true }

/**
 * Calls the Edge Function with the signed-in user's session (the Functions plugin attaches the access
 * token). The Gemini key lives only in the function's secrets. Plans are saved to public.trip_plans (one per trip) and cached in memory.
 */
@Singleton
class AiPlanRepositoryImpl @Inject constructor(
    private val client: SupabaseClient,
    private val postgrest: Postgrest,
    private val osmFetcher: OsmPlacesFetcher,
) : AiPlanRepository {

    private val cache = ConcurrentHashMap<String, AiTripPlan>()

    override fun getCachedPlan(tripId: String): AiTripPlan? = cache[tripId]

    override suspend fun loadSavedPlan(tripId: String): AiTripPlan? {
        cache[tripId]?.let { return it }
        return try {
            postgrest.from(PLANS_TABLE)
                .select { filter { eq("trip_id", tripId) } }
                .decodeSingleOrNull<PlanRowDto>()
                ?.let { AiTripPlan(tripId = tripId, text = it.planText, json = it.planJson.asJsonString()) }
                ?.also { cache[tripId] = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** Insert or replace the row for this trip (trip_id is the primary key). RLS limits it to the owner's trips. */
    private suspend fun savePlan(plan: AiTripPlan) {
        try {
            postgrest.from(PLANS_TABLE).upsert(
                PlanRowDto(
                    tripId = plan.tripId,
                    planText = plan.text,
                    planJson = plan.json?.let { runCatching { ResponseJson.parseToJsonElement(it) }.getOrNull() },
                    updatedAt = Instant.now().toString(),
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Saving is best effort.
        }
    }

    override suspend fun savePlacesIntoPlan(tripId: String, places: List<FoundPlace>) {
        val current = cache[tripId] ?: return
        val obj = runCatching { ResponseJson.parseToJsonElement(current.json ?: return).jsonObject }.getOrNull() ?: return
        val added = places.map {
            buildJsonObject {
                put("name", it.name)
                put("category", it.category)
                put("lat", it.lat)
                put("lon", it.lon)
                it.day?.let { d -> put("day", d) }
            }
        }
        val existing = obj["places"]?.jsonArray.orEmpty()
        val updated = JsonObject(obj + mapOf("places" to JsonArray(existing + added), "unplaced" to JsonArray(emptyList())))
        val result = current.copy(json = updated.toString())
        cache[tripId] = result
        savePlan(result)
    }

    override suspend fun applyPlan(tripId: String, text: String, json: String): Result<Unit> = try {
        val element = ResponseJson.parseToJsonElement(json)
        postgrest.from(PLANS_TABLE).upsert(
            PlanRowDto(tripId = tripId, planText = text, planJson = element, updatedAt = Instant.now().toString()),
        )
        cache[tripId] = AiTripPlan(tripId = tripId, text = text, json = json)
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        Result.failure(AiPlanException(AiPlanError.Network, e))
    } catch (e: Exception) {
        Result.failure(AiPlanException(AiPlanError.Unknown, e))
    }

    override suspend fun generatePlan(tripId: String): Result<AiTripPlan> =
        invokePlan(tripId, GeneratePlanRequest(tripId, osm = phoneOsm(tripId)))

    override suspend fun regenerateDay(tripId: String, day: Int, instruction: String): Result<AiTripPlan> {
        // Plans made since the agents' real-places check keep their verified places; older ones need them again.
        val hasPlaces = loadSavedPlan(tripId)?.json?.contains("reference_places") == true
        return invokePlan(
            tripId,
            GeneratePlanRequest(tripId, day = day, instruction = instruction.trim().ifEmpty { null }, osm = if (hasPlaces) null else phoneOsm(tripId)),
        )
    }

    /**
     * The cloud cannot reach OpenStreetMap reliably, so the phone does it: the function tells which query to run
     * (and the city centre), the phone runs it and sends the real places along with the plan request.
     * Returns null when anything fails; the function then tries on its own.
     */
    private suspend fun phoneOsm(tripId: String): JsonElement? = try {
        val response = client.functions.invoke(function = FUNCTION_NAME, body = PlacesQueryRequest(tripId, "places_query"))
        if (!response.status.isSuccess()) {
            null
        } else {
            val q = ResponseJson.parseToJsonElement(response.bodyAsText()).jsonObject
            // The server already has this city's places saved: nothing to fetch.
            val cached = q["cached"]?.jsonPrimitive?.content == "true"
            val center = if (cached) null else q["center"]?.jsonObject
            val query = q["query"]?.jsonPrimitive?.content
            val wide = q["wide_query"]?.jsonPrimitive?.content
            if (center == null || query == null) {
                null
            } else {
                var elements = osmFetcher.fetch(query)
                if ((elements?.size ?: 0) < MIN_ELEMENTS && wide != null) {
                    osmFetcher.fetch(wide)?.let { if (it.size > (elements?.size ?: 0)) elements = it }
                }
                elements?.takeIf { it.isNotEmpty() }?.let { buildJsonObject { put("center", center); put("elements", it) } }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private suspend fun invokePlan(tripId: String, request: GeneratePlanRequest): Result<AiTripPlan> = try {
        val response = client.functions.invoke(function = FUNCTION_NAME, body = request)
        if (!response.status.isSuccess()) throw AiPlanException(response.status.value.toPlanError())
        val body = ResponseJson.decodeFromString<GeneratePlanResponse>(response.bodyAsText())
        val plan = body.plan?.trim().orEmpty()
        if (plan.isEmpty()) throw AiPlanException(AiPlanError.EmptyResponse)
        val result = AiTripPlan(tripId = tripId, text = plan, json = body.planJson.asJsonString())
        cache[tripId] = result
        // A failed save must not hide a plan that was generated; it stays in memory for this session.
        savePlan(result)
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

/** One row of public.trip_plans. created_at is left to the database default. */
@Serializable
private data class PlanRowDto(
    @SerialName("trip_id") val tripId: String,
    @SerialName("plan_text") val planText: String,
    @SerialName("plan_json") val planJson: JsonElement? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

private fun JsonElement?.asJsonString(): String? = if (this == null || this is JsonNull) null else toString()

/** The trip id; with [day] set, only that day of the saved plan is rewritten. Null fields are not sent. */
@Serializable
private data class GeneratePlanRequest(
    @SerialName("trip_id") val tripId: String,
    val day: Int? = null,
    val instruction: String? = null,
    /** Real places the phone fetched from OpenStreetMap ({center, elements}); null when it could not. */
    val osm: JsonElement? = null,
)

@Serializable
private data class PlacesQueryRequest(
    @SerialName("trip_id") val tripId: String,
    /** No default: a default value would not be encoded, and the function would mistake this for a plan request. */
    val action: String,
)

@Serializable
private data class GeneratePlanResponse(
    @SerialName("trip_id") val tripId: String? = null,
    val plan: String? = null,
    @SerialName("plan_json") val planJson: JsonElement? = null,
)
