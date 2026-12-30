package com.example.data

/**
 * Encrypted configuration saved by the user in Settings.
 * API keys are never hardcoded in source code.
 */
data class ApiConfig(
    val geminiApiKey: String = "",
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
    val azureSpeechKey: String = "",
    val azureRegion: String = "",
    val youtubeApiKey: String = "",
    val wakeWordEnabled: Boolean = false,
    val overlayEnabled: Boolean = false,
    val overlayXFraction: Float = 1.0f,
    val overlayYFraction: Float = 0.35f,
    val kwsThreshold: Float = 0.25f,
    val kwsBoostScore: Float = 1.5f,
    val maxiStyle: String = "AUTO",
    val hapticFeedbackEnabled: Boolean = true,
    val reducedMotion: Boolean = false
) {
    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-2.5-flash-lite"
    }
}

enum class ChatSender {
    USER,
    MAXI
}

enum class TtsSource {
    NONE,
    AZURE,
    ANDROID
}

enum class LogCategory {
    WAKE,
    STT,
    PARSER,
    AI,
    TTS,
    SYSTEM,
    ERROR
}

sealed interface AssistantStatus {
    data object Idle : AssistantStatus
    data object WakeListening : AssistantStatus
    data object ModelMissing : AssistantStatus
    data class SttListening(val partialText: String = "") : AssistantStatus
    data object Thinking : AssistantStatus
    data class Speaking(val source: TtsSource) : AssistantStatus
    data class Error(val message: String) : AssistantStatus
}

data class ParsedIntent(
    val action: String,
    val target: String = "",
    val value: String = ""
)

data class BrainResult(
    val reply: String,
    val intent: ParsedIntent? = null,
    val rawIntentJson: String? = null,
    val source: String, // "LOCAL_RULE" or "GEMINI"
    val style: String? = null,
    val emotion: String? = null
)

data class KwsModelInfo(
    val isReady: Boolean = false,
    val encoderFile: String = "",
    val decoderFile: String = "",
    val joinerFile: String = "",
    val tokensFile: String = "",
    val bpeModelFile: String? = null,
    val keywordsFile: String = "",
    val keywordsLine: String = "",
    val tokenizerMethod: String = "",
    val totalSizeBytes: Long = 0L
)

sealed interface ModelDownloadState {
    data object Idle : ModelDownloadState
    data class Downloading(val progressPercent: Int, val downloadedMb: Float, val totalMb: Float) : ModelDownloadState
    data class Extracting(val message: String) : ModelDownloadState
    data class Ready(val info: KwsModelInfo) : ModelDownloadState
    data class Failed(val error: String) : ModelDownloadState
}
