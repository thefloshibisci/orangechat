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
    val ambientContext: String = "",
    val companionContext: String = "",
    val companionIds: List<String> = emptyList(),
    val companionReceiptId: String = "",
    val diagnostics: JsonObject = JsonObject(emptyMap()),
)

/** Dedicated client: no chat logging interceptors, no redirects carrying the instance-wide key. */
class SereinHookClient internal constructor(private val client: OkHttpClient) {
    constructor() : this(SereinHttp.client)

    suspend fun testConnection(config: SereinHookConfig): HookRecall = request(
        config, "Serein connection test: synthetic memory check", "orangechat-connection-test", emptyList(), maxNotes = 0, companion = false,
    )

    suspend fun recall(config: SereinHookConfig, query: String, session: String, delivered: List<String>): HookRecall =
        request(config, query, session, delivered, maxNotes = 2, companion = config.companionEnabled)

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
                                else parseHookRecall(source.readUtf8())
                            }
                        } catch (_: Exception) { HookRecall(status = "invalid_response") }
                    }
                    if (continuation.isActive) continuation.resume(result)
                }
            })
        }
    }
}

internal fun parseHookRecall(raw: String): HookRecall = try {
    val obj = Json.parseToJsonElement(raw).jsonObject
    require(obj["ok"]?.jsonPrimitive?.booleanOrNull == true)
    require(obj["injected"]?.jsonPrimitive?.booleanOrNull == false)
    fun text(name: String): String = (obj[name] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
    val ids = (obj["recalled_ids"] as? JsonArray).orEmpty().map { it.jsonPrimitive.content }
    val memoryContext = text("memory_context").ifBlank { if (ids.isNotEmpty()) text("additional_context") else "" }
    val ambient = text("ambient_context")
    val companionContext = text("companion_context")
    val companionIds = (obj["companion_ids"] as? JsonArray).orEmpty().map { it.jsonPrimitive.content }
    val receipt = text("companion_receipt_id")
    require(memoryContext.length <= 12000 && ambient.length <= 4000 && companionContext.length <= 12000)
    require(ids.size <= 2 && ids.distinct().size == ids.size)
    require(companionIds.size <= 8 && companionIds.distinct().size == companionIds.size)
    require(ids.all { it.length in 7..250 && (it.startsWith("scene:") || it.startsWith("event:")) })
    require(companionIds.all { it.length in 6..250 && (it.startsWith("memo:") || it.startsWith("dream:") || it.startsWith("anti_retreat:")) })
    require(receipt.isEmpty() || (receipt.length in 10..120 && receipt.startsWith("companion:")))
    val diagnostics = buildJsonObject {
        val semantic = (obj["debug"] as? JsonObject)?.get("semantic_recall_debug") as? JsonObject
        val router = semantic?.get("semantic_recall_router") as? JsonObject
        fun field(value: JsonElement?, key: String, limit: Int) {
            (value as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { put(key, it.take(limit)) }
        }
        field(router?.get("route") ?: semantic?.get("route"), "route", 120)
        field(router?.get("reason"), "reason", 240)
        if (companionContext.isNotBlank()) put("companion_context", companionContext)
        if (ambient.isNotBlank()) put("ambient_context", ambient)
        if (companionIds.isNotEmpty()) put("companion_ids", JsonArray(companionIds.map(::JsonPrimitive)))
        if (receipt.isNotBlank()) put("companion_receipt_id", receipt)
        val cards = (obj["cards"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        if (cards.isNotEmpty()) put("candidates", buildJsonArray {
            ids.forEach { id -> cards.firstOrNull { (it["id"] as? JsonPrimitive)?.contentOrNull == id }?.let { card ->
                add(buildJsonObject {
                    put("id", id)
                    put("title", (card["title"] as? JsonPrimitive)?.contentOrNull.orEmpty().take(240))
                    put("source_kind", (card["source_kind"] as? JsonPrimitive)?.contentOrNull.orEmpty().take(16))
                    val score = card["score"]
                    val number = ((score as? JsonObject)?.let { it["final"] ?: it["semantic"] } ?: score) as? JsonPrimitive
                    number?.doubleOrNull?.takeIf { it.isFinite() }?.let { put("score", it) }
                })
            } }
        })
    }
    val ready = memoryContext.isNotBlank() && ids.isNotEmpty() || companionContext.isNotBlank() && companionIds.isNotEmpty()
    if (!ready && ambient.isBlank() && receipt.isBlank()) HookRecall(diagnostics = diagnostics)
    else HookRecall(memoryContext, ids, if (ready) "ready" else "empty", ambient, companionContext, companionIds, receipt, diagnostics)
} catch (_: Exception) { HookRecall(status = "invalid_response") }
