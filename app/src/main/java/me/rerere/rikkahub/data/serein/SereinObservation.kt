package me.rerere.rikkahub.data.serein

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.*
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.db.entity.ConversationEntity
import me.rerere.rikkahub.data.serein.rawArchiveText
import java.time.Instant
import kotlin.uuid.Uuid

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
    @Query("SELECT * FROM serein_observation_outbox WHERE destination=:destination ORDER BY createdAt,id LIMIT 1")
    suspend fun next(destination: String): SereinObservation?
    @Query("DELETE FROM serein_observation_outbox WHERE id=:id") suspend fun remove(id: String)
    @Query("UPDATE serein_observation_outbox SET error=:error WHERE id=:id") suspend fun fail(id: String, error: String)
    @Query("SELECT COUNT(*) FROM serein_observation_outbox WHERE destination=:destination")
    fun pending(destination: String): Flow<Int>
    @Query("SELECT error FROM serein_observation_outbox WHERE destination=:destination AND error!='' ORDER BY createdAt DESC LIMIT 1")
    fun latestError(destination: String): Flow<String?>
}

/** Persisted diagnostics omit reply bodies; companion_ack is transiently sent for post-reply evaluation. */
internal fun observationPayload(id: String, config: SereinHookConfig, conversation: String,
    query: String, result: HookRecall, delivered: List<String>, requestStatus: String, elapsedMs: Long,
    createdAt: Long, reply: UIMessage? = null, history: List<UIMessage> = emptyList(),
    companionDelivered: List<String> = result.companionIds): String = buildJsonObject {
    val ids = if (requestStatus == "completed" && result.status == "ready") delivered.filter { it in result.ids }.distinct() else emptyList()
    put("receipt_id", id); put("window_id", "orangechat:${config.assistantId}:$conversation")
    put("delivered_ids", JsonArray(ids.map(::JsonPrimitive)))
    if (result.companionReceiptId.isNotBlank()) {
        val success = requestStatus == "completed" && reply?.isSereinCompletedReply() == true
        val historyItems = history.asSequence().filter { it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT }
            .mapNotNull { message -> message.rawArchiveText()?.let { text ->
                buildJsonObject { put("role", message.role.name.lowercase()); put("content", text.take(4096)) }
            } }.toList().takeLast(16)
        put("companion_ack", buildJsonObject {
            put("receipt_id", result.companionReceiptId)
            put("success", success)
            put("delivered_ids", buildJsonArray {
            if (success) companionDelivered.distinct().forEach { add(JsonPrimitive(it)) }
        })
            put("query", query.take(20000))
            put("reply", if (success) reply?.rawArchiveText().orEmpty().take(20000) else "")
            put("history", buildJsonArray { historyItems.forEach { add(it) } })
        })
    }
    put("observation", buildJsonObject {
        put("version", 1); put("client", "orangechat"); put("request_status", requestStatus)
        put("recall_status", result.status); put("created_at", Instant.ofEpochMilli(createdAt).toString())
        put("elapsed_ms", elapsedMs.coerceIn(0, 86_400_000)); put("query", query.take(2000))
        put("route", result.diagnostics["route"] ?: JsonPrimitive(""))
        put("reason", result.diagnostics["reason"] ?: JsonPrimitive(""))
        val details = (result.diagnostics["candidates"] as? JsonArray).orEmpty()
        put("candidates", JsonArray(result.ids.map { id ->
            details.filterIsInstance<JsonObject>().firstOrNull { it["id"]?.jsonPrimitive?.content == id }
                ?: buildJsonObject { put("id", id); put("title", id); put("source_kind", id.substringBefore(':')) }
        }))
    })
}.toString()
