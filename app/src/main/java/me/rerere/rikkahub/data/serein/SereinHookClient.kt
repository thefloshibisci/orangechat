package me.rerere.rikkahub.data.serein

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class HookRecall(
    val context: String = "",
    val ids: List<String> = emptyList(),
    val status: String = "empty",
    val diagnostics: JsonObject = JsonObject(emptyMap()),
    val ambientContext: String = "",
    val companionContext: String = "",
    val companionIds: List<String> = emptyList(),
    val companionReceiptId: String = "",
    val evaluationRequired: Boolean = false,
    val companionTtlSeconds: Int = 900,
    val antiRetreatStartUtf16: Int = 0,
    val companionPreparedAt: Long? = null,
    // A copy with an expired prompt removed must not turn into an evaluation-only receipt.
    val companionDeliveryRequired: Boolean = companionIds.isNotEmpty(),
)

/** Dedicated client: no chat logging interceptors, no redirects carrying the instance-wide key. */
class SereinHookClient internal constructor(private val client: OkHttpClient) {
    constructor() : this(SereinHttp.client)

    suspend fun testConnection(config: SereinHookConfig): HookRecall = request(
        config, "Serein connection test: synthetic memory check", "orangechat-connection-test", emptyList(), maxNotes = 0, companion = false,
    )

    suspend fun recall(config: SereinHookConfig, query: String, session: String, delivered: List<String>): HookRecall =
        request(config, query.hookQuery(), config.windowId(session), delivered, maxNotes = 2, companion = config.companionEnabled)

    private suspend fun request(
        config: SereinHookConfig, query: String, session: String, delivered: List<String>, maxNotes: Int, companion: Boolean,
    ): HookRecall {
        val root = config.rootUrl() ?: return HookRecall(status = "invalid_config")
        if (config.gatewayKey.isBlank()) return HookRecall(status = "invalid_config")
        val payload = buildJsonObject {
            put("query", query); put("session_id", session); put("max_notes", maxNotes)
            put("max_chars", 1200); put("max_context_chars", 4200)
            put("delivered_ids", JsonArray(delivered.map(::JsonPrimitive)))
            if (companion) {
                put("companion", true)
                put("companion_evaluation", config.companionEvaluation)
                put("persona_via_upload", config.uploadsFor(config.assistantId))
            }
        }
        val request = Request.Builder().url("$root/api/hook/recall")
            .header("Authorization", "Bearer ${config.gatewayKey}")
            .post(payload.toString().toRequestBody("application/json".toMediaType())).build()
        val call = client.newBuilder().followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .callTimeout(config.waitMs, TimeUnit.MILLISECONDS)
            .connectTimeout(config.waitMs, TimeUnit.MILLISECONDS).readTimeout(config.waitMs, TimeUnit.MILLISECONDS)
            .build().newCall(request)
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resume(HookRecall(
                        status = if (e is InterruptedIOException) "timeout" else "network_error"))
                }
                override fun onResponse(call: Call, response: Response) {
                    val result = response.use {
                        try {
                            if (!it.isSuccessful) HookRecall(status = "http_${it.code}")
                            else {
                                val body = it.body ?: error("body missing")
                                // Debug payloads are not retained. Bound bytes before JSON allocation.
                                val source = body.source()
                                source.request(262145)
                                if (source.buffer.size > 262144) HookRecall(status = "invalid_response")
                                else parseHookRecall(source.readUtf8(), companion, companion && config.companionEvaluation)
                            }
                        } catch (_: Exception) { HookRecall(status = "invalid_response") }
                    }
                    if (continuation.isActive) continuation.resume(result)
                }
            })
        }
    }
}

internal fun JsonObject.companionTtl(ids: List<String>): Int {
    val limit = if (ids.any { it.startsWith("anti_retreat:") }) 600 else 900
    return (this["companion_ttl_seconds"] as? JsonPrimitive)?.intOrNull?.coerceIn(1, limit) ?: limit
}

internal fun JsonObject.antiRetreatStart(): Int =
    (this["anti_retreat_start_utf16"] as? JsonPrimitive)?.intOrNull ?: 0

internal fun parseHookRecall(raw: String, companion: Boolean = false, evaluation: Boolean = false): HookRecall = try {
    val obj = Json.parseToJsonElement(raw).jsonObject
    require(obj["ok"]?.jsonPrimitive?.booleanOrNull == true)
    require(obj["injected"]?.jsonPrimitive?.booleanOrNull == false)
    fun text(name: String): String = obj[name]?.jsonPrimitive?.let { require(it.isString); it.content }.orEmpty()
    fun strings(name: String) = obj.getValue(name).jsonArray.map { value ->
        value.jsonPrimitive.let { require(it.isString); it.content }
    }
    val ids = strings("recalled_ids")
    require(ids.size <= 2 && ids.distinct().size == ids.size)
    require(ids.all { it.length in 7..250 && (it.startsWith("scene:") || it.startsWith("event:")) })
    val split = "memory_context" in obj
    require(split || "additional_context" in obj)
    require(split || listOf("companion_context", "ambient_context", "companion_receipt_id", "companion_ids").none { it in obj })
    val memory = text(if (split) "memory_context" else "additional_context")
    val memoryContext = if (ids.isNotEmpty()) memory else ""
    val ambient = if (companion) text("ambient_context") else ""
    val companionContext = if (companion) text("companion_context") else ""
    val companionIds = if (companion && "companion_ids" in obj) strings("companion_ids") else emptyList()
    val receipt = if (companion) text("companion_receipt_id") else ""
    val evaluate = evaluation && receipt.isNotEmpty() && obj["evaluation_required"]?.jsonPrimitive?.booleanOrNull == true
    require(memory.length + ambient.length + companionContext.length <= 12000 && ambient.length <= 4000)
    require(companionIds.size <= 8 && companionIds.distinct().size == companionIds.size)
    require(companionIds.all { it.length <= 250 && it.substringBefore(':') in setOf("memo", "dream", "anti_retreat") &&
        it.substringAfter(':', "").isNotBlank() })
    require(receipt.isEmpty() || (receipt.length in 11..120 && receipt.startsWith("companion:")))
    require(companionContext.isNotBlank() == companionIds.isNotEmpty())
    require(companionIds.isEmpty() || receipt.isNotEmpty())
    val diagnostics = buildJsonObject {
        val semantic = (obj["debug"] as? JsonObject)?.get("semantic_recall_debug") as? JsonObject
        val router = semantic?.get("semantic_recall_router") as? JsonObject
        fun field(value: JsonElement?, key: String, limit: Int) {
            (value as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { put(key, it.takeHookText(limit)) }
        }
        field(router?.get("route") ?: semantic?.get("route"), "route", 120)
        field(router?.get("reason"), "reason", 240)
        val cards = (obj["cards"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        if (cards.isNotEmpty()) put("candidates", buildJsonArray {
            ids.forEach { id -> cards.firstOrNull { (it["id"] as? JsonPrimitive)?.contentOrNull == id }?.let { card ->
                add(buildJsonObject {
                    put("id", id)
                    put("title", (card["title"] as? JsonPrimitive)?.contentOrNull.orEmpty().takeHookText(240))
                    put("source_kind", (card["source_kind"] as? JsonPrimitive)?.contentOrNull.orEmpty().takeHookText(16))
                    val score = card["score"]
                    val number = ((score as? JsonObject)?.let { it["final"] ?: it["semantic"] } ?: score) as? JsonPrimitive
                    number?.doubleOrNull?.takeIf { it.isFinite() }?.let { put("score", it) }
                })
            } }
        })
    }
    val ready = memoryContext.isNotBlank() && ids.isNotEmpty()
    HookRecall(memoryContext, if (ready) ids else emptyList(), if (ready) "ready" else "empty", diagnostics,
        ambient, companionContext, companionIds, receipt, evaluate,
        companionTtlSeconds = if (companion) obj.companionTtl(companionIds) else 900,
        antiRetreatStartUtf16 = if (companion) obj.antiRetreatStart() else 0)
} catch (_: Exception) { HookRecall(status = "invalid_response") }
