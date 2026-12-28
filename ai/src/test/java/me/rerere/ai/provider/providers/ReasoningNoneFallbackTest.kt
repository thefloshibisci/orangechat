package me.rerere.ai.provider.providers

import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelAbility
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.provider.providers.google.InteractionsAPI
import me.rerere.ai.provider.providers.openai.resolveResponseReasoningEffort
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.util.KeyRoulette
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ReasoningNoneFallbackTest {
    private fun reasoningModel(
        id: String,
        codexEfforts: List<String> = emptyList(),
    ) = Model(
        modelId = id,
        displayName = id,
        abilities = listOf(ModelAbility.REASONING),
        codexReasoningEfforts = codexEfforts,
    )

    @Test
    fun `responses api omits effort none for models that do not support none`() {
        for (modelId in listOf("o1", "o3", "o4-mini", "gpt-5", "gpt-5-codex", "gpt-6.3-astra", "relay-thinking")) {
            val effort = resolveResponseReasoningEffort(
                TextGenerationParams(
                    model = reasoningModel(modelId),
                    reasoningLevel = ReasoningLevel.OFF,
                )
            )
            assertNull("Expected null effort for $modelId when OFF", effort)
        }

        // AUTO always omits effort
        assertNull(
            resolveResponseReasoningEffort(
                TextGenerationParams(
                    model = reasoningModel("gpt-5.2"),
                    reasoningLevel = ReasoningLevel.AUTO,
                )
            )
        )

        // Models known to support "none" still pass "none"
        assertEquals(
            "none",
            resolveResponseReasoningEffort(
                TextGenerationParams(
                    model = reasoningModel("gpt-5.2"),
                    reasoningLevel = ReasoningLevel.OFF,
                )
            )
        )

        // Explicit codex effort list clamps OFF to lowest supported level
        assertEquals(
            "low",
            resolveResponseReasoningEffort(
                TextGenerationParams(
                    model = reasoningModel("gpt-6-astra", listOf("low", "medium", "high")),
                    reasoningLevel = ReasoningLevel.OFF,
                )
            )
        )

        // Explicit non-OFF reasoning levels pass through
        assertEquals(
            "high",
            resolveResponseReasoningEffort(
                TextGenerationParams(
                    model = reasoningModel("gpt-6.3-astra"),
                    reasoningLevel = ReasoningLevel.HIGH,
                )
            )
        )
    }

    @Test
    fun `google interactions api avoids minimal on gemini-3-pro and omits thinking_level when auto`() {
        val api = InteractionsAPI(OkHttpClient(), KeyRoulette.default())
        val proOff = api.buildRequestBody(
            messages = listOf(UIMessage.user("hi")),
            params = TextGenerationParams(
                model = reasoningModel("gemini-3-pro-preview"),
                reasoningLevel = ReasoningLevel.OFF,
            ),
            stream = false,
        )
        assertEquals(
            "low",
            proOff["generation_config"]!!.jsonObject["thinking_level"]!!.jsonPrimitive.content,
        )

        val flashOff = api.buildRequestBody(
            messages = listOf(UIMessage.user("hi")),
            params = TextGenerationParams(
                model = reasoningModel("gemini-3-flash-preview"),
                reasoningLevel = ReasoningLevel.OFF,
            ),
            stream = false,
        )
        assertEquals(
            "minimal",
            flashOff["generation_config"]!!.jsonObject["thinking_level"]!!.jsonPrimitive.content,
        )

        val autoBody = api.buildRequestBody(
            messages = listOf(UIMessage.user("hi")),
            params = TextGenerationParams(
                model = reasoningModel("gemini-3-pro-preview"),
                reasoningLevel = ReasoningLevel.AUTO,
            ),
            stream = false,
        )
        val genConfig = autoBody["generation_config"]!!.jsonObject
        assertFalse("thinking_level" in genConfig)
    }
}
