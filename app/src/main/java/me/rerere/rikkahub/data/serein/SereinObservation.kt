package me.rerere.rikkahub.data.serein

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.*
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.db.entity.ConversationEntity
import me.rerere.rikkahub.data.model.Conversation
import java.time.Instant
import kotlin.uuid.Uuid

/** Regenerating a selected branch can leave later messages in the same conversation. */
internal fun Conversation.sereinCompletedReply(completedId: Uuid?): UIMessage? =
    completedId?.let { id -> messageNodes.lastOrNull { it.currentMessage.id == id }?.currentMessage }
        ?.takeIf { it.role == MessageRole.ASSISTANT }

/** Successful control flow alone is not completion; a final model turn must identify this reply. */
internal fun sereinSuccessfulRequestStatus(completedReplyId: Uuid?, reply: UIMessage?): String =
    if (completedReplyId != null && completedReplyId == reply?.id && reply?.role == MessageRole.ASSISTANT) {
        "completed"
    } else "incomplete"

@Entity(tableName = "serein_observation_outbox", foreignKeys = [ForeignKey(
    entity = ConversationEntity::class, parentColumns = ["id"], childColumns = ["conversationId"],
    onDelete = ForeignKey.CASCADE)], indices = [Index("conversationId"), Index("destination")])
data class SereinObservation(
    @PrimaryKey val id: String,
    val assistantId: String,
    val conversationId: String,
    val destination: String,
    val payload: String,
    val createdAt: Long,
    val error: String = "",
)

@Dao
interface SereinObservationDAO {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun enqueue(row: SereinObservation)
    @Query("SELECT * FROM serein_observation_outbox WHERE destination=:destination ORDER BY rowid LIMIT 1")
    suspend fun next(destination: String): SereinObservation?
    @Query("SELECT * FROM serein_observation_outbox WHERE destination=:destination ORDER BY rowid LIMIT 24")
    suspend fun batch(destination: String): List<SereinObservation>
    @Query("DELETE FROM serein_observation_outbox WHERE id=:id") suspend fun remove(id: String)
    // Rotate a failed receipt to the back without changing its identity, original timestamp or consent.
    @Query("""UPDATE serein_observation_outbox SET error=:error,
        rowid=(SELECT MAX(rowid)+1 FROM serein_observation_outbox) WHERE id=:id""")
    suspend fun fail(id: String, error: String)
    @Query("SELECT * FROM serein_observation_outbox WHERE assistantId=:assistantId")
    suspend fun forAssistant(assistantId: String): List<SereinObservation>
    @Query("UPDATE serein_observation_outbox SET payload=:payload WHERE id=:id AND payload=:previous")
    suspend fun updatePayload(id: String, previous: String, payload: String)
    @Query("SELECT COUNT(*) FROM serein_observation_outbox WHERE destination=:destination")
    fun pending(destination: String): Flow<Int>
    @Query("SELECT error FROM serein_observation_outbox WHERE destination=:destination AND error!='' ORDER BY createdAt DESC LIMIT 1")
    fun latestError(destination: String): Flow<String?>
}

/** Clean both pre-upgrade diagnostics and revoked evaluation data, including on an offline retry. */
internal fun SereinObservation.forConsent(config: SereinHookConfig): SereinObservation? {
    val body = runCatching { Json.parseToJsonElement(payload).jsonObject }.getOrNull() ?: return null
    val result = body.toMutableMap()
    val observation = body["observation"] as? JsonObject
    val ack = body["companion_ack"] as? JsonObject
    if (observation != null && "query" in observation) {
        val query = (observation["query"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        result["observation"] = JsonObject((observation - "query").toMutableMap().apply {
            if ("query_hash" !in this && query.isNotBlank()) {
                put("query_hash", ack?.get("query_hash") ?: JsonPrimitive(hookHash(query.hookQuery())))
            }
        })
    }
    if (!config.enabled || !config.companionEnabled) result.remove("companion_ack")
    else if (!config.companionEvaluation && ack != null) {
        result["companion_ack"] = JsonObject(ack - setOf("query", "reply", "history"))
    }
    return if (result == body) this else copy(payload = JsonObject(result).toString())
}

/** Only separately opted-in evaluation can queue bounded text for delivery to the configured instance. */
internal fun observationPayload(id: String, config: SereinHookConfig, conversation: String,
    query: String, result: HookRecall, delivered: List<String>, requestStatus: String, elapsedMs: Long,
    createdAt: Long, reply: UIMessage? = null, history: List<UIMessage> = emptyList(),
    companionDelivered: List<String> = emptyList()): String = buildJsonObject {
    val ids = if (requestStatus == "completed" && result.status == "ready") delivered.filter { it in result.ids }.distinct() else emptyList()
    put("receipt_id", id); put("window_id", config.windowId(conversation))
    put("delivered_ids", JsonArray(ids.map(::JsonPrimitive)))
    if (config.companionEnabled && result.companionReceiptId.isNotBlank() && requestStatus != "incomplete") {
        val deliveredBlocks = companionDelivered.distinct().filter { it in result.companionIds }
        val success = requestStatus == "completed" && reply?.isSereinCompletedReply() == true &&
            (!result.companionDeliveryRequired || deliveredBlocks.isNotEmpty())
        put("companion_ack", buildJsonObject {
            put("receipt_id", result.companionReceiptId)
            put("success", success)
            put("delivered_ids", JsonArray(if (success) deliveredBlocks.map(::JsonPrimitive) else emptyList()))
            if (success) {
                put("query_hash", hookHash(query.hookQuery()))
                if (config.companionEvaluation && result.evaluationRequired) {
                    put("query", query.hookQuery())
                    put("reply", reply?.rawArchiveText().orEmpty().trim().takeHookText(20000))
                    put("history", buildJsonArray {
                        history.takeLast(16).forEach { message ->
                            if (message.role == MessageRole.USER || message.isSereinCompletedReply()) {
                                message.rawArchiveText()?.let { text ->
                                    add(buildJsonObject {
                                        put("role", message.role.name.lowercase()); put("content", text.takeHookText(4096))
                                    })
                                }
                            }
                        }
                    })
                }
            }
        })
    }
    put("observation", buildJsonObject {
        put("version", 1); put("client", "orangechat"); put("request_status", requestStatus)
        put("recall_status", result.status); put("created_at", Instant.ofEpochMilli(createdAt).toString())
        put("elapsed_ms", elapsedMs.coerceIn(0, 86_400_000)); put("query_hash", hookHash(query.hookQuery()))
        put("route", result.diagnostics["route"] ?: JsonPrimitive(""))
        put("reason", result.diagnostics["reason"] ?: JsonPrimitive(""))
        val details = (result.diagnostics["candidates"] as? JsonArray).orEmpty()
        put("candidates", JsonArray(result.ids.map { id ->
            details.filterIsInstance<JsonObject>().firstOrNull { it["id"]?.jsonPrimitive?.content == id }
                ?: buildJsonObject { put("id", id); put("title", id); put("source_kind", id.substringBefore(':')) }
        }))
    })
}.toString()
