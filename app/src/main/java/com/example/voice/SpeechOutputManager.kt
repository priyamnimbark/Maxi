package com.example.voice

import android.content.Context
import com.example.data.ApiConfig
import com.example.data.LogCategory
import com.example.data.MaxiRepository
import com.example.data.TtsSource

/**
 * Coordinates voice output: Azure hi-IN-SwaraNeural primary, Android hi-IN TTS fallback.
 */
class SpeechOutputManager(
    context: Context,
    private val repository: MaxiRepository
) {
    private val azureTts = AzureTtsClient(context)
    private val androidTts = AndroidTtsFallback(context)

    suspend fun speak(
        text: String,
        config: ApiConfig,
        onStarted: (TtsSource) -> Unit,
        speechRate: Float = 1.0f,
        pitch: Float = 1.0f
    ): TtsSource {
        stop()
        val hasAzure = config.azureSpeechKey.isNotBlank() && config.azureRegion.isNotBlank()
        if (hasAzure) {
            onStarted(TtsSource.AZURE)
            val result = azureTts.synthesizeAndPlay(
                apiKey = config.azureSpeechKey,
                region = config.azureRegion,
                text = text
            )
            if (result.isSuccess) {
                repository.log(LogCategory.TTS, "Azure SwaraNeural spoken", "region=${config.azureRegion}")
                return TtsSource.AZURE
            }
            val reason = result.exceptionOrNull()?.message ?: "unknown error"
            repository.log(LogCategory.TTS, "Azure TTS failed, using Android fallback", reason)
        } else {
            repository.log(
                LogCategory.TTS,
                "Using Android hi-IN TTS fallback",
                "Azure Speech key or region not set"
            )
        }

        onStarted(TtsSource.ANDROID)
        androidTts.speak(text, speechRate = speechRate, pitch = pitch)
        return TtsSource.ANDROID
    }

    suspend fun testAzure(key: String, region: String): Result<Unit> {
        stop()
        return azureTts.synthesizeAndPlay(
            apiKey = key,
            region = region,
            text = "Namaste, main Maxi hu. Azure Swara voice ready hai."
        )
    }

    fun stop() {
        azureTts.stop()
        androidTts.stop()
    }

    fun shutdown() {
        azureTts.stop()
        androidTts.shutdown()
    }
}
