/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.ai.provider.providers

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import me.rerere.ai.provider.EmbeddingGenerationParams
import me.rerere.ai.provider.EmbeddingGenerationResult
import me.rerere.ai.provider.ImageEditParams
import me.rerere.ai.provider.ImageGenerationParams
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.Provider
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.provider.providers.openai.ChatCompletionsAPI
import me.rerere.ai.provider.providers.openai.ResponseAPI
import me.rerere.ai.ui.ImageAspectRatio
import me.rerere.ai.ui.ImageGenerationItem
import me.rerere.ai.ui.ImageGenerationQuality
import me.rerere.ai.ui.ImageGenerationResult
import me.rerere.ai.ui.MessageChunk
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.util.KeyRoulette
import me.rerere.ai.util.json
import me.rerere.ai.util.mergeCustomBody
import me.rerere.ai.util.toHeaders
import me.rerere.common.http.await
import me.rerere.common.http.getByKey
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MultipartBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64

class OpenAIProvider(
    private val client: OkHttpClient,
    context: Context? = null
) : Provider<ProviderSetting.OpenAI> {
    private val keyRoulette = if (context != null) KeyRoulette.lru(context) else KeyRoulette.default()

    private val chatCompletionsAPI = ChatCompletionsAPI(client = client, keyRoulette = keyRoulette)
    private val responseAPI = ResponseAPI(client = client, keyRoulette = keyRoulette)
    private val openCodeClaude by lazy { ClaudeProvider(client, context) }
    private val openCodeGoogle by lazy { GoogleProvider(client, context) }


    override suspend fun listModels(providerSetting: ProviderSetting.OpenAI): List<Model> =
        withContext(Dispatchers.IO) {
            val openCodeRoot = openCodeApiRoot(providerSetting.baseUrl)
            val key = keyRoulette.next(providerSetting.apiKey, providerSetting.id.toString())
            val request = Request.Builder()
                .url("${openCodeRoot?.let { "$it/v1" } ?: providerSetting.baseUrl.trimEnd('/')}/models")
                .apply { if (openCodeRoot != null) header("User-Agent", "WatermelonChat/1.0") }
                .addHeader("Authorization", "Bearer $key")
                .get()
                .build()

            val response = client.newCall(request).await()
            if (!response.isSuccessful) {
                error("Failed to get models: ${response.code} ${response.body?.string()}")
            }

            val bodyStr = response.body?.string() ?: ""
            val bodyJson = json.parseToJsonElement(bodyStr).jsonObject
            val data = bodyJson["data"]?.jsonArray ?: return@withContext emptyList()

            data.mapNotNull { modelJson ->
                val modelObj = modelJson.jsonObject
                val id = modelObj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                // SystemOne uses a separate protocol that this provider does not implement.
                if (openCodeRoot != null && id.startsWith("jev-")) return@mapNotNull null

                Model(
                    modelId = id,
                    displayName = id,
                )
            }
        }

    override suspend fun getBalance(providerSetting: ProviderSetting.OpenAI): String = withContext(Dispatchers.IO) {
        val key = keyRoulette.next(providerSetting.apiKey, providerSetting.id.toString())
        val url = if (providerSetting.balanceOption.apiPath.startsWith("http")) {
            providerSetting.balanceOption.apiPath
        } else {
            "${providerSetting.baseUrl}${providerSetting.balanceOption.apiPath}"
        }
        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $key")
            .get()
            .build()
        val response = client.newCall(request).await()
        if (!response.isSuccessful) {
            error("Failed to get balance: ${response.code} ${response.body?.string()}")
        }

        val bodyStr = response.body.string()
        val bodyJson = json.parseToJsonElement(bodyStr).jsonObject
        val value = bodyJson.getByKey(providerSetting.balanceOption.resultPath)
        val digitalValue = value.toFloatOrNull()
        if(digitalValue != null) {
            "%.2f".format(digitalValue)
        } else {
            value
        }
    }

    override suspend fun streamText(
        providerSetting: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams
    ): Flow<MessageChunk> {
        val adapted = adaptOpenCodeRequest(providerSetting, params, messages.firstOrNull()?.id?.toString())
        return when (val setting = adapted.provider) {
            is ProviderSetting.Claude -> openCodeClaude.streamText(setting, messages, adapted.params)
            is ProviderSetting.Google -> openCodeGoogle.streamText(setting, messages, adapted.params)
            is ProviderSetting.OpenAI -> streamOpenAI(setting, messages, adapted.params)
            else -> error("Unsupported OpenCode protocol")
        }
    }

    private suspend fun streamOpenAI(
        providerSetting: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): Flow<MessageChunk> = if (providerSetting.useResponseApi) {
        responseAPI.streamText(
            providerSetting = providerSetting,
            messages = messages,
            params = params
        )
    } else {
        chatCompletionsAPI.streamText(
            providerSetting = providerSetting,
            messages = messages,
            params = params
        )
    }

    override suspend fun generateText(
        providerSetting: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams
    ): MessageChunk {
        val adapted = adaptOpenCodeRequest(providerSetting, params, messages.firstOrNull()?.id?.toString())
        return when (val setting = adapted.provider) {
            is ProviderSetting.Claude -> openCodeClaude.generateText(setting, messages, adapted.params)
            is ProviderSetting.Google -> openCodeGoogle.generateText(setting, messages, adapted.params)
            is ProviderSetting.OpenAI -> generateOpenAI(setting, messages, adapted.params)
            else -> error("Unsupported OpenCode protocol")
        }
    }

    private suspend fun generateOpenAI(
        providerSetting: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): MessageChunk = if (providerSetting.useResponseApi) {
        responseAPI.generateText(
            providerSetting = providerSetting,
            messages = messages,
            params = params
        )
    } else {
        chatCompletionsAPI.generateText(
            providerSetting = providerSetting,
            messages = messages,
            params = params
        )
    }

    override suspend fun generateEmbedding(
        providerSetting: ProviderSetting.OpenAI,
        params: EmbeddingGenerationParams
    ): EmbeddingGenerationResult = withContext(Dispatchers.IO) {
        require(params.input.isNotEmpty()) { "Embedding input cannot be empty" }

        val key = keyRoulette.next(providerSetting.apiKey, providerSetting.id.toString())
        val requestBody = json.encodeToString(
            buildJsonObject {
                put("model", params.model.modelId)
                if (params.input.size == 1) {
                    put("input", params.input.first())
                } else {
                    putJsonArray("input") {
                        params.input.forEach { add(JsonPrimitive(it)) }
                    }
                }
                params.dimensions?.let { put("dimensions", it) }
            }.mergeCustomBody(params.customBody)
        )

        val request = Request.Builder()
            .url("${providerSetting.baseUrl}/embeddings")
            .headers(params.customHeaders.toHeaders())
            .addHeader("Authorization", "Bearer $key")
            .addHeader("Content-Type", "application/json")
            .post(requestBody.toRequestBody("application/json".toMediaType()))
            .build()

        val response = client.newCall(request).await()
        if (!response.isSuccessful) {
            error("Failed to generate embedding: ${response.code} ${response.body?.string()}")
        }

        val bodyStr = response.body?.string() ?: ""
        val bodyJson = json.parseToJsonElement(bodyStr).jsonObject
        val data = bodyJson["data"]?.jsonArray ?: error("No data in response")
        val model = bodyJson["model"]?.jsonPrimitive?.contentOrNull ?: params.model.modelId

        val embeddings = data.map { embeddingJson ->
            val embeddingArray = embeddingJson.jsonObject["embedding"]?.jsonArray
                ?: error("No embedding in response")
            embeddingArray.map { it.jsonPrimitive.content.toFloat() }
        }

        EmbeddingGenerationResult(
            model = model,
            embeddings = embeddings
        )
    }

    override suspend fun generateImage(
        providerSetting: ProviderSetting,
        params: ImageGenerationParams
    ): ImageGenerationResult = withContext(Dispatchers.IO) {
        require(providerSetting is ProviderSetting.OpenAI) {
            "Expected OpenAI provider setting"
        }

        val key = keyRoulette.next(providerSetting.apiKey, providerSetting.id.toString())
        val requestBody = json.encodeToString(buildImageGenerationBody(params))

        val request = Request.Builder()
            .url("${providerSetting.baseUrl.trimEnd('/')}/images/generations")
            .headers(params.customHeaders.toHeaders())
            .addHeader("Authorization", "Bearer $key")
            .addHeader("Content-Type", "application/json")
            .post(requestBody.toRequestBody("application/json".toMediaType()))
            .build()

        val bodyStr = client.newCall(request).await().use { response ->
            if (!response.isSuccessful) {
                error("Failed to generate image: ${response.code} ${response.body.string()}")
            }
            response.body.string()
        }

        ImageGenerationResult(items = parseImageResponseItems(bodyStr))
    }

    override suspend fun editImage(
        providerSetting: ProviderSetting,
        params: ImageEditParams
    ): ImageGenerationResult = withContext(Dispatchers.IO) {
        require(providerSetting is ProviderSetting.OpenAI) {
            "Expected OpenAI provider setting"
        }
        require(params.images.isNotEmpty()) {
            "At least one image is required"
        }

        val key = keyRoulette.next(providerSetting.apiKey, providerSetting.id.toString())
        val customKeys = params.customBody.mapTo(mutableSetOf()) { it.key }
        val bodyBuilder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("model", params.model.modelId)
            .addFormDataPart("prompt", params.prompt)
            .addFormDataPart("n", params.numOfImages.toString())

        if ("size" !in customKeys) {
            bodyBuilder.addFormDataPart(
                "size",
                resolveOpenAiImageSize(params.aspectRatio, params.model.modelId)
            )
        }
        if ("aspect_ratio" !in customKeys && shouldEmitOpenAiAspectRatioField(params.model.modelId)) {
            bodyBuilder.addFormDataPart("aspect_ratio", params.aspectRatio.ratio)
        }
        if ("quality" !in customKeys) {
            resolveOpenAiImageQuality(params.quality, params.model.modelId)?.let { quality ->
                bodyBuilder.addFormDataPart("quality", quality)
            }
        }

        val imageFieldName = if (params.images.size == 1) "image" else "image[]"
        params.images.forEach { path ->
            val imageFile = File(path)
            require(imageFile.exists()) {
                "Image file does not exist: $path"
            }
            require(imageFile.extension.lowercase() in SUPPORTED_EDIT_IMAGE_EXTENSIONS) {
                "Unsupported image file type for OpenAI edit: ${imageFile.extension}"
            }
            bodyBuilder.addFormDataPart(
                imageFieldName,
                imageFile.name,
                imageFile.asRequestBody(imageFile.imageMediaType().toMediaType())
            )
        }

        params.customBody.forEach { customBody ->
            val value = when (val element = customBody.value) {
                is JsonPrimitive -> element.contentOrNull ?: element.toString()
                else -> element.toString()
            }
            bodyBuilder.addFormDataPart(customBody.key, value)
        }

        val request = Request.Builder()
            .url("${providerSetting.baseUrl.trimEnd('/')}/images/edits")
            .headers(params.customHeaders.toHeaders())
            .addHeader("Authorization", "Bearer $key")
            .post(bodyBuilder.build())
            .build()

        val bodyStr = client.newCall(request).await().use { response ->
            if (!response.isSuccessful) {
                error("Failed to edit image: ${response.code} ${response.body.string()}")
            }
            response.body.string()
        }

        ImageGenerationResult(items = parseImageResponseItems(bodyStr))
    }

    private suspend fun parseImageResponseItems(bodyStr: String): List<ImageGenerationItem> {
        val bodyJson = json.parseToJsonElement(bodyStr).jsonObject
        val data = bodyJson["data"]?.jsonArray ?: error("No data in response")
        val defaultMime = when (bodyJson["output_format"]?.jsonPrimitive?.contentOrNull?.lowercase()) {
            "jpeg", "jpg" -> "image/jpeg"
            "webp" -> "image/webp"
            else -> "image/png"
        }

        return data.map { imageJson ->
            val imageObj = imageJson.jsonObject
            val b64Json = imageObj["b64_json"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            if (b64Json != null) {
                ImageGenerationItem(
                    data = b64Json,
                    mimeType = defaultMime
                )
            } else {
                val imageUrl = imageObj["url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: error("No b64_json or url in response")
                downloadImageAsBase64(imageUrl, defaultMime)
            }
        }
    }

    private suspend fun downloadImageAsBase64(
        url: String,
        fallbackMimeType: String,
    ): ImageGenerationItem {
        val parsed = url.toHttpUrlOrNull()
            ?: error("Invalid image URL returned by provider")
        require(parsed.scheme == "http" || parsed.scheme == "https") {
            "Unsupported image URL scheme: ${parsed.scheme}"
        }
        val request = Request.Builder()
            .url(parsed)
            .get()
            .build()

        return client.newCall(request).await().use { response ->
            if (!response.isSuccessful) {
                error("Failed to download generated image: ${response.code}")
            }
            val body = response.body
            val contentLength = body.contentLength()
            if (contentLength > MAX_DOWNLOAD_IMAGE_BYTES) {
                error("Generated image exceeds size limit ($contentLength bytes)")
            }
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0L
            body.byteStream().use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_DOWNLOAD_IMAGE_BYTES) {
                        error("Generated image exceeds size limit ($MAX_DOWNLOAD_IMAGE_BYTES bytes)")
                    }
                    output.write(buffer, 0, read)
                }
            }
            val contentType = response.header("Content-Type")
                ?.substringBefore(';')
                ?.trim()
                ?.takeIf { it.startsWith("image/", ignoreCase = true) }
                ?: fallbackMimeType
            ImageGenerationItem(
                data = Base64.getEncoder().encodeToString(output.toByteArray()),
                mimeType = contentType
            )
        }
    }

    private fun File.imageMediaType(): String = when (extension.lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        else -> "image/png"
    }

    companion object {
        private val SUPPORTED_EDIT_IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp")
        private const val MAX_DOWNLOAD_IMAGE_BYTES = 20L * 1024 * 1024

        internal fun buildImageGenerationBody(params: ImageGenerationParams) =
            buildJsonObject {
                put("model", params.model.modelId)
                put("prompt", params.prompt)
                put("n", params.numOfImages)
                put("size", resolveOpenAiImageSize(params.aspectRatio, params.model.modelId))
                if (shouldEmitOpenAiAspectRatioField(params.model.modelId)) {
                    put("aspect_ratio", params.aspectRatio.ratio)
                }
                resolveOpenAiImageQuality(params.quality, params.model.modelId)?.let { quality ->
                    put("quality", quality)
                }
            }.mergeCustomBody(params.customBody)

        internal fun resolveOpenAiImageSize(
            aspectRatio: ImageAspectRatio,
            modelId: String,
        ): String {
            if (aspectRatio == ImageAspectRatio.SQUARE) return "1024x1024"
            val isDalle3 = modelId.lowercase().contains("dall-e-3")
            return if (aspectRatio.widthToHeight > 1f) {
                if (isDalle3) "1792x1024" else "1536x1024"
            } else {
                if (isDalle3) "1024x1792" else "1024x1536"
            }
        }

        internal fun shouldEmitOpenAiAspectRatioField(modelId: String): Boolean {
            val lower = modelId.lowercase()
            return !lower.contains("gpt-image") &&
                !lower.contains("dall-e") &&
                !lower.contains("chatgpt-image")
        }

        internal fun resolveOpenAiImageQuality(
            quality: ImageGenerationQuality,
            modelId: String,
        ): String? {
            if (quality == ImageGenerationQuality.AUTO) return null
            val isDalle3 = modelId.lowercase().contains("dall-e-3")
            return if (isDalle3) {
                when (quality) {
                    ImageGenerationQuality.HIGH -> "hd"
                    ImageGenerationQuality.LOW, ImageGenerationQuality.MEDIUM -> "standard"
                    ImageGenerationQuality.AUTO -> null
                }
            } else {
                when (quality) {
                    ImageGenerationQuality.LOW -> "low"
                    ImageGenerationQuality.MEDIUM -> "medium"
                    ImageGenerationQuality.HIGH -> "high"
                    ImageGenerationQuality.AUTO -> null
                }
            }
        }
    }
}
