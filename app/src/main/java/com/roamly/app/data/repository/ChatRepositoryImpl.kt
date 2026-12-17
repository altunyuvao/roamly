package com.roamly.app.data.repository

import com.roamly.app.domain.repository.ChatRepository
import com.roamly.app.model.BuddyError
import com.roamly.app.model.BuddyException
import com.roamly.app.model.ChatMessage
import com.roamly.app.model.Conversation
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

private const val MESSAGES_TABLE = "messages"
private val SESSION_ERROR_CODES = setOf("PGRST301", "PGRST302", "PGRST303")
private const val PAGE = 200L

/**
 * Reads and writes public.messages. The database decides who may write to whom (only matching travel
 * buddies) and who may read what (only the two people in a message), so the app just asks.
 */
class ChatRepositoryImpl @Inject constructor(
    private val auth: Auth,
    private val postgrest: Postgrest,
) : ChatRepository {

    override suspend fun conversations(): Result<List<Conversation>> = run {
        postgrest.rpc("my_conversations").decodeList<ConversationDto>().map { it.toConversation() }
    }

    override suspend fun messages(partnerId: String): Result<List<ChatMessage>> = run {
        val me = currentUserId()
        postgrest.from(MESSAGES_TABLE)
            .select {
                filter {
                    or {
                        eq("sender_id", partnerId)
                        eq("recipient_id", partnerId)
                    }
                }
                order("created_at", Order.DESCENDING)
                limit(PAGE)
            }
            .decodeList<MessageDto>()
            .map { ChatMessage(it.id, it.senderId == me, it.body, Instant.parse(it.createdAt)) }
            .reversed()
    }

    override suspend fun send(partnerId: String, body: String): Result<Unit> = run {
        postgrest.from(MESSAGES_TABLE).insert(MessageInsertDto(partnerId, body.trim()))
        Unit
    }

    override suspend fun markRead(partnerId: String): Result<Unit> = run {
        val me = currentUserId()
        postgrest.from(MESSAGES_TABLE).update({ set("read_at", Instant.now().toString()) }) {
            filter {
                eq("sender_id", partnerId)
                eq("recipient_id", me)
                exact("read_at", null)
            }
        }
        Unit
    }

    override suspend fun block(partnerId: String): Result<Unit> = run {
        postgrest.from("user_blocks").insert(BlockDto(partnerId))
        Unit
    }

    override suspend fun report(partnerId: String, reason: String): Result<Unit> = run {
        postgrest.from("user_reports").insert(ReportDto(partnerId, reason))
        Unit
    }

    private fun currentUserId(): String =
        auth.currentUserOrNull()?.id ?: throw BuddyException(BuddyError.NotSignedIn)

    private inline fun <T> run(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: BuddyException) {
        Result.failure(e)
    } catch (e: Exception) {
        val error = when (e) {
            is PostgrestRestException -> if (e.code in SESSION_ERROR_CODES) BuddyError.NotSignedIn else BuddyError.Unknown
            is IOException -> BuddyError.Network
            else -> BuddyError.Unknown
        }
        Result.failure(BuddyException(error, e))
    }
}

@Serializable
private data class MessageDto(
    val id: String,
    @SerialName("sender_id") val senderId: String,
    val body: String,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
private data class BlockDto(@SerialName("blocked_id") val blockedId: String)

@Serializable
private data class ReportDto(@SerialName("reported_id") val reportedId: String, val reason: String)

@Serializable
private data class MessageInsertDto(
    @SerialName("recipient_id") val recipientId: String,
    val body: String,
)

@Serializable
private data class ConversationDto(
    @SerialName("partner_id") val partnerId: String,
    @SerialName("partner_name") val partnerName: String,
    @SerialName("last_body") val lastBody: String,
    @SerialName("last_at") val lastAt: String,
    @SerialName("last_from_me") val lastFromMe: Boolean,
    val unread: Int = 0,
) {
    fun toConversation() = Conversation(partnerId, partnerName, lastBody, Instant.parse(lastAt), lastFromMe, unread)
}
