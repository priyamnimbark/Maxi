package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.example.brain.AppLauncher
import com.example.brain.ExpressionStyleEngine
import com.example.brain.ExpressionStyleState
import com.example.brain.GeminiClient
import com.example.brain.LocalRuleParser
import com.example.brain.MaxiExpression
import com.example.brain.MaxiStyle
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
import kotlinx.coroutines.delay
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

    // Live expression + talking style state shared by Home mascot and floating overlay mascot
    private val _expressionState = MutableStateFlow(buildInitialExpressionState())
    val expressionState: StateFlow<ExpressionStyleState> = _expressionState.asStateFlow()

    private fun buildInitialExpressionState(): ExpressionStyleState {
        val configured = MaxiStyle.fromString(prefs.getCurrentConfig().maxiStyle)
        val effective = if (configured == MaxiStyle.AUTO) MaxiStyle.FRIENDLY else configured
        val expr = if (configured == MaxiStyle.AUTO) MaxiExpression.NEUTRAL else ExpressionStyleEngine.defaultExpressionForStyle(configured)
        val (_, isFallback) = ExpressionStyleEngine.resolveDrawableRes(context, expr)
        return ExpressionStyleState(
            expression = expr,
            activeStyle = effective,
            manualOverrideStyle = null,
            isFallbackDrawable = isFallback
        )
    }

    fun syncStyleFromSettings(styleName: String) {
        val configured = MaxiStyle.fromString(styleName)
        val effective = if (configured == MaxiStyle.AUTO) MaxiStyle.FRIENDLY else configured
        val expr = if (configured == MaxiStyle.AUTO) MaxiExpression.NEUTRAL else ExpressionStyleEngine.defaultExpressionForStyle(configured)
        val (_, isFallback) = ExpressionStyleEngine.resolveDrawableRes(context, expr)
        _expressionState.value = ExpressionStyleState(
            expression = expr,
            activeStyle = effective,
            manualOverrideStyle = null,
            isFallbackDrawable = isFallback
        )
    }

    private var neutralResetJob: Job? = null

    private fun scheduleNeutralReset() {
        neutralResetJob?.cancel()
        neutralResetJob = scope.launch {
            delay(4000L)
            val currentStatus = _status.value
            val currentExpr = _expressionState.value
            val isActive = currentStatus is AssistantStatus.Thinking ||
                currentStatus is AssistantStatus.Speaking
            if (!isActive &&
                currentExpr.expression != MaxiExpression.NEUTRAL &&
                currentExpr.expression != MaxiExpression.THINKING
            ) {
                val (_, isFallback) = ExpressionStyleEngine.resolveDrawableRes(
                    context,
                    MaxiExpression.NEUTRAL
                )
                _expressionState.value = currentExpr.copy(
                    expression = MaxiExpression.NEUTRAL,
                    isFallbackDrawable = isFallback
                )
            }
        }
    }

    private fun updateExpression(
        style: MaxiStyle,
        expression: MaxiExpression,
        manualOverride: MaxiStyle? = _expressionState.value.manualOverrideStyle
    ) {
        val (_, isFallback) = ExpressionStyleEngine.resolveDrawableRes(context, expression)
        val normalizedStyle = if (style == MaxiStyle.AUTO) MaxiStyle.FRIENDLY else style
        _expressionState.value = ExpressionStyleState(
            expression = expression,
            activeStyle = normalizedStyle,
            manualOverrideStyle = manualOverride,
            isFallbackDrawable = isFallback
        )
        if (expression == MaxiExpression.NEUTRAL || expression == MaxiExpression.THINKING) {
            neutralResetJob?.cancel()
        } else {
            scheduleNeutralReset()
        }
    }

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
                restoreIdleOrWake(preserveError = true)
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

                // Insert reply immediately while the reply box still has focus (never clicks Send/Post)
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
                    // Speak Hinglish meaning of the parent comment
                    speakNotice(analysis.meaningHinglish)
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
                    speakNotice(analysis.meaningHinglish)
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
                restoreIdleOrWake(preserveError = true)
            }
        )
    }

    private suspend fun handleDekhoMode(snapshot: ScreenSnapshot) {
        val config = prefs.getCurrentConfig()
        val trimmedText = snapshot.combinedText.trim()
        val meaningfulWordCount = if (trimmedText.isEmpty()) {
            0
        } else {
            trimmedText.split(WHITESPACE_SPLIT_REGEX).count { it.length >= 2 }
        }
        val textIsTooSparse = trimmedText.isEmpty() ||
            trimmedText.length < 60 ||
            meaningfulWordCount < 10

        // Try fast text-only summary first when there is meaningful visible text
        if (!textIsTooSparse) {
            val summaryResult = geminiClient.summarizeScreen(
                config = config,
                packageName = snapshot.packageName,
                visibleText = trimmedText
            )
            val summary = summaryResult.getOrNull()
            if (!summary.isNullOrBlank()) {
                repository.log(
                    LogCategory.AI,
                    "Dekho Mode summary ready",
                    "pkg=${snapshot.packageName} | nodes=${snapshot.totalNodeCount} | status=text_success"
                )
                _screenModeState.value = ScreenModeState(
                    isProcessing = false,
                    statusNote = "Screen summary bol di (save nahi hui)."
                )
                speakNotice(summary)
                restoreIdleOrWake()
                return
            }
            val textErr = summaryResult.exceptionOrNull()?.message ?: "Screen summary error"
            repository.log(
                LogCategory.ERROR,
                "Dekho Mode text summary failed",
                "pkg=${snapshot.packageName} | nodes=${snapshot.totalNodeCount} | status=text_failure"
            )
            _screenModeState.value = ScreenModeState(statusNote = textErr)
            speakNotice(textErr)
            _status.value = AssistantStatus.Error(textErr)
            restoreIdleOrWake(preserveError = true)
            return
        }

        // Accessibility text is too sparse/meaningless: fall back to on-demand screenshot + Gemini vision
        repository.log(
            LogCategory.SYSTEM,
            "Dekho Mode screenshot fallback",
            "pkg=${snapshot.packageName} | nodes=${snapshot.totalNodeCount} | textLen=${trimmedText.length}"
        )
        _screenModeState.value = _screenModeState.value.copy(
            isProcessing = true,
            statusNote = "Text kam mila — screenshot se dekh rahi hu..."
        )

        val shotResult = MaxiAccessibilityService.instance?.takeScreenshotBytes()
            ?: Result.failure(IllegalStateException("Accessibility service unavailable"))

        val shotBytes = shotResult.getOrNull()
        if (shotBytes == null) {
            val shotErr = shotResult.exceptionOrNull()?.message ?: "Screenshot failed"
            repository.log(
                LogCategory.ERROR,
                "Dekho Mode screenshot failed",
                "pkg=${snapshot.packageName} | nodes=${snapshot.totalNodeCount} | status=screenshot_failure"
            )
            val msg = if (shotErr.contains("private", ignoreCase = true)) {
                "Ye screen private hai, main ise nahi padh sakti."
            } else {
                "Is screen se text ya screenshot nahi mil paya, isliye main andaza nahi laga sakti."
            }
            _screenModeState.value = ScreenModeState(statusNote = msg)
            speakNotice(msg)
            restoreIdleOrWake()
            return
        }

        val visionResult = geminiClient.summarizeScreenWithImage(
            config = config,
            packageName = snapshot.packageName,
            imageBytes = shotBytes,
            hintText = trimmedText.take(400)
        )
        visionResult.fold(
            onSuccess = { summary ->
                repository.log(
                    LogCategory.AI,
                    "Dekho Mode vision summary ready",
                    "pkg=${snapshot.packageName} | nodes=${snapshot.totalNodeCount} | status=vision_success"
                )
                _screenModeState.value = ScreenModeState(
                    isProcessing = false,
                    statusNote = "Screen vision summary bol di (save nahi hui)."
                )
                speakNotice(summary)
                restoreIdleOrWake()
            },
            onFailure = { err ->
                val reason = err.message ?: "Gemini vision error"
                repository.log(
                    LogCategory.ERROR,
                    "Dekho Mode vision failed",
                    "pkg=${snapshot.packageName} | nodes=${snapshot.totalNodeCount} | status=vision_failure"
                )
                val msg = if (reason.contains("API key", ignoreCase = true)) {
                    reason
                } else {
                    "Is screen se text ya screenshot nahi mil paya, isliye main andaza nahi laga sakti."
                }
                _screenModeState.value = ScreenModeState(statusNote = msg)
                speakNotice(msg)
                _status.value = AssistantStatus.Error(msg)
                restoreIdleOrWake(preserveError = true)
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
                if (launchResult.launched) {
                    updateExpression(_expressionState.value.activeStyle, MaxiExpression.HAPPY)
                    repository.log(
                        LogCategory.SYSTEM,
                        "AppLauncher matched app name: ${launchResult.displayName}",
                        "trigger=$trigger | query=$appQuery | pkg=${launchResult.packageName ?: "unknown"}"
                    )
                } else {
                    updateExpression(MaxiStyle.POLITE, MaxiExpression.CONFUSED)
                    repository.log(
                        LogCategory.SYSTEM,
                        "AppLauncher no match",
                        "trigger=$trigger | query=$appQuery | reason=not_installed_or_launch_failed"
                    )
                }
                // Show short Hinglish reply directly without any internal JSON in chat UI
                repository.addMessage(ChatSender.MAXI, launchResult.replyText, TtsSource.NONE, null)
                speakNotice(launchResult.replyText)
                restoreIdleOrWake()
            }
            return
        }

        // Manual talking style override command (persists for the current conversation)
        val manualOverride = ExpressionStyleEngine.detectManualOverride(text)
        if (manualOverride != null) {
            activeTurnJob?.cancel()
            activeTurnJob = scope.launch {
                repository.addMessage(ChatSender.USER, text)
                val newSessionOverride = if (manualOverride.style == MaxiStyle.AUTO) null else manualOverride.style
                val effectiveAfter = if (manualOverride.style == MaxiStyle.AUTO) {
                    val cfgStyle = MaxiStyle.fromString(prefs.getCurrentConfig().maxiStyle)
                    if (cfgStyle == MaxiStyle.AUTO) MaxiStyle.FRIENDLY else cfgStyle
                } else {
                    manualOverride.style
                }
                updateExpression(
                    style = effectiveAfter,
                    expression = manualOverride.expression,
                    manualOverride = newSessionOverride
                )
                repository.log(
                    LogCategory.SYSTEM,
                    "Style override applied",
                    "style=${manualOverride.style.name} | emotion=${manualOverride.expression.name}"
                )
                val config = prefs.getCurrentConfig()
                val usedSource = speechOutput.speak(
                    text = manualOverride.replyHinglish,
                    config = config,
                    onStarted = { source -> _status.value = AssistantStatus.Speaking(source) },
                    speechRate = ExpressionStyleEngine.ttsRateForStyle(effectiveAfter, manualOverride.expression),
                    pitch = ExpressionStyleEngine.ttsPitchForStyle(effectiveAfter, manualOverride.expression)
                )
                repository.addMessage(ChatSender.MAXI, manualOverride.replyHinglish, usedSource, null)
                restoreIdleOrWake()
            }
            return
        }

        activeTurnJob?.cancel()
        activeTurnJob = scope.launch {
            repository.addMessage(ChatSender.USER, text)
            repository.log(
                LogCategory.SYSTEM,
                "AppLauncher no match",
                "trigger=$trigger | reason=not_open_command"
            )
            _status.value = AssistantStatus.Thinking

            val config = prefs.getCurrentConfig()
            val configuredStyle = MaxiStyle.fromString(config.maxiStyle)
            val sessionOverride = _expressionState.value.manualOverrideStyle
            val (resolvedStyle, suggestedExpression) = ExpressionStyleEngine.resolveEffectiveStyle(
                configuredStyle = configuredStyle,
                sessionOverride = sessionOverride,
                userInput = text
            )

            // Show THINKING expression while generating a reply
            updateExpression(resolvedStyle, MaxiExpression.THINKING, sessionOverride)

            // 1. Check deterministic local rule parser first
            val localMatch = LocalRuleParser.parse(text)
            val result = if (localMatch != null) {
                repository.log(
                    LogCategory.PARSER,
                    "Local rule matched",
                    "action=${localMatch.intent?.action} | trigger=$trigger"
                )
                Result.success(
                    localMatch.copy(
                        style = resolvedStyle.name,
                        emotion = suggestedExpression.name
                    )
                )
            } else {
                // 2. Fallback to Gemini Flash-Lite strict JSON (with separate style + emotion fields)
                val history = repository.getRecentMessages(8)
                repository.log(
                    LogCategory.AI,
                    "Calling Gemini (${config.geminiModel})",
                    "style=${resolvedStyle.name} | input=$text"
                )
                geminiClient.chat(
                    config = config,
                    userText = text,
                    history = history,
                    styleHint = resolvedStyle,
                    suggestedExpression = suggestedExpression
                )
            }

            result.fold(
                onSuccess = { brain ->
                    val forcedStyle = when {
                        sessionOverride != null && sessionOverride != MaxiStyle.AUTO -> sessionOverride
                        configuredStyle != MaxiStyle.AUTO -> configuredStyle
                        else -> null
                    }
                    val finalStyle = forcedStyle
                        ?: MaxiStyle.fromString(brain.style).takeIf { it != MaxiStyle.AUTO }
                        ?: resolvedStyle
                    val finalEmotion = MaxiExpression.fromString(brain.emotion) ?: suggestedExpression

                    updateExpression(finalStyle, finalEmotion, sessionOverride)

                    val cleanReply = ExpressionStyleEngine.sanitizeVisibleReply(brain.reply)
                        .ifBlank { brain.reply }

                    if (brain.source == "GEMINI" && (brain.style != null || brain.emotion != null)) {
                        repository.log(
                            LogCategory.PARSER,
                            "Expression & style parsed",
                            "style=${finalStyle.name} | emotion=${finalEmotion.name}"
                        )
                    }
                    if (brain.source == "GEMINI" && brain.intent != null) {
                        repository.log(
                            LogCategory.PARSER,
                            "Gemini JSON intent parsed",
                            brain.rawIntentJson ?: brain.intent.action
                        )
                    }
                    if (brain.intent?.action == "stop_speaking") {
                        repository.addMessage(ChatSender.MAXI, cleanReply, TtsSource.NONE, null)
                        speechOutput.stop()
                        restoreIdleOrWake()
                        return@launch
                    }

                    val usedSource = speechOutput.speak(
                        text = cleanReply,
                        config = config,
                        onStarted = { source ->
                            _status.value = AssistantStatus.Speaking(source)
                        },
                        speechRate = ExpressionStyleEngine.ttsRateForStyle(finalStyle, finalEmotion),
                        pitch = ExpressionStyleEngine.ttsPitchForStyle(finalStyle, finalEmotion)
                    )
                    // Never show internal JSON, style tag, or emotion tag in chat UI
                    repository.addMessage(ChatSender.MAXI, cleanReply, usedSource, null)
                    restoreIdleOrWake()
                },
                onFailure = { err ->
                    val msg = err.message ?: "Gemini response failed"
                    updateExpression(MaxiStyle.SERIOUS, MaxiExpression.SERIOUS, sessionOverride)
                    repository.log(LogCategory.ERROR, "Assistant brain error", msg)
                    repository.addMessage(
                        ChatSender.MAXI,
                        msg,
                        TtsSource.NONE,
                        null
                    )
                    _status.value = AssistantStatus.Error(msg)
                    restoreIdleOrWake(preserveError = true)
                }
            )
        }
    }

    private fun restoreIdleOrWake(preserveError: Boolean = false) {
        val wakeOn = isWakeWordActive?.invoke() == true
        if (wakeOn) {
            onResumeWakeWord?.invoke()
            if (!preserveError) {
                _status.value = AssistantStatus.WakeListening
            }
        } else if (!preserveError) {
            val wakeConfigured = prefs.getCurrentConfig().wakeWordEnabled
            val modelReady = (context.applicationContext as? MaxiApplication)
                ?.kwsModelManager?.modelInfo?.value?.isReady == true
            _status.value = if (wakeConfigured && !modelReady) {
                AssistantStatus.ModelMissing
            } else {
                AssistantStatus.Idle
            }
        }

        val currentExpr = _expressionState.value.expression
        if (currentExpr == MaxiExpression.THINKING) {
            updateExpression(_expressionState.value.activeStyle, MaxiExpression.NEUTRAL)
        } else if (currentExpr != MaxiExpression.NEUTRAL) {
            scheduleNeutralReset()
        }
    }

    fun release() {
        activeTurnJob?.cancel()
        neutralResetJob?.cancel()
        speechInput.release()
        speechOutput.shutdown()
    }

    companion object {
        private val WHITESPACE_SPLIT_REGEX = Regex("\\s+")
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
