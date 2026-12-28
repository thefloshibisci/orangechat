package me.rerere.ai.provider.providers

import kotlinx.coroutines.runBlocking
import me.rerere.ai.provider.ModelType
import me.rerere.ai.provider.ProviderSetting
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleProviderListModelsTest {
    private val settings = ProviderSetting.Google(apiKey = "secret-test-key")

    private fun list(
        google: ProviderSetting.Google = settings,
        code: Int = 200,
        respond: (Request) -> String,
    ) = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(code).message("response").body(respond(request).toResponseBody()).build()
        }.build()
        GoogleProvider(client).listModels(google)
    }

    @Test
    fun toleratesIncompleteEntriesAndMergesPages() {
        val models = list(settings.copy(baseUrl = "https://proxy.example/v1beta/")) { request ->
            check(request.url.encodedPath == "/v1beta/models")
            check(request.header("x-goog-api-key") == settings.apiKey)
            when (request.url.queryParameter("pageToken")) {
                null -> """{"models":[null,{},{"name":false},{"name":"models/a"},
                    {"name":"models/b","displayName":"B","supportedGenerationMethods":[]},
                    {"name":"models/c","supportedGenerationMethods":[{},null,"predict"]},
                    {"name":"models/d","supportedGenerationMethods":["embedContent"]},
                    {"name":"models/e","supportedGenerationMethods":["generateContent","predict"]}],
                    "nextPageToken":"a+b&c"}"""
                "a+b&c" -> """{"data":[{"id":"b"},{"id":"vendor/f","name":" ","displayName":null},
                    {"id":"g","supportedGenerationMethods":["generateImages"]}]}"""
                else -> error("unexpected token")
            }
        }
        assertEquals(listOf("a", "B", "c", "d", "e", "vendor/f", "g"), models.map { it.displayName })
        assertEquals(listOf("CHAT", "CHAT", "IMAGE", "EMBEDDING", "CHAT", "CHAT", "IMAGE"),
            models.map { it.type.name })
    }

    @Test
    fun listsPublisherModels() {
        val model = list(settings.copy(vertexAI = true)) {
            check(it.url.encodedPath == "/v1beta1/publishers/google/models")
            check(it.url.queryParameter("key") == settings.apiKey)
            """{"publisherModels":[{"name":"publishers/google/models/gemini"}]}"""
        }.single()
        assertEquals("gemini", model.modelId)
        assertEquals(ModelType.CHAT, model.type)
    }

    @Test
    fun rejectsErrorsWithoutEchoingSecrets() {
        val message = runCatching {
            list(code = 403) { """{"error":{"message":"Bearer secret-test-key"}}""" }
        }.exceptionOrNull()?.message.orEmpty()
        assertTrue(message.contains("HTTP 403"))
        assertFalse(message.contains(settings.apiKey))
        val vertex = runCatching { list(settings.copy(vertexAI = true)) { "{}" } }
        assertTrue(vertex.exceptionOrNull()?.message.orEmpty().contains("Vertex AI"))
        assertTrue(list { """{"data":[]}""" }.isEmpty())
    }

    @Test
    fun stopsAtRepeatedTokenAndPageLimit() {
        var calls = 0
        list {
            calls++
            """{"models":[],"nextPageToken":"same"}"""
        }
        assertEquals(2, calls)
        calls = 0
        list { """{"models":[],"nextPageToken":"${++calls}"}""" }
        assertEquals(20, calls)
    }
}
