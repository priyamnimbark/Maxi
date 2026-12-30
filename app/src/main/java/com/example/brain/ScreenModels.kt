package com.example.brain

import android.graphics.Rect

/**
 * In-memory representations for Screen Understanding and YouTube Comment War Mode.
 * Never persisted to Room database or written to logs.
 */
data class ScreenTextNode(
    val text: String,
    val bounds: Rect,
    val isEditable: Boolean = false,
    val isFocused: Boolean = false,
    val className: String = "",
    val viewId: String = "",
    val hintText: String = ""
)

sealed interface ScreenCaptureResult {
    data class Success(val snapshot: ScreenSnapshot) : ScreenCaptureResult
    data class Blocked(val packageName: String) : ScreenCaptureResult
    data class Failure(val reason: String, val packageName: String = "") : ScreenCaptureResult
}

data class ScreenSnapshot(
    val packageName: String,
    val nodes: List<ScreenTextNode>,
    val combinedText: String,
    val totalNodeCount: Int
)

data class YoutubeCommentResult(
    val meaningHinglish: String,
    val emotion: String,
    val reply: String,
    val replyLanguage: String
)

data class ScreenModeState(
    val isProcessing: Boolean = false,
    val statusNote: String? = null,
    val lastYoutubeParentComment: String? = null,
    val lastYoutubeMeaning: String? = null,
    val lastYoutubeEmotion: String? = null,
    val lastYoutubeReply: String? = null,
    val lastYoutubeReplyLanguage: String? = null,
    val candidateComments: List<String> = emptyList(),
    val clipboardFallbackUsed: Boolean = false
)
