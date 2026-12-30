package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.example.brain.AppLauncher
import com.example.brain.GeminiClient
import com.example.brain.LocalRuleParser
import com.example.brain.ScreenCaptureResult
import com.example.brain.ScreenModeState
import com.example.brain.ScreenSnapshot
import com.example.brain.ScreenTextNode
import com.example.data.AssistantStatus
import com.example.data.ChatSender
import com.example.data.LogCategory
import com.example.data.MaxiRepository
import com.example.data.SecurePreferences
import com.example.data.TtsSource
import com.example.service.MaxiAccessibilityService
import com.example.voice.SpeechInputManager
import com.example.voice.SpeechOutputManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shared application-level orchestrator linking UI, MaxiAssistantService,
 * MaxiAccessibilityService (on-demand Screen Dekho / YouTube Comment War Mode),
 * SpeechRecognizer (hi-IN), LocalRuleParser, GeminiClient, and SpeechOutputManager.
 */
class MaxiAssistantCoordinator(
    private val context: Context,
    private val prefs: SecurePreferences,
    private val repository: MaxiRepository,
    private val geminiClient: GeminiClient,
    private val speechOutput: SpeechOutputManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _status = MutableStateFlow<AssistantStatus>(AssistantStatus.Idle)
    val status: StateFlow<AssistantStatus> = _status.asStateFlow()

    // Strictly in-memory state for screen understanding and YouTube comment replies (never saved to Room/logs)
    private val _screenModeState = MutableStateFlow(ScreenModeState())
    val screenModeState: StateFlow<ScreenModeState> = _screenModeState.asStateFlow()

    @Volatile
    var onPauseWakeWord: (() -> Unit)? = null

    @Volatile
    var onResumeWakeWord: (() -> Unit)? = null

    @Volatile
    var isWakeWordActive: (() -> Boolean)? = null

    private var activeTurnJob: Job? = null

    private val speechInput = SpeechInputManager(
        context = context,
        onPartial = { partial ->
            _status.value = AssistantStatus.SttListening(partial)
        },
        onFinal = { text ->
            scope.launch {
                repository.log(LogCategory.STT, "Speech recognized (hi-IN)", text)
                handleUserText(text, trigger = "VOICE")
            }
        },
        onError = { err ->
            scope.launch {
                repository.log(LogCategory.STT, "Speech recognition ended", err)
                _status.value = AssistantStatus.Error(err)
                restoreIdleOrWake()
            }
        }
    )

    fun updateServiceStatus(newStatus: AssistantStatus) {
        val current = _status.value
        if (current is AssistantStatus.SttListening ||
            current is AssistantStatus.Thinking ||
            current is AssistantStatus.Speaking
        ) {
            return
        }
        _status.value = newStatus
    }

    fun startVoiceCapture(trigger: String) {
        activeTurnJob?.cancel()
        speechOutput.stop()
        onPauseWakeWord?.invoke()
        _status.value = AssistantStatus.SttListening()
        scope.launch {
            repository.log(LogCategory.STT, "Starting SpeechRecognizer (hi-IN)", "trigger=$trigger")
        }
        speechInput.startListening()
    }

    fun stopSpeakingOrListening() {
        activeTurnJob?.cancel()
        speechInput.stop()
        speechOutput.stop()
        restoreIdleOrWake()
    }

    fun submitTypedText(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        onPauseWakeWord?.invoke()
        handleUserText(clean, trigger = "TEXT")
    }

    fun dismissScreenModeState() {
        _screenModeState.value = ScreenModeState()
    }

    /**
     * Triggered ONLY on explicit user tap (floating Maxi pill single tap or "Screen Dekho" button).
     * Never logs or stores visible screen text, comments, or generated replies in Room or Logs.
     */
    fun triggerScreenUnderstanding() {
        activeTurnJob?.cancel()
        speechInput.stop()
        speechOutput.stop()
        onPauseWakeWord?.invoke()

        activeTurnJob = scope.launch {
            val service = MaxiAccessibilityService.instance
            if (service == null) {
                val msg = "Pehle Settings me Accessibility permission ON karo."
                repository.log(
                    LogCategory.SYSTEM,
                    "Screen capture failed",
                    "pkg=unknown | nodes=0 | status=accessibility_off"
                )
                _screenModeState.value = _screenModeState.value.copy(
                    isProcessing = false,
                    statusNote = msg
                )
                speakNotice(msg)
                restoreIdleOrWake()
                return@launch
            }

            _status.value = AssistantStatus.Thinking
            _screenModeState.value = _screenModeState.value.copy(
                isProcessing = true,
                statusNote = "Screen dekh rahi hu...",
                candidateComments = emptyList()
            )

            val captureResult = withContext(Dispatchers.IO) {
                service.captureVisibleScreen()
            }

            when (captureResult) {
                is ScreenCaptureResult.Blocked -> {
                    repository.log(
                        LogCategory.SYSTEM,
                        "Screen capture blocked (private app)",
                        "pkg=${captureResult.packageName} | nodes=0 | status=blocked"
                    )
                    val msg = "Ye screen private hai, main ise nahi padh sakti."
                    _screenModeState.value = ScreenModeState(statusNote = msg)
                    speakNotice(msg)
                    restoreIdleOrWake()
                }

                is ScreenCaptureResult.Failure -> {
                    repository.log(
                        LogCategory.ERROR,
                        "Screen capture failed",
                        "pkg=${captureResult.packageName.ifBlank { "unknown" }} | nodes=0 | status=failure"
                    )
                    val msg = "Screen padhne me dikkat aayi. Ek baar phir try karo."
                    _screenModeState.value = ScreenModeState(statusNote = msg)
                    speakNotice(msg)
                    restoreIdleOrWake()
                }

                is ScreenCaptureResult.Success -> {
                    val snapshot = captureResult.snapshot
                    repository.log(
                        LogCategory.SYSTEM,
                        "Screen captured",
                        "pkg=${snapshot.packageName} | nodes=${snapshot.totalNodeCount} | status=success"
                    )
                    if (snapshot.packageName == MaxiAccessibilityService.YOUTUBE_PACKAGE) {
                        handleYoutubeScreen(snapshot)
                    } else {
                        handleDekhoMode(snapshot)
                    }
                }
            }
        }
    }

    /**
     * Generates a fresh debate reply for the same YouTube parent comment stored in memory
     * and replaces the reply box text (or copies to clipboard on ACTION_SET_TEXT failure).
     */
    fun regenerateYoutubeReply() {
        val current = _screenModeState.value
        val parent = current.lastYoutubeParentComment
        if (parent.isNullOrBlank()) {
            activeTurnJob?.cancel()
            activeTurnJob = scope.launch {
                val msg = "Pehle YouTube comment pe reply khol kar Maxi tap karo."
                _screenModeState.value = current.copy(isProcessing = false, statusNote = msg)
                speakNotice(msg)
                restoreIdleOrWake()
            }
            return
        }

        activeTurnJob?.cancel()
        speechInput.stop()
        speechOutput.stop()
        onPauseWakeWord?.invoke()

        activeTurnJob = scope.launch {
            generateAndApplyYoutubeReply(
                parentComment = parent,
                previousReply = current.lastYoutubeReply
            )
        }
    }

    private suspend fun handleYoutubeScreen(snapshot: ScreenSnapshot) {
        val replyBox = findYoutubeReplyBox(snapshot.nodes)
        if (replyBox == null) {
            repository.log(
                LogCategory.SYSTEM,
                "YouTube mode stopped",
                "pkg=${snapshot.packageName} | nodes=${snapshot.totalNodeCount} | status=no_reply_box"
            )
            val msg = "Pehle comment pe reply dabao, phir mujhe tap karo"
            _screenModeState.value = ScreenModeState(statusNote = msg)
            speakNotice(msg)
            restoreIdleOrWake()
            return
        }

        val candidates = rankYoutubeParentCandidates(snapshot.nodes, replyBox)
        if (candidates.isEmpty()) {
            repository.log(
                LogCategory.SYSTEM,
                "YouTube parent comment missing",
                "pkg=${snapshot.packageName} | nodes=${snapshot.totalNodeCount} | status=no_parent_comment"
            )
            val msg = "Reply box ke upar comment text nahi mila. Comment scroll karke phir tap karo."
            _screenModeState.value = ScreenModeState(statusNote = msg)
            speakNotice(msg)
            restoreIdleOrWake()
            return
        }

        val isConfident = if (candidates.size == 1) {
            true
        } else {
            val top = candidates[0]
            val second = candidates[1]
            top.distanceAbove <= 500 && (top.score - second.score) >= 22
        }

        if (!isConfident) {
            val topThree = candidates.take(3).map { it.text }
            repository.log(
                LogCategory.SYSTEM,
                "YouTube parent comment ambiguous",
                "pkg=${snapshot.packageName} | nodes=${snapshot.totalNodeCount} | status=ambiguous_candidates"
            )
            _screenModeState.value = ScreenModeState(
                isProcessing = false,
                statusNote = "Top 3 candidate comments mile. Sahi comment pe reply dabao aur phir Maxi tap karo.",
                candidateComments = topThree
            )
            val spokenList = topThree.mapIndexed { idx, txt ->
                "Option ${idx + 1}: ${txt.take(65)}"
            }.joinToString(". ")
            speakNotice("Confirm nahi ho paya kaunsa comment hai. $spokenList. Sahi comment pe reply dabao aur phir mujhe tap karo.")
            restoreIdleOrWake()
            return
        }

        generateAndApplyYoutubeReply(
            parentComment = candidates.first().text,
            previousReply = null
        )
    }

    private suspend fun generateAndApplyYoutubeReply(
        parentComment: String,
        previousReply: String?
    ) {
        _status.value = AssistantStatus.Thinking
        _screenModeState.value = _screenModeState.value.copy(
            isProcessing = true,
            statusNote = if (previousReply == null) "Comment samajh rahi hu..." else "Dusra reply bana rahi hu...",
            candidateComments = emptyList(),
            clipboardFallbackUsed = false
        )

        val config = prefs.getCurrentConfig()
        val result = geminiClient.analyzeYoutubeComment(
            config = config,
            parentComment = parentComment,
            previousReply = previousReply
        )

        result.fold(
            onSuccess = { analysis ->
                repository.log(
                    LogCategory.AI,
                    "YouTube reply generated",
                    "pkg=${MaxiAccessibilityService.YOUTUBE_PACKAGE} | status=success"
                )
                _screenModeState.value = ScreenModeState(
                    isProcessing = false,
                    statusNote = "Reply ready — Send aap khud dabana.",
                    lastYoutubeParentComment = parentComment,
                    lastYoutubeMeaning = analysis.meaningHinglish,
                    lastYoutubeEmotion = analysis.emotion,
                    lastYoutubeReply = analysis.reply,
                    lastYoutubeReplyLanguage = analysis.replyLanguage
                )

                // First speak Hinglish meaning of the parent comment
                speakNotice(analysis.meaningHinglish)

                // Then insert reply via ACTION_SET_TEXT (never clicks Send/Post)
                val inserted = withContext(Dispatchers.Main) {
                    MaxiAccessibilityService.instance?.fillReplyBoxText(
                        reply = analysis.reply,
                        expectedPackage = MaxiAccessibilityService.YOUTUBE_PACKAGE
                    ) == true
                }

                if (inserted) {
                    repository.log(
                        LogCategory.SYSTEM,
                        "YouTube reply box filled",
                        "pkg=${MaxiAccessibilityService.YOUTUBE_PACKAGE} | status=set_text_ok"
                    )
                    _screenModeState.value = _screenModeState.value.copy(
                        statusNote = "Reply box me bhar diya hai. Send aap khud dabao.",
                        clipboardFallbackUsed = false
                    )
                } else {
                    copyToClipboard(analysis.reply)
                    repository.log(
                        LogCategory.SYSTEM,
                        "YouTube reply fill fallback",
                        "pkg=${MaxiAccessibilityService.YOUTUBE_PACKAGE} | status=clipboard_fallback"
                    )
                    _screenModeState.value = _screenModeState.value.copy(
                        statusNote = "Auto-fill fail hua — reply clipboard pe copy ho gaya hai.",
                        clipboardFallbackUsed = true
                    )
                    speakNotice("Reply box auto-fill nahi hua, reply clipboard pe copy kar diya hai. Manually paste kar lo.")
                }
                restoreIdleOrWake()
            },
            onFailure = { err ->
                val reason = err.message ?: "Gemini YouTube reply error"
                repository.log(
                    LogCategory.ERROR,
                    "YouTube reply failed",
                    "pkg=${MaxiAccessibilityService.YOUTUBE_PACKAGE} | status=failure"
                )
                _screenModeState.value = _screenModeState.value.copy(
                    isProcessing = false,
                    statusNote = reason
                )
                speakNotice(reason)
                _status.value = AssistantStatus.Error(reason)
                restoreIdleOrWake()
            }
        )
    }

    private suspend fun handleDekhoMode(snapshot: ScreenSnapshot) {
        if (snapshot.combinedText.isBlank()) {
            repository.log(
                LogCategory.SYSTEM,
                "Dekho Mode empty screen",
                "pkg=${snapshot.packageName} | nodes=${snapshot.totalNodeCount} | status=empty"
            )
            val msg = "Is screen pe readable text nahi mila."
            _screenModeState.value = ScreenModeState(statusNote = msg)
            speakNotice(msg)
            restoreIdleOrWake()
            return
        }

        val config = prefs.getCurrentConfig()
        val summaryResult = geminiClient.summarizeScreen(
            config = config,
            packageName = snapshot.packageName,
            visibleText = snapshot.combinedText
        )

        summaryResult.fold(
            onSuccess = { summary ->
                repository.log(
                    LogCategory.AI,
                    "Dekho Mode summary ready",
                    "pkg=${snapshot.packageName} | nodes=${snapshot.totalNodeCount} | status=success"
                )
                _screenModeState.value = ScreenModeState(
                    isProcessing = false,
                    statusNote = "Screen summary bol di (save nahi hui)."
                )
                speakNotice(summary)
                restoreIdleOrWake()
            },
            onFailure = { err ->
                val reason = err.message ?: "Screen summary error"
                repository.log(
                    LogCategory.ERROR,
                    "Dekho Mode failed",
                    "pkg=${snapshot.packageName} | nodes=${snapshot.totalNodeCount} | status=failure"
                )
                _screenModeState.value = ScreenModeState(statusNote = reason)
                speakNotice(reason)
                _status.value = AssistantStatus.Error(reason)
                restoreIdleOrWake()
            }
        )
    }

    private suspend fun speakNotice(text: String) {
        val config = prefs.getCurrentConfig()
        speechOutput.speak(
            text = text,
            config = config,
            onStarted = { source ->
                _status.value = AssistantStatus.Speaking(source)
            }
        )
    }

    private fun copyToClipboard(text: String) {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("Maxi Reply", text))
        } catch (_: Exception) {
        }
    }

    private fun findYoutubeReplyBox(nodes: List<ScreenTextNode>): ScreenTextNode? {
        val editableNodes = nodes.filter { node ->
            if (!node.isEditable) return@filter false
            val id = node.viewId.lowercase()
            val hint = node.hintText.lowercase()
            val text = node.text.lowercase()
            val isSearchBar = id.contains("search") ||
                hint.contains("search youtube") ||
                text == "search youtube"
            !isSearchBar
        }
        if (editableNodes.isEmpty()) return null
        return editableNodes.firstOrNull { it.isFocused }
            ?: editableNodes.firstOrNull {
                val h = it.hintText.lowercase()
                val t = it.text.lowercase()
                h.contains("reply") || t.contains("reply") || h.contains("comment") || t.contains("comment")
            }
            ?: editableNodes.first()
    }

    private data class RankedComment(
        val text: String,
        val distanceAbove: Int,
        val score: Int
    )

    private fun rankYoutubeParentCandidates(
        nodes: List<ScreenTextNode>,
        replyBox: ScreenTextNode
    ): List<RankedComment> {
        val replyTop = replyBox.bounds.top
        return nodes.asSequence()
            .filter { !it.isEditable }
            .filter { it.bounds.bottom <= replyTop + 30 }
            .map { it to it.text.trim() }
            .filter { (_, text) -> isLikelyYoutubeComment(text) }
            .map { (node, text) ->
                val dist = (replyTop - node.bounds.bottom).coerceAtLeast(0)
                var score = 0
                // Closer above the reply box = strongly favored
                score += (1200 - dist.coerceAtMost(1200)) / 18
                // Prefer sentence-like comment lengths over short labels
                score += when {
                    text.length in 25..360 -> 28
                    text.length in 12..24 -> 14
                    text.length > 360 -> 18
                    else -> 0
                }
                if (text.contains(' ')) score += 12
                if (text.contains('?') || text.contains('!') || text.contains('.')) score += 6
                if (text.startsWith("@") && text.length < 28) score -= 25
                RankedComment(text = text, distanceAbove = dist, score = score)
            }
            .sortedWith(compareByDescending<RankedComment> { it.score }.thenBy { it.distanceAbove })
            .distinctBy { it.text.lowercase() }
            .toList()
    }

    private fun isLikelyYoutubeComment(raw: String): Boolean {
        val clean = raw.trim()
        if (clean.length < 8) return false
        val lower = clean.lowercase()
        if (lower in YOUTUBE_UI_NOISE) return false
        if (HANDLE_ONLY_REGEX.matches(clean)) return false
        if (COUNT_ONLY_REGEX.matches(clean)) return false
        if (RELATIVE_TIME_REGEX.matches(lower)) return false
        if (lower.startsWith("add a reply") || lower.startsWith("add a comment")) return false
        if (lower.startsWith("view ") && lower.contains("repl")) return false
        if (lower.startsWith("replying to @") && clean.length < 40) return false
        return true
    }

    private fun isRegenerateCommand(text: String): Boolean {
        val lower = text.trim().lowercase()
        return lower.contains("dusra bana") ||
            lower.contains("doosra bana") ||
            lower.contains("dusra reply") ||
            lower.contains("doosra reply") ||
            lower.contains("naya reply") ||
            lower.contains("aur koi reply") ||
            lower.contains("regenerate")
    }

    private fun handleUserText(text: String, trigger: String) {
        if (isRegenerateCommand(text) && !_screenModeState.value.lastYoutubeParentComment.isNullOrBlank()) {
            regenerateYoutubeReply()
            return
        }

        // Common app-open command handler for BOTH typed chat and voice transcript (checked BEFORE Gemini)
        val appQuery = AppLauncher.extractAppQuery(text)
        if (appQuery != null) {
            activeTurnJob?.cancel()
            activeTurnJob = scope.launch {
                repository.addMessage(ChatSender.USER, text)
                val launchResult = AppLauncher.openApp(context, appQuery)
                repository.log(
                    LogCategory.SYSTEM,
                    "App open command",
                    "trigger=$trigger | query=$appQuery | pkg=${launchResult.packageName ?: "none"} | launched=${launchResult.launched}"
                )
                // Show short Hinglish reply directly without any internal JSON in chat UI
                repository.addMessage(ChatSender.MAXI, launchResult.replyText, TtsSource.NONE, null)
                speakNotice(launchResult.replyText)
                restoreIdleOrWake()
            }
            return
        }

        activeTurnJob?.cancel()
        activeTurnJob = scope.launch {
            repository.addMessage(ChatSender.USER, text)
            _status.value = AssistantStatus.Thinking

            // 1. Check deterministic local rule parser first
            val localMatch = LocalRuleParser.parse(text)
            val result = if (localMatch != null) {
                repository.log(
                    LogCategory.PARSER,
                    "Local rule matched",
                    "action=${localMatch.intent?.action} | trigger=$trigger"
                )
                Result.success(localMatch)
            } else {
                // 2. Fallback to Gemini Flash-Lite strict JSON intent
                val config = prefs.getCurrentConfig()
                val history = repository.getRecentMessages(8)
                repository.log(
                    LogCategory.AI,
                    "Calling Gemini (${config.geminiModel})",
                    "input=$text"
                )
                geminiClient.chat(config, text, history)
            }

            result.fold(
                onSuccess = { brain ->
                    val intentInfo = brain.rawIntentJson
                    if (brain.source == "GEMINI" && brain.intent != null) {
                        repository.log(
                            LogCategory.PARSER,
                            "Gemini JSON intent parsed",
                            brain.rawIntentJson ?: brain.intent.action
                        )
                    }
                    if (brain.intent?.action == "stop_speaking") {
                        repository.addMessage(ChatSender.MAXI, brain.reply, TtsSource.NONE, intentInfo)
                        speechOutput.stop()
                        restoreIdleOrWake()
                        return@launch
                    }

                    val config = prefs.getCurrentConfig()
                    val usedSource = speechOutput.speak(
                        text = brain.reply,
                        config = config,
                        onStarted = { source ->
                            _status.value = AssistantStatus.Speaking(source)
                        }
                    )
                    repository.addMessage(ChatSender.MAXI, brain.reply, usedSource, intentInfo)
                    restoreIdleOrWake()
                },
                onFailure = { err ->
                    val msg = err.message ?: "Gemini response failed"
                    repository.log(LogCategory.ERROR, "Assistant brain error", msg)
                    repository.addMessage(
                        ChatSender.MAXI,
                        msg,
                        TtsSource.NONE,
                        null
                    )
                    _status.value = AssistantStatus.Error(msg)
                    restoreIdleOrWake()
                }
            )
        }
    }

    private fun restoreIdleOrWake() {
        val wakeOn = isWakeWordActive?.invoke() == true
        if (wakeOn) {
            _status.value = AssistantStatus.WakeListening
            onResumeWakeWord?.invoke()
        } else if (prefs.getCurrentConfig().wakeWordEnabled) {
            _status.value = AssistantStatus.ModelMissing
        } else {
            _status.value = AssistantStatus.Idle
        }
    }

    fun release() {
        activeTurnJob?.cancel()
        speechInput.release()
        speechOutput.shutdown()
    }

    companion object {
        private val HANDLE_ONLY_REGEX = Regex("^@[a-zA-Z0-9._-]+$")
        private val COUNT_ONLY_REGEX = Regex("^[0-9.,]+\\s*[kKmMbB]?(\\s+(likes?|views?|replies?|comments?))?$")
        private val RELATIVE_TIME_REGEX = Regex("^\\d+\\s*(s|sec|secs|second|seconds|m|min|mins|minute|minutes|h|hr|hrs|hour|hours|d|day|days|w|wk|week|weeks|mo|month|months|y|yr|year|years)\\s+ago(\\s*\\(edited\\))?$")

        private val YOUTUBE_UI_NOISE = setOf(
            "reply", "replies", "comments", "comment", "add a reply", "add a comment",
            "like", "dislike", "share", "cancel", "send", "post", "sort by", "top", "newest",
            "timed", "view replies", "hide replies", "show more", "read more", "subscribe",
            "subscribed", "save", "remix", "download", "thanks", "clip", "more", "close",
            "back", "just now", "edited", "pinned", "search youtube", "home", "shorts",
            "subscriptions", "you", "library", "navigate up", "emoji", "gif"
        )
    }
}
