/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.tts.provider

import android.content.Context
import kotlinx.coroutines.flow.Flow
import me.rerere.tts.model.AudioChunk
import me.rerere.tts.model.TTSRequest
import me.rerere.tts.model.SpeechMarkup
import me.rerere.tts.model.SpeechStyle
import me.rerere.tts.provider.providers.GeminiTTSProvider
import me.rerere.tts.provider.providers.GroqTTSProvider
import me.rerere.tts.provider.providers.MiMoTTSProvider
import me.rerere.tts.provider.providers.MiniMaxTTSProvider
import me.rerere.tts.provider.providers.OpenAITTSProvider
import me.rerere.tts.provider.providers.QwenTTSProvider
import me.rerere.tts.provider.providers.SystemTTSProvider
import me.rerere.tts.provider.providers.ElevenLabsTTSProvider
import me.rerere.tts.provider.providers.XAITTSProvider

class TTSManager(private val context: Context) {
    private val openAIProvider = OpenAITTSProvider()
    private val geminiProvider = GeminiTTSProvider()
    private val systemProvider = SystemTTSProvider()
    private val miniMaxProvider = MiniMaxTTSProvider()
    private val qwenProvider = QwenTTSProvider()
    private val groqProvider = GroqTTSProvider()
    private val xaiProvider = XAITTSProvider()
    private val miMoProvider = MiMoTTSProvider()
    private val elevenLabsProvider = ElevenLabsTTSProvider()

    fun generateSpeech(
        providerSetting: TTSProviderSetting,
        request: TTSRequest
    ): Flow<AudioChunk> {
        // Never send a MiniMax hint or tag to a provider that has not explicitly opted in.
        val compatibleRequest = compatibleSpeechRequest(providerSetting, request)
        return when (providerSetting) {
            is TTSProviderSetting.OpenAI -> openAIProvider.generateSpeech(context, providerSetting, compatibleRequest)
            is TTSProviderSetting.Gemini -> geminiProvider.generateSpeech(context, providerSetting, compatibleRequest)
            is TTSProviderSetting.SystemTTS -> systemProvider.generateSpeech(context, providerSetting, compatibleRequest)
            is TTSProviderSetting.MiniMax -> miniMaxProvider.generateSpeech(context, providerSetting, compatibleRequest)
            is TTSProviderSetting.Qwen -> qwenProvider.generateSpeech(context, providerSetting, compatibleRequest)
            is TTSProviderSetting.Groq -> groqProvider.generateSpeech(context, providerSetting, compatibleRequest)
            is TTSProviderSetting.XAI -> xaiProvider.generateSpeech(context, providerSetting, compatibleRequest)
            is TTSProviderSetting.MiMo -> miMoProvider.generateSpeech(context, providerSetting, compatibleRequest)
            is TTSProviderSetting.ElevenLabs -> elevenLabsProvider.generateSpeech(context, providerSetting, compatibleRequest)
        }
    }
}

internal fun compatibleSpeechRequest(setting: TTSProviderSetting, request: TTSRequest): TTSRequest = when (setting) {
    is TTSProviderSetting.MiniMax -> request.copy(text = SpeechMarkup.withoutElevenLabsTags(request.text))
    is TTSProviderSetting.ElevenLabs -> request.copy(
        text = SpeechMarkup.plainText(request.text),
        style = SpeechStyle(stability = request.style.stability, similarityBoost = request.style.similarityBoost),
    )
    else -> request.copy(text = SpeechMarkup.withoutElevenLabsTags(SpeechMarkup.plainText(request.text)), style = SpeechStyle())
}
