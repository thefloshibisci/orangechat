/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.ai.provider.providers

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.core.TokenUsage
import me.rerere.ai.provider.BuiltInTools
import me.rerere.ai.provider.ImageEditParams
import me.rerere.ai.provider.ImageGenerationParams
import me.rerere.ai.provider.Modality
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelAbility
import me.rerere.ai.provider.ModelType
import me.rerere.ai.provider.Provider
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.provider.supportsDirectAudio
import me.rerere.ai.provider.providers.vertex.ServiceAccountTokenProvider
import me.rerere.ai.provider.providers.google.InteractionsAPI
import me.rerere.ai.provider.providers.google.geminiThinkingLevel
import me.rerere.ai.provider.providers.google.usesGeminiThinkingLevel
import me.rerere.ai.registry.ModelRegistry
import me.rerere.ai.ui.ImageAspectRatio
import me.rerere.ai.ui.ImageGenerationItem
import me.rerere.ai.ui.ImageGenerationQuality
import me.rerere.ai.ui.ImageGenerationResult
import me.rerere.ai.ui.MessageChunk
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessageAnnotation
import me.rerere.ai.ui.UIMessageChoice
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.util.toJsonRequestBody
import me.rerere.ai.util.KeyRoulette
import me.rerere.ai.util.configureReferHeaders
import me.rerere.ai.util.encodeBase64
import me.rerere.ai.util.audioMimeType
import me.rerere.ai.util.json
import me.rerere.ai.util.mergeCustomBody
import me.rerere.ai.util.stringSafe
import me.rerere.ai.util.toGeminiFunctionParameters
import me.rerere.ai.util.toHeaders
import me.rerere.common.http.await
import me.rerere.common.http.jsonPrimitiveOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import org.apache.commons.text.StringEscapeUtils
import java.io.File
import java.util.Base64
import kotlin.time.Clock
import kotlin.uuid.Uuid

private const val TAG = "GoogleProvider"
private const val THOUGHT_SIGNATURE_VALIDATION_BYPASS = "skip_thought_signature_validator"

class GoogleModelListException(message: String) : IllegalStateException(message)

class GoogleProvider(private val client: OkHttpClient, context: Context? = null) : Provider<ProviderSetting.Google> {
    private val keyRoulette = if (context != null) KeyRoulette.lru(context) else KeyRoulette.default()
    private val interactionsApi by lazy { InteractionsAPI(client, keyRoulette) }
    private val serviceAccountTokenProvider by lazy {
        ServiceAccountTokenProvider(client)
    }

    private fun buildUrl(providerSetting: ProviderSetting.Google, path: String): HttpUrl {
        return if (!providerSetting.vertexAI) {
            "${providerSetting.baseUrl}/$path".toHttpUrl()
        } else if (providerSetting.useServiceAccount) {
            "https://aiplatform.googleapis.com/v1/projects/${providerSetting.projectId}/locations/${providerSetting.location}/$path".toHttpUrl()
        } else {
            "https://aiplatform.googleapis.com/v1/$path".toHttpUrl()
        }
    }

    private suspend fun transformRequest(
        providerSetting: ProviderSetting.Google,
        request: Request
    ): Request {
        return if (providerSetting.vertexAI && providerSetting.useServiceAccount) {
            val accessToken = serviceAccountTokenProvider.fetchAccessToken(
                serviceAccountEmail = providerSetting.serviceAccountEmail.trim(),
                privateKeyPem = StringEscapeUtils.unescapeJson(providerSetting.privateKey.trim()),
            )
            request.newBuilder()
                .addHeader("Authorization", "Bearer $accessToken")
                .build()
        } else {
            val key = keyRoulette.next(providerSetting.apiKey, providerSetting.id.toString())
            if (providerSetting.vertexAI) {
                request.newBuilder()
                    .url(request.url.newBuilder().addQueryParameter("key", key).build())
                    .build()
            } else {
                request.newBuilder()
                    .addHeader("x-goog-api-key", key)
                    .build()
            }
        }
    }

    override suspend fun listModels(providerSetting: ProviderSetting.Google): List<Model> =
        withContext(Dispatchers.IO) {
            val vertex = providerSetting.vertexAI
            val hint = if (vertex) {
                "Vertex AI 无法列举模型，请检查凭据和 Model Garden 权限，或手动添加模型。"
            } else {
                "请核对 Google 接口地址和 API Key。"
            }
            val endpoint = if (vertex) {
                "https://aiplatform.googleapis.com/v1beta1/publishers/google/models".toHttpUrl()
            } else {
                val base = providerSetting.baseUrl.trim().toHttpUrlOrNull()
                    ?: throw GoogleModelListException("Google 接口地址无效")
                base.newBuilder().addPathSegment("models").build()
            }
            // Keep the same credential across pages, including when key rotation is enabled.
            val request = transformRequest(providerSetting, Request.Builder().url(endpoint).build())
            val models = linkedMapOf<String, Model>()
            val seenTokens = mutableSetOf<String>()
            var token: String? = null
            for (page in 1..20) {
                val url = request.url.newBuilder().setQueryParameter("pageSize", "100")
                token?.let { url.setQueryParameter("pageToken", it) }
                val pageRequest = request.newBuilder().url(url.build()).build()
                val result = client.newCall(pageRequest).await().use { response ->
                    if (!response.isSuccessful) {
                        // Gateways may echo credentials in the error message, headers or URL.
                        val summary = when (response.code) {
                            400 -> "请求参数或密钥无效"
                            401 -> "身份验证失败"
                            403 -> "无权访问模型列表"
                            404 -> "找不到模型列表接口"
                            429 -> "请求过于频繁或配额不足"
                            in 500..599 -> "上游服务异常"
                            else -> "模型列表请求失败"
                        }
                        throw GoogleModelListException("HTTP ${response.code} $summary。$hint")
                    }
                    val body = response.body.string()
                    try {
                        json.parseToJsonElement(body) as? JsonObject
                    } catch (_: IllegalArgumentException) {
                        null
                    } ?: throw GoogleModelListException("模型接口未返回有效的 JSON 对象。$hint")
                }
                val entries = listOf("models", "data", "publisherModels")
                    .firstNotNullOfOrNull { result[it] as? JsonArray }
                    ?: throw GoogleModelListException("响应中缺少模型列表。$hint")
                for (entry in entries) {
                    val model = (entry as? JsonObject)?.toListedModel() ?: continue
                    models.putIfAbsent(model.modelId, model)
                }
                token = result.stringField("nextPageToken")
                if (token == null || !seenTokens.add(token)) break
            }
            if (vertex && models.isEmpty()) throw GoogleModelListException(hint)
            models.values.toList()
        }

    private fun JsonObject.stringField(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.ifBlank { null }

    private fun JsonObject.toListedModel(): Model? {
        val id = listOf("name", "id").firstNotNullOfOrNull { key ->
            stringField(key)?.removePrefix("publishers/google/models/")
                ?.removePrefix("models/")?.trim()?.ifBlank { null }
        } ?: return null
        val methods = (this["supportedGenerationMethods"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase() }
        val type = when {
            "generatecontent" in methods || "streamgeneratecontent" in methods -> ModelType.CHAT
            methods.any { it == "predict" || it.startsWith("generateimage") } -> ModelType.IMAGE
            methods.any { it.contains("embed") } -> ModelType.EMBEDDING
            else -> ModelType.CHAT
        }
        return Model(modelId = id, displayName = stringField("displayName") ?: id, type = type)
    }

    override suspend fun generateText(
        providerSetting: ProviderSetting.Google,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): MessageChunk = withContext(Dispatchers.IO) {
        if (providerSetting.useInteractionsApi) {
            return@withContext interactionsApi.generateText(providerSetting, messages, params)
        }
        val requestBody = buildCompletionRequestBody(messages, params, vertexAI = providerSetting.vertexAI)

        val url = buildUrl(
            providerSetting = providerSetting,
            path = if (providerSetting.vertexAI) {
                "publishers/google/models/${params.model.modelId}:generateContent"
            } else {
                "models/${params.model.modelId}:generateContent"
            }
        )

        val request = transformRequest(
            providerSetting = providerSetting,
            request = Request.Builder()
                .url(url)
                .headers(params.customHeaders.toHeaders())
                .post(
                    requestBody.toJsonRequestBody()
                )
                .configureReferHeaders(providerSetting.baseUrl)
                .build()
        )

        val response = client.newCall(request).await()
        if (!response.isSuccessful) {
            throw Exception("Failed to get response: ${response.code} ${response.body?.string()}")
        }

        val bodyStr = response.body?.string() ?: ""
        val bodyJson = json.parseToJsonElement(bodyStr).jsonObject

        val candidates = bodyJson["candidates"]!!.jsonArray
        val usage = bodyJson["usageMetadata"]!!.jsonObject

        val messageChunk = MessageChunk(
            id = Uuid.random().toString(),
            model = params.model.modelId,
            choices = candidates.map { candidate ->
                UIMessageChoice(
                    message = parseMessage(candidate.jsonObject),
                    index = 0,
                    finishReason = null,
                    delta = null
                )
            },
            usage = parseUsageMeta(usage)
        )

        messageChunk
    }

    override suspend fun streamText(
        providerSetting: ProviderSetting.Google,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): Flow<MessageChunk> = callbackFlow {
        if (providerSetting.useInteractionsApi) {
            interactionsApi.streamText(providerSetting, messages, params).collect { send(it) }
            close()
            return@callbackFlow
        }
        val requestBody = buildCompletionRequestBody(messages, params, vertexAI = providerSetting.vertexAI)

        val url = buildUrl(
            providerSetting = providerSetting,
            path = if (providerSetting.vertexAI) {
                "publishers/google/models/${params.model.modelId}:streamGenerateContent"
            } else {
                "models/${params.model.modelId}:streamGenerateContent"
            }
        ).newBuilder().addQueryParameter("alt", "sse").build()

        val request = transformRequest(
            providerSetting = providerSetting,
            request = Request.Builder()
                .url(url)
                .headers(params.customHeaders.toHeaders())
                .post(
                    requestBody.toJsonRequestBody()
                )
                .configureReferHeaders(providerSetting.baseUrl)
                .build()
        )


        val listener = object : EventSourceListener() {
            override fun onEvent(
                eventSource: EventSource,
                id: String?,
                type: String?,
                data: String
            ) {
                Log.i(TAG, "onEvent: $data")

                try {
                    val jsonData = json.parseToJsonElement(data).jsonObject
                    val reason =
                        jsonData["promptFeedback"]?.jsonObject?.get("blockReason")?.jsonPrimitiveOrNull?.contentOrNull
                    if (reason != null) {
                        close(RuntimeException("Prompt feedback: $reason"))
                    }
                    val candidates = jsonData["candidates"]?.jsonArray ?: return
                    if (candidates.isEmpty()) return
                    val usage = parseUsageMeta(jsonData["usageMetadata"] as? JsonObject)
                    val messageChunk = MessageChunk(
                        id = Uuid.random().toString(),
                        model = params.model.modelId,
                        choices = candidates.mapIndexed { index, candidate ->
                            val candidateObj = candidate.jsonObject
                            val content = candidateObj["content"]?.jsonObject
                            val groundingMetadata = candidateObj["groundingMetadata"]?.jsonObject
                            val finishReason =
                                candidateObj["finishReason"]?.jsonPrimitive?.contentOrNull

                            val message = content?.let {
                                parseMessage(buildJsonObject {
                                    put("role", JsonPrimitive("model"))
                                    put("content", it)
                                    groundingMetadata?.let { groundingMetadata ->
                                        put("groundingMetadata", groundingMetadata)
                                    }
                                })
                            }

                            UIMessageChoice(
                                index = index,
                                delta = message,
                                message = null,
                                finishReason = finishReason
                            )
                        },
                        usage = usage
                    )

                    trySend(messageChunk)
                } catch (e: Exception) {
                    e.printStackTrace()
                    println("[onEvent] 解析错误: $data")
                }
            }

            override fun onFailure(
                eventSource: EventSource,
                t: Throwable?,
                response: Response?
            ) {
                var exception = t

                t?.printStackTrace()
                println("[onFailure] 发生错误: ${t?.message}")

                try {
                    if (t == null && response != null) {
                        val bodyStr = response.body.stringSafe()
                        if (!bodyStr.isNullOrEmpty()) {
                            val bodyElement = json.parseToJsonElement(bodyStr)
                            println(bodyElement)
                            if (bodyElement is JsonObject) {
                                exception = Exception(
                                    bodyElement["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
                                        ?: "unknown"
                                )
                            }
                        } else {
                            exception = Exception("Unknown error: ${response.code}")
                        }
                    }
                } catch (e: Throwable) {
                    e.printStackTrace()
                    exception = e
                } finally {
                    close(exception ?: Exception("Stream failed"))
                }
            }

            override fun onClosed(eventSource: EventSource) {
                println("[onClosed] 连接已关闭")
                close()
            }
        }

        val eventSource = EventSources.createFactory(client)
                .newEventSource(request, listener)

        awaitClose {
            println("[awaitClose] 关闭eventSource")
            eventSource.cancel()
        }
        // trySend 在缓冲满时会静默丢弃 delta, 导致回复中间缺字 (#1295), 因此缓冲必须无界。
        // 与上游 rikkahub 对齐: 在 callbackFlow 上叠加 Channel.UNLIMITED 缓冲。
    }.buffer(Channel.UNLIMITED)

    private fun buildCompletionRequestBody(
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): JsonObject = buildCompletionRequestBody(messages, params, vertexAI = false)

    private fun buildCompletionRequestBody(
        messages: List<UIMessage>,
        params: TextGenerationParams,
        vertexAI: Boolean,
    ): JsonObject = buildJsonObject {
        // System message if available
        val systemMessage = messages.firstOrNull { it.role == MessageRole.SYSTEM }
        if (systemMessage != null && !params.model.outputModalities.contains(Modality.IMAGE)) {
            put("systemInstruction", buildJsonObject {
                putJsonArray("parts") {
                    add(buildJsonObject {
                        put(
                            "text",
                            systemMessage.parts.filterIsInstance<UIMessagePart.Text>()
                                .joinToString { it.text })
                    })
                }
            })
        }

        // Generation config
        put("generationConfig", buildJsonObject {
            if (params.temperature != null) put("temperature", params.temperature)
            if (params.topP != null) put("topP", params.topP)
            if (params.maxTokens != null) put("maxOutputTokens", params.maxTokens)
            if (params.model.outputModalities.contains(Modality.IMAGE)) {
                put("responseModalities", buildJsonArray {
                    add(JsonPrimitive("TEXT"))
                    add(JsonPrimitive("IMAGE"))
                })
            }
            if (params.model.abilities.contains(ModelAbility.REASONING)) {
                put("thinkingConfig", buildJsonObject {
                    val lowerModel = params.model.modelId.lowercase()
                    val isGeminiPro = lowerModel.contains(Regex("2\\.5.*pro"))
                    val useThinkingLevel = usesGeminiThinkingLevel(params.model.modelId)
                    val isAlwaysThinkingLegacy =
                        lowerModel.contains("carbon") ||
                            lowerModel.contains("hydrogen") ||
                            lowerModel.contains("neon")

                    when (params.reasoningLevel) {
                        ReasoningLevel.AUTO -> {
                            put("includeThoughts", true)
                        }

                        ReasoningLevel.OFF -> {
                            put("includeThoughts", false)
                            if (useThinkingLevel) {
                                geminiThinkingLevel(params.model.modelId, ReasoningLevel.OFF)?.let {
                                    put("thinkingLevel", it)
                                }
                            } else if (isGeminiPro) {
                                put("thinkingBudget", 128)
                            } else if (!isAlwaysThinkingLegacy) {
                                put("thinkingBudget", 0)
                            }
                        }

                        else -> {
                            put("includeThoughts", true)
                            if (useThinkingLevel) {
                                geminiThinkingLevel(params.model.modelId, params.reasoningLevel)?.let {
                                    put("thinkingLevel", it)
                                }
                            } else {
                                put("thinkingBudget", params.reasoningLevel.budgetTokens)
                            }
                        }
                    }
                })
            }
        })

        // Contents (user messages)
        put(
            "contents",
            buildContents(
                messages = messages,
                requireThoughtSignature = requiresThoughtSignature(params.model.modelId),
                supportsAudio = params.model.supportsDirectAudio(ProviderSetting.Google()),
            )
        )

        // Tools (combine functionDeclarations and built-in server tools into a single array)
        val useFunctionTools = params.tools.isNotEmpty() && params.model.abilities.contains(ModelAbility.TOOL)
        val builtInToolEntries = params.model.tools.mapNotNull { builtInTool ->
            when (builtInTool) {
                BuiltInTools.Search -> buildJsonObject { put("googleSearch", buildJsonObject {}) }
                BuiltInTools.UrlContext -> buildJsonObject { put("urlContext", buildJsonObject {}) }
                else -> null
            }
        }
        if (useFunctionTools || builtInToolEntries.isNotEmpty()) {
            put("tools", buildJsonArray {
                if (useFunctionTools) {
                    add(buildJsonObject {
                        put("functionDeclarations", buildJsonArray {
                            params.tools.forEach { tool ->
                                add(buildJsonObject {
                                    put("name", JsonPrimitive(tool.name))
                                    put("description", JsonPrimitive(tool.description))
                                    put(
                                        key = "parameters",
                                        element = json.encodeToJsonElement(tool.parameters())
                                            .toGeminiFunctionParameters()
                                    )
                                })
                            }
                        })
                    })
                }
                builtInToolEntries.forEach { add(it) }
            })
        }
        if (useFunctionTools && builtInToolEntries.isNotEmpty() && !vertexAI) {
            put("toolConfig", buildJsonObject {
                put("includeServerSideToolInvocations", true)
            })
        }

        // Safety Settings
        putJsonArray("safetySettings") {
            add(buildJsonObject {
                put("category", "HARM_CATEGORY_HARASSMENT")
                put("threshold", "OFF")
            })
            add(buildJsonObject {
                put("category", "HARM_CATEGORY_HATE_SPEECH")
                put("threshold", "OFF")
            })
            add(buildJsonObject {
                put("category", "HARM_CATEGORY_SEXUALLY_EXPLICIT")
                put("threshold", "OFF")
            })
            add(buildJsonObject {
                put("category", "HARM_CATEGORY_DANGEROUS_CONTENT")
                put("threshold", "OFF")
            })
            add(buildJsonObject {
                put("category", "HARM_CATEGORY_CIVIC_INTEGRITY")
                put("threshold", "OFF")
            })
        }
    }.mergeCustomBody(params.customBody)

    private fun commonRoleToGoogleRole(role: MessageRole): String {
        return when (role) {
            MessageRole.USER -> "user"
            MessageRole.SYSTEM -> "system"
            MessageRole.ASSISTANT -> "model"
            MessageRole.TOOL -> "user" // google api中, tool结果是用户role发送的
        }
    }

    private fun googleRoleToCommonRole(role: String): MessageRole {
        return when (role) {
            "user" -> MessageRole.USER
            "system" -> MessageRole.SYSTEM
            "model" -> MessageRole.ASSISTANT
            else -> error("Unknown role $role")
        }
    }

    private fun parseMessage(message: JsonObject): UIMessage {
        val role = googleRoleToCommonRole(
            message["role"]?.jsonPrimitive?.contentOrNull ?: "model"
        )
        val content = message["content"]?.jsonObject ?: error("No content")
        val parts = content["parts"]?.jsonArray?.mapNotNull { part ->
            parseMessagePart(part.jsonObject)
        } ?: emptyList()

        val groundingMetadata = message["groundingMetadata"]?.jsonObject
        runCatching { Log.i(TAG, "parseMessage: $groundingMetadata") }
        val annotations = parseSearchGroundingMetadata(groundingMetadata)

        return UIMessage(
            role = role,
            parts = parts,
            annotations = annotations
        )
    }

    private fun parseSearchGroundingMetadata(jsonObject: JsonObject?): List<UIMessageAnnotation> {
        if (jsonObject == null) return emptyList()
        val groundingChunks = jsonObject["groundingChunks"]?.jsonArray ?: emptyList()
        val chunks = groundingChunks.mapNotNull { chunk ->
            val web = chunk.jsonObject["web"]?.jsonObject ?: return@mapNotNull null
            val uri = web["uri"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val title = web["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            UIMessageAnnotation.UrlCitation(
                title = title,
                url = uri
            )
        }
        runCatching { Log.i(TAG, "parseSearchGroundingMetadata: $chunks") }
        return chunks
    }

    private fun parseMessagePart(jsonObject: JsonObject): UIMessagePart? {
        return when {
            jsonObject.containsKey("text") -> {
                val thought = jsonObject["thought"]?.jsonPrimitive?.booleanOrNull ?: false
                val text = jsonObject["text"]?.jsonPrimitive?.content ?: ""
                val metadata = jsonObject.thoughtSignatureOrNull()?.let {
                    buildJsonObject { put("thoughtSignature", it) }
                }
                if (thought) UIMessagePart.Reasoning(
                    reasoning = text,
                    createdAt = Clock.System.now(),
                    finishedAt = null,
                    metadata = metadata
                ) else UIMessagePart.Text(text, metadata)
            }

            jsonObject.containsKey("functionCall") -> {
                val thoughtSignature = jsonObject.thoughtSignatureOrNull()
                UIMessagePart.Tool(
                    toolCallId = jsonObject["functionCall"]!!.jsonObject["id"]
                        ?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: Uuid.random().toString(),
                    toolName = jsonObject["functionCall"]!!.jsonObject["name"]!!.jsonPrimitive.content,
                    input = json.encodeToString(jsonObject["functionCall"]!!.jsonObject["args"]),
                    output = emptyList(),
                    metadata = thoughtSignature?.let {
                        buildJsonObject { put("thoughtSignature", it) }
                    }
                )
            }

            jsonObject.containsKey("inlineData") -> {
                val inlineData = jsonObject["inlineData"]!!.jsonObject
                val mime = inlineData["mimeType"]?.jsonPrimitive?.content ?: "image/png"
                val data = inlineData["data"]?.jsonPrimitive?.content ?: ""
                val thought = jsonObject["thought"]?.jsonPrimitive?.booleanOrNull ?: false
                val thoughtSignature = jsonObject.thoughtSignatureOrNull()
                require(mime.startsWith("image/")) {
                    "Only image mime type is supported"
                }
                // 如果是思考过程中的草稿图，直接忽略
                if (thought) {
                    return UIMessagePart.Reasoning(
                        reasoning = "[Draft Image]\n",
                        createdAt = Clock.System.now(),
                        finishedAt = null
                    )
                }
                UIMessagePart.Image(
                    url = data,
                    metadata = thoughtSignature?.let {
                        buildJsonObject { put("thoughtSignature", it) }
                    }
                )
            }

            jsonObject.containsKey("toolCall") ||
                jsonObject.containsKey("toolResponse") ||
                jsonObject.containsKey("executableCode") ||
                jsonObject.containsKey("codeExecutionResult") -> {
                runCatching { Log.d(TAG, "Ignoring server-side tool part: ${jsonObject.keys}") }
                null
            }

            else -> {
                runCatching { Log.w(TAG, "Unknown message part keys: ${jsonObject.keys}") }
                null
            }
        }
    }

    /** Kept for tests and callers that do not need Gemini 3/4 signature compatibility. */
    private fun buildContents(messages: List<UIMessage>): JsonArray =
        buildContents(messages, requireThoughtSignature = false)

    private fun buildContents(
        messages: List<UIMessage>,
        requireThoughtSignature: Boolean
    ): JsonArray = buildContents(messages, requireThoughtSignature, supportsAudio = true)

    private fun buildContents(
        messages: List<UIMessage>,
        requireThoughtSignature: Boolean,
        supportsAudio: Boolean,
    ): JsonArray {
        return buildJsonArray {
            messages
                .filter { it.role != MessageRole.SYSTEM && it.isValidToUpload() }
                .forEachIndexed { messageIndex, original ->
                    // Old/imported records may lack IDs. Give each occurrence a stable,
                    // request-only identity shared by its call and result; never match by name.
                    val message = original.copy(parts = original.parts.mapIndexed { partIndex, part ->
                        if (part is UIMessagePart.Tool && part.toolCallId.isBlank()) {
                            part.copy(toolCallId = "orangechat_call_${messageIndex}_$partIndex")
                        } else part
                    })
                    if (message.role == MessageRole.ASSISTANT) {
                        addModelMessage(message, requireThoughtSignature, supportsAudio)
                    } else {
                        addUserMessage(message)
                    }
                }
        }
    }

    private fun JsonArrayBuilder.addModelMessage(
        message: UIMessage,
        requireThoughtSignature: Boolean,
        supportsAudio: Boolean,
    ) {
        val groups = groupPartsByToolBoundary(message.parts)
        val partsBuffer = mutableListOf<JsonObject>()

        for (group in groups) {
            when (group) {
                is PartGroup.Content -> {
                    group.parts.mapNotNull { it.toGooglePart() }.forEach { partsBuffer.add(it) }
                }

                is PartGroup.Tools -> {
                    // 添加 functionCall 到 parts 缓冲
                    group.tools.forEachIndexed { index, tool ->
                        // Gemini 3/4 strictly validates the first function call in every
                        // sequential/parallel step. Imported conversations and calls created by
                        // another provider legitimately have no Gemini signature. Google
                        // documents this sentinel specifically for those histories.
                        val fallbackSignature = if (
                            requireThoughtSignature &&
                            index == 0 &&
                            tool.thoughtSignatureOrNull() == null
                        ) {
                            THOUGHT_SIGNATURE_VALIDATION_BYPASS
                        } else {
                            null
                        }
                        partsBuffer.add(tool.toFunctionCallPart(fallbackSignature))
                    }

                    // 输出 model 消息
                    add(buildJsonObject {
                        put("role", "model")
                        putJsonArray("parts") { partsBuffer.forEach { add(it) } }
                    })
                    partsBuffer.clear()

                    // Keep function responses and returned media in one user turn. Some
                    // Gemini-compatible gateways reject consecutive user turns here.
                    add(buildJsonObject {
                        put("role", "user")
                        putJsonArray("parts") {
                            group.tools.forEach { add(it.toFunctionResponsePart()) }
                            val toolImages = group.tools.flatMap { tool ->
                                tool.output.filterIsInstance<UIMessagePart.Image>().map { imagePart ->
                                    tool.toolName to imagePart
                                }
                            }
                            if (toolImages.isNotEmpty()) {
                                add(buildJsonObject {
                                    put("text", toolImages.joinToString(", ") { "[Tool ${it.first} returned an image]" })
                                })
                                toolImages.forEach { (toolName, imagePart) ->
                                    add(buildJsonObject {
                                        imagePart.encodeBase64(false).fold(
                                            onSuccess = { encoded ->
                                                put("inlineData", buildJsonObject {
                                                    put("mimeType", encoded.mimeType)
                                                    put("data", encoded.base64)
                                                })
                                            },
                                            onFailure = { error ->
                                                // Keep the failure actionable without including image bytes or
                                                // credentials. This text is sent to Gemini so request logs can
                                                // identify the broken file/URI path on the device.
                                                put(
                                                    "text",
                                                    "[Tool $toolName image encoding failed: " +
                                                        "${error::class.simpleName}: ${error.message ?: "no message"}]"
                                                )
                                            }
                                        )
                                    })
                                }
                            }
                            // Audio belongs alongside function responses as user input, never
                            // in a functionResponse JSON value where it can be silently ignored.
                            group.tools.forEach { tool ->
                                tool.output.forEach audioPart@{ part ->
                                    val audio = when (part) {
                                        is UIMessagePart.Audio -> part
                                        is UIMessagePart.VoiceMessage -> UIMessagePart.Audio(part.url)
                                        else -> null
                                    } ?: return@audioPart
                                    val encoded = if (supportsAudio) runCatching { audio.toGooglePart() }.getOrNull() else null
                                    add(encoded ?: buildJsonObject {
                                        val transcript = (part as? UIMessagePart.VoiceMessage)?.transcript.orEmpty()
                                        put("text", if (transcript.isNotBlank()) {
                                            "[Original audio unavailable; transcript only]\n$transcript"
                                        } else {
                                            "[Audio unavailable: this model/channel does not support it or the attachment could not be read. Do not infer its sounds.]"
                                        })
                                    })
                                }
                            }
                        }
                    })
                }
            }
        }

        // 输出剩余内容
        if (partsBuffer.isNotEmpty()) {
            add(buildJsonObject {
                put("role", "model")
                putJsonArray("parts") { partsBuffer.forEach { add(it) } }
            })
        }
    }

    private fun JsonArrayBuilder.addUserMessage(message: UIMessage) {
        add(buildJsonObject {
            put("role", commonRoleToGoogleRole(message.role))
            putJsonArray("parts") {
                message.parts.mapNotNull { it.toGooglePart() }.forEach { add(it) }
            }
        })
    }

    private fun UIMessagePart.toGooglePart(): JsonObject? = when (this) {
        is UIMessagePart.Reasoning -> metadata?.thoughtSignatureOrNull()?.let { signature ->
            buildJsonObject {
                put("text", reasoning)
                put("thought", true)
                put("thoughtSignature", signature)
            }
        }

        is UIMessagePart.Text -> buildJsonObject {
            put("text", text)
            metadata?.thoughtSignatureOrNull()?.let {
                put("thoughtSignature", it)
            }
        }

        is UIMessagePart.Image -> {
            encodeBase64(false).fold(onSuccess = { encoded ->
                buildJsonObject {
                    put("inlineData", buildJsonObject {
                        put("mimeType", encoded.mimeType)
                        put("data", encoded.base64)
                    })
                    metadata?.thoughtSignatureOrNull()?.let {
                        put("thoughtSignature", it)
                    }
                }
            }, onFailure = {
                buildJsonObject {
                    put("text", "[Image unavailable: the attachment could not be read. Do not infer its contents.]")
                }
            })
        }

        is UIMessagePart.Video -> {
            encodeBase64(false).getOrNull()?.let { base64Data ->
                buildJsonObject {
                    put("inlineData", buildJsonObject {
                        put("mimeType", "video/mp4")
                        put("data", base64Data)
                    })
                }
            }
        }

        is UIMessagePart.Audio -> {
            encodeBase64(false).getOrThrow().let { base64Data ->
                buildJsonObject {
                    put("inlineData", buildJsonObject {
                        put("mimeType", audioMimeType())
                        put("data", base64Data)
                    })
                }
            }
        }

        else -> null
    }

    private fun UIMessagePart.Tool.toFunctionCallPart(fallbackThoughtSignature: String? = null) = buildJsonObject {
        put("functionCall", buildJsonObject {
            put("id", toolCallId)
            put("name", toolName)
            put("args", inputAsJson())
        })
        (thoughtSignatureOrNull() ?: fallbackThoughtSignature)?.let {
            put("thoughtSignature", it)
        }
    }

    private fun UIMessagePart.Tool.thoughtSignatureOrNull(): String? =
        metadata?.thoughtSignatureOrNull()

    private fun JsonObject.thoughtSignatureOrNull(): String? =
        this["thoughtSignature"]?.jsonPrimitiveOrNull?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: this["thought_signature"]?.jsonPrimitiveOrNull?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun requiresThoughtSignature(modelId: String): Boolean {
        val normalized = modelId.lowercase()
        return Regex("gemini[-._/ ]+[34](?:[^0-9]|$)").containsMatchIn(normalized) ||
            normalized.contains("gemini-flash-latest") ||
            normalized.contains("gemini-pro-latest")
    }

    private fun UIMessagePart.Tool.toFunctionResponsePart() = buildJsonObject {
        put("functionResponse", buildJsonObject {
            put("id", toolCallId)
            put("name", toolName)
            put("response", buildJsonObject {
                put(
                    "result",
                    output.filterIsInstance<UIMessagePart.Text>()
                        .joinToString("\n") { it.text }
                )
            })
        })
    }

    private fun parseUsageMeta(jsonObject: JsonObject?): TokenUsage? {
        if (jsonObject == null) {
            return null
        }
        val promptTokens = jsonObject["promptTokenCount"]?.jsonPrimitiveOrNull?.intOrNull ?: 0
        val thoughtTokens = jsonObject["thoughtsTokenCount"]?.jsonPrimitiveOrNull?.intOrNull ?: 0
        val cachedTokens = jsonObject["cachedContentTokenCount"]?.jsonPrimitiveOrNull?.intOrNull ?: 0
        val candidatesTokens = jsonObject["candidatesTokenCount"]?.jsonPrimitiveOrNull?.intOrNull ?: 0
        val totalTokens = jsonObject["totalTokenCount"]?.jsonPrimitiveOrNull?.intOrNull ?: 0
        return TokenUsage(
            promptTokens = promptTokens,
            completionTokens = candidatesTokens + thoughtTokens,
            totalTokens = totalTokens,
            cachedTokens = cachedTokens
        )
    }

    override suspend fun generateImage(
        providerSetting: ProviderSetting,
        params: ImageGenerationParams
    ): ImageGenerationResult = withContext(Dispatchers.IO) {
        require(providerSetting is ProviderSetting.Google) {
            "Expected Google provider setting"
        }

        if (isGeminiImageGenerationModel(params.model.modelId)) {
            return@withContext generateImagesWithGeminiContent(
                providerSetting = providerSetting,
                modelId = params.model.modelId,
                prompt = params.prompt,
                referenceImagePaths = emptyList(),
                numOfImages = params.numOfImages,
                aspectRatio = params.aspectRatio,
                quality = params.quality,
                customHeaders = params.customHeaders,
                customBody = params.customBody,
            )
        }

        val requestBody = buildImagenPredictBody(params)

        val url = buildUrl(
            providerSetting = providerSetting,
            path = if (providerSetting.vertexAI) {
                "publishers/google/models/${params.model.modelId}:predict"
            } else {
                "models/${params.model.modelId}:predict"
            }
        )

        val request = transformRequest(
            providerSetting = providerSetting,
            request = Request.Builder()
                .url(url)
                .headers(params.customHeaders.toHeaders())
                .post(
                    requestBody.toJsonRequestBody()
                )
                .configureReferHeaders(providerSetting.baseUrl)
                .build()
        )

        val bodyStr = client.newCall(request).await().use { response ->
            if (!response.isSuccessful) {
                error("Failed to generate image: ${response.code} ${response.body.string()}")
            }
            response.body.string()
        }
        val bodyJson = json.parseToJsonElement(bodyStr).jsonObject

        val predictions = bodyJson["predictions"]?.jsonArray ?: error("No predictions in response")

        val items = predictions.mapNotNull { prediction ->
            val predictionObj = prediction.jsonObject
            val bytesBase64Encoded = predictionObj["bytesBase64Encoded"]?.jsonPrimitive?.contentOrNull

            if (bytesBase64Encoded != null) {
                val mimeType = predictionObj["mimeType"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.startsWith("image/", ignoreCase = true) }
                    ?: "image/png"
                ImageGenerationItem(
                    data = bytesBase64Encoded,
                    mimeType = mimeType
                )
            } else null
        }

        ImageGenerationResult(items = items)
    }

    override suspend fun editImage(
        providerSetting: ProviderSetting,
        params: ImageEditParams,
    ): ImageGenerationResult = withContext(Dispatchers.IO) {
        require(providerSetting is ProviderSetting.Google) {
            "Expected Google provider setting"
        }
        require(params.images.isNotEmpty()) {
            "At least one image is required"
        }

        generateImagesWithGeminiContent(
            providerSetting = providerSetting,
            modelId = params.model.modelId,
            prompt = params.prompt,
            referenceImagePaths = params.images,
            numOfImages = params.numOfImages,
            aspectRatio = params.aspectRatio,
            quality = params.quality,
            customHeaders = params.customHeaders,
            customBody = params.customBody,
        )
    }

    private suspend fun generateImagesWithGeminiContent(
        providerSetting: ProviderSetting.Google,
        modelId: String,
        prompt: String,
        referenceImagePaths: List<String>,
        numOfImages: Int,
        aspectRatio: ImageAspectRatio,
        quality: ImageGenerationQuality,
        customHeaders: List<me.rerere.ai.provider.CustomHeader>,
        customBody: List<me.rerere.ai.provider.CustomBody>,
    ): ImageGenerationResult {
        val inlineParts = referenceImagePaths.map { path ->
            val file = File(path)
            require(file.exists() && file.isFile) {
                "Reference image does not exist: $path"
            }
            val ext = file.extension.lowercase()
            require(ext in SUPPORTED_GOOGLE_EDIT_IMAGE_EXTENSIONS) {
                "Unsupported reference image type for Google image edit: $ext"
            }
            val size = file.length()
            require(size in 1..MAX_GOOGLE_REFERENCE_IMAGE_BYTES) {
                "Reference image size out of bounds ($size bytes): ${file.name}"
            }
            val mimeType = when (ext) {
                "jpg", "jpeg" -> "image/jpeg"
                "webp" -> "image/webp"
                else -> "image/png"
            }
            mimeType to Base64.getEncoder().encodeToString(file.readBytes())
        }

        val requestBody = buildGeminiImageContentBody(
            modelId = modelId,
            prompt = prompt,
            inlineImages = inlineParts,
            aspectRatio = aspectRatio,
            quality = quality,
            customBody = customBody,
        )

        val url = buildUrl(
            providerSetting = providerSetting,
            path = if (providerSetting.vertexAI) {
                "publishers/google/models/$modelId:generateContent"
            } else {
                "models/$modelId:generateContent"
            }
        )

        val targetCount = numOfImages.coerceIn(1, 4)
        val collected = mutableListOf<ImageGenerationItem>()
        var attempts = 0
        while (collected.size < targetCount && attempts < targetCount) {
            attempts++
            val request = transformRequest(
                providerSetting = providerSetting,
                request = Request.Builder()
                    .url(url)
                    .headers(customHeaders.toHeaders())
                    .post(requestBody.toJsonRequestBody())
                    .configureReferHeaders(providerSetting.baseUrl)
                    .build()
            )
            val bodyStr = client.newCall(request).await().use { response ->
                if (!response.isSuccessful) {
                    error("Failed to generate image: ${response.code} ${response.body.string()}")
                }
                response.body.string()
            }
            val parsed = parseGeminiImageResponse(bodyStr)
            if (parsed.isEmpty()) {
                val fallbackMessage = extractGeminiImageFailureDetail(bodyStr)
                error("Google image model returned no images${fallbackMessage?.let { ": $it" } ?: ""}")
            }
            collected.addAll(parsed)
        }

        return ImageGenerationResult(items = collected.take(targetCount))
    }

    companion object {
        private val SUPPORTED_GOOGLE_EDIT_IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp")
        private const val MAX_GOOGLE_REFERENCE_IMAGE_BYTES = 12L * 1024 * 1024

        internal fun isGeminiImageGenerationModel(modelId: String): Boolean {
            val lower = modelId.lowercase()
            return lower.contains("gemini") || lower.contains("banana")
        }

        internal fun resolveImagenAspectRatio(aspectRatio: ImageAspectRatio): String = when (aspectRatio) {
            ImageAspectRatio.SQUARE -> "1:1"
            ImageAspectRatio.PORTRAIT_3_4,
            ImageAspectRatio.PORTRAIT_2_3,
            ImageAspectRatio.PORTRAIT_4_5 -> "3:4"
            ImageAspectRatio.LANDSCAPE_4_3,
            ImageAspectRatio.LANDSCAPE_3_2,
            ImageAspectRatio.LANDSCAPE_5_4 -> "4:3"
            ImageAspectRatio.PORTRAIT -> "9:16"
            ImageAspectRatio.LANDSCAPE,
            ImageAspectRatio.ULTRAWIDE_21_9 -> "16:9"
        }

        internal fun resolveGeminiImageSize(
            quality: ImageGenerationQuality,
            modelId: String,
        ): String? {
            if (quality == ImageGenerationQuality.AUTO) return null
            val lower = modelId.lowercase()
            if (lower.contains("2.0-flash") || lower.contains("2.5-flash")) {
                return null
            }
            return when (quality) {
                ImageGenerationQuality.LOW -> "1K"
                ImageGenerationQuality.MEDIUM -> "2K"
                ImageGenerationQuality.HIGH -> "4K"
                ImageGenerationQuality.AUTO -> null
            }
        }

        internal fun buildImagenPredictBody(params: ImageGenerationParams): JsonObject =
            buildJsonObject {
                putJsonArray("instances") {
                    add(buildJsonObject {
                        put("prompt", params.prompt)
                    })
                }
                putJsonObject("parameters") {
                    put("sampleCount", params.numOfImages)
                    put("aspectRatio", resolveImagenAspectRatio(params.aspectRatio))
                }
            }.mergeCustomBody(params.customBody)

        internal fun buildGeminiImageContentBody(
            modelId: String,
            prompt: String,
            inlineImages: List<Pair<String, String>>,
            aspectRatio: ImageAspectRatio,
            quality: ImageGenerationQuality,
            customBody: List<me.rerere.ai.provider.CustomBody> = emptyList(),
        ): JsonObject = buildJsonObject {
            putJsonArray("contents") {
                add(buildJsonObject {
                    put("role", "user")
                    putJsonArray("parts") {
                        inlineImages.forEach { (mimeType, base64Data) ->
                            add(buildJsonObject {
                                putJsonObject("inlineData") {
                                    put("mimeType", mimeType)
                                    put("data", base64Data)
                                }
                            })
                        }
                        add(buildJsonObject {
                            put("text", prompt)
                        })
                    }
                })
            }
            putJsonObject("generationConfig") {
                putJsonArray("responseModalities") {
                    add(JsonPrimitive("IMAGE"))
                    add(JsonPrimitive("TEXT"))
                }
                putJsonObject("imageConfig") {
                    put("aspectRatio", aspectRatio.ratio)
                    resolveGeminiImageSize(quality, modelId)?.let { imageSize ->
                        put("imageSize", imageSize)
                    }
                }
            }
        }.mergeCustomBody(customBody)

        internal fun parseGeminiImageResponse(bodyStr: String): List<ImageGenerationItem> {
            val bodyJson = json.parseToJsonElement(bodyStr).jsonObject
            val candidates = bodyJson["candidates"]?.jsonArray ?: return emptyList()
            val results = mutableListOf<ImageGenerationItem>()
            candidates.forEach { candidateEl ->
                val parts = candidateEl.jsonObject["content"]?.jsonObject?.get("parts")?.jsonArray
                    ?: return@forEach
                parts.forEach { partEl ->
                    val partObj = partEl.jsonObject
                    val inlineObj = (partObj["inlineData"] ?: partObj["inline_data"]) as? JsonObject
                        ?: return@forEach
                    val mimeType = (inlineObj["mimeType"] ?: inlineObj["mime_type"])
                        ?.jsonPrimitiveOrNull?.contentOrNull
                        ?: return@forEach
                    val data = inlineObj["data"]?.jsonPrimitiveOrNull?.contentOrNull
                        ?.takeIf { it.isNotBlank() }
                        ?: return@forEach
                    if (mimeType.startsWith("image/", ignoreCase = true)) {
                        results.add(ImageGenerationItem(data = data, mimeType = mimeType))
                    }
                }
            }
            return results
        }

        private fun extractGeminiImageFailureDetail(bodyStr: String): String? = runCatching {
            val root = json.parseToJsonElement(bodyStr).jsonObject
            val blockReason = root["promptFeedback"]?.jsonObject?.get("blockReason")
                ?.jsonPrimitiveOrNull?.contentOrNull
            if (!blockReason.isNullOrBlank()) return@runCatching "blockReason=$blockReason"
            val firstCandidate = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
            val finishReason = firstCandidate?.get("finishReason")?.jsonPrimitiveOrNull?.contentOrNull
            val textParts = firstCandidate?.get("content")?.jsonObject?.get("parts")?.jsonArray
                ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitiveOrNull?.contentOrNull?.trim() }
                ?.filter { it.isNotBlank() }
                ?.joinToString(" ")
                ?.take(200)
            listOfNotNull(
                finishReason?.takeIf { it.isNotBlank() && it != "STOP" }?.let { "finishReason=$it" },
                textParts?.takeIf { it.isNotBlank() },
            ).joinToString(" | ").takeIf { it.isNotBlank() }
        }.getOrNull()
    }
}
