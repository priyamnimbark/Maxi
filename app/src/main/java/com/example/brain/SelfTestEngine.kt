package com.example.brain

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.core.content.ContextCompat
import com.example.MaxiApplication
import com.example.R
import com.example.data.LogCategory
import com.example.service.MaxiAccessibilityService
import com.example.service.MaxiAssistantService
import com.example.ui.components.MaxiNavTab
import com.example.voice.SherpaWakeWordEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

enum class SelfTestStatus(val label: String) {
    PASS("PASS"),
    FAIL("FAIL"),
    MANUAL_CHECK("MANUAL CHECK"),
    NOT_TESTED("NOT TESTED")
}

enum class SelfTestFixAction {
    NONE,
    OPEN_SETTINGS_KEYS,
    OPEN_SETTINGS_MODEL,
    OPEN_MIC_SETTINGS,
    OPEN_OVERLAY_SETTINGS,
    OPEN_ACCESSIBILITY_SETTINGS,
    RUN_GEMINI_TEST,
    RUN_SERVICE_TEST
}

data class SelfTestCheckItem(
    val id: String,
    val title: String,
    val status: SelfTestStatus,
    val reasonHinglish: String,
    val fixAction: SelfTestFixAction = SelfTestFixAction.NONE,
    val fixLabel: String? = null
)

data class ManualCheckItem(
    val key: String,
    val label: String,
    val checked: Boolean
)

/**
 * Real in-app health check / self-test engine for Maxi AI.
 * Strictly follows safety guarantees:
 * - Never exposes, logs, modifies, or deletes API keys.
 * - Never launches external apps (AppLauncher runs dry-run matching only).
 * - Never reads other apps or takes screenshots during self-test.
 * - Never auto-grants permissions or auto-sends messages/comments.
 * - Restores original internal toggle values (or safe OFF on failure).
 */
class SelfTestEngine(private val app: MaxiApplication) {

    private val context: Context get() = app.applicationContext
    private val checklistPrefs = context.getSharedPreferences(CHECKLIST_PREFS_NAME, Context.MODE_PRIVATE)

    fun initialChecks(): List<SelfTestCheckItem> = listOf(
        notTested("gemini_api_key", "1. Gemini API Key"),
        notTested("gemini_model", "2. Gemini Model Name"),
        SelfTestCheckItem(
            id = "gemini_network",
            title = "3. Gemini Network Test",
            status = SelfTestStatus.NOT_TESTED,
            reasonHinglish = "Alag button 'Gemini Test Karo' dabane par hi network call hoga.",
            fixAction = SelfTestFixAction.RUN_GEMINI_TEST,
            fixLabel = "Gemini Test Karo"
        ),
        notTested("mic_permission", "4. Microphone Permission"),
        notTested("stt_hi_in", "5. STT (hi-IN) Availability"),
        notTested("android_hindi_tts", "6. Android Hindi TTS"),
        notTested("wake_word_model", "7. Wake Word Model & Dry-Run Init"),
        notTested("overlay_permission", "8. Floating Overlay Permission"),
        SelfTestCheckItem(
            id = "floating_service_toggle",
            title = "9. Floating Service Start/Stop Test",
            status = SelfTestStatus.NOT_TESTED,
            reasonHinglish = "Sirf aapki confirmation ke baad start/stop test hoga aur purani state restore hogi.",
            fixAction = SelfTestFixAction.RUN_SERVICE_TEST,
            fixLabel = "Test Karo"
        ),
        notTested("accessibility_service", "10. Accessibility Service"),
        notTested("dekho_readiness", "11. Dekho Mode Readiness"),
        notTested("app_launcher_dry_run", "12. AppLauncher Dry-Run (12 Apps)"),
        notTested("internal_toggle_roundtrip", "13. Internal Toggle Save/Restore"),
        notTested("expression_drawables", "14. Expression Drawables (20 States)"),
        notTested("launcher_icon", "15. App Logo / Adaptive Icon"),
        notTested("bottom_nav_routes", "16. Bottom Nav Routes"),
        notTested("logs_screen_filters", "17. Logs Data & Filters"),
        notTested("secure_prefs_roundtrip", "18. SecurePreferences Round-Trip")
    )

    fun loadManualChecklist(): List<ManualCheckItem> {
        return MANUAL_ITEMS.map { (key, label) ->
            ManualCheckItem(
                key = key,
                label = label,
                checked = checklistPrefs.getBoolean(key, false)
            )
        }
    }

    fun saveManualCheck(key: String, checked: Boolean): List<ManualCheckItem> {
        checklistPrefs.edit().putBoolean(key, checked).apply()
        return loadManualChecklist()
    }

    /**
     * Runs all safe automatic checks. Keeps #3 (Gemini network) and #9 (Service start/stop)
     * untouched unless explicitly triggered by the user.
     */
    suspend fun runAllChecks(
        existingChecks: List<SelfTestCheckItem>
    ): List<SelfTestCheckItem> = withContext(Dispatchers.IO) {
        val prevGemini = existingChecks.firstOrNull { it.id == "gemini_network" }
            ?: SelfTestCheckItem(
                id = "gemini_network",
                title = "3. Gemini Network Test",
                status = SelfTestStatus.NOT_TESTED,
                reasonHinglish = "Alag button 'Gemini Test Karo' dabane par hi network call hoga.",
                fixAction = SelfTestFixAction.RUN_GEMINI_TEST,
                fixLabel = "Gemini Test Karo"
            )
        val prevService = existingChecks.firstOrNull { it.id == "floating_service_toggle" }
            ?: SelfTestCheckItem(
                id = "floating_service_toggle",
                title = "9. Floating Service Start/Stop Test",
                status = SelfTestStatus.NOT_TESTED,
                reasonHinglish = "Sirf aapki confirmation ke baad start/stop test hoga aur purani state restore hogi.",
                fixAction = SelfTestFixAction.RUN_SERVICE_TEST,
                fixLabel = "Test Karo"
            )

        listOf(
            checkGeminiApiKey(),
            checkGeminiModel(),
            prevGemini,
            checkMicPermission(),
            checkSttAvailability(),
            checkAndroidHindiTts(),
            checkWakeWordModelAndInit(),
            checkOverlayPermission(),
            prevService,
            checkAccessibilityService(),
            checkDekhoReadiness(),
            checkAppLauncherDryRun(),
            checkInternalToggleRoundTrip(),
            checkExpressionDrawables(),
            checkLauncherIcon(),
            checkBottomNavRoutes(),
            checkLogsDataAndFilters(),
            checkSecurePreferencesRoundTrip()
        )
    }

    /**
     * Separate explicit Gemini network check triggered ONLY by user tap.
     * Verifies short reply and checks that JSON/emotion/action tags never leak into visible text.
     */
    suspend fun runGeminiNetworkCheck(): SelfTestCheckItem = withContext(Dispatchers.IO) {
        val cfg = app.securePrefs.getCurrentConfig()
        if (cfg.geminiApiKey.isBlank()) {
            return@withContext SelfTestCheckItem(
                id = "gemini_network",
                title = "3. Gemini Network Test",
                status = SelfTestStatus.FAIL,
                reasonHinglish = "Gemini API key khali hai. Pehle Settings me key save karo.",
                fixAction = SelfTestFixAction.OPEN_SETTINGS_KEYS,
                fixLabel = "Fix"
            )
        }

        val result = app.geminiClient.testConnection(
            apiKey = cfg.geminiApiKey,
            model = cfg.geminiModel
        )
        result.fold(
            onSuccess = { reply ->
                val clean = reply.trim()
                val hasLeak = clean.contains("{") ||
                    clean.contains("}") ||
                    clean.contains("\"action\"", ignoreCase = true) ||
                    clean.contains("\"emotion\"", ignoreCase = true) ||
                    clean.contains("\"intent\"", ignoreCase = true) ||
                    TAG_LEAK_REGEX.containsMatchIn(clean)
                when {
                    clean.isEmpty() -> SelfTestCheckItem(
                        id = "gemini_network",
                        title = "3. Gemini Network Test",
                        status = SelfTestStatus.FAIL,
                        reasonHinglish = "Gemini ne khali jawab diya.",
                        fixAction = SelfTestFixAction.RUN_GEMINI_TEST,
                        fixLabel = "Retry"
                    )
                    hasLeak -> SelfTestCheckItem(
                        id = "gemini_network",
                        title = "3. Gemini Network Test",
                        status = SelfTestStatus.FAIL,
                        reasonHinglish = "Reply me raw JSON ya tag leak detect hua (${clean.length} chars).",
                        fixAction = SelfTestFixAction.RUN_GEMINI_TEST,
                        fixLabel = "Retry"
                    )
                    else -> SelfTestCheckItem(
                        id = "gemini_network",
                        title = "3. Gemini Network Test",
                        status = SelfTestStatus.PASS,
                        reasonHinglish = "Model '${cfg.geminiModel}' ne short clean reply diya (${clean.length} chars, zero JSON/tag leak).",
                        fixAction = SelfTestFixAction.RUN_GEMINI_TEST,
                        fixLabel = "Re-test"
                    )
                }
            },
            onFailure = { err ->
                val safeMsg = (err.message ?: err.javaClass.simpleName)
                    .replace(cfg.geminiApiKey, "[REDACTED]")
                    .take(120)
                SelfTestCheckItem(
                    id = "gemini_network",
                    title = "3. Gemini Network Test",
                    status = SelfTestStatus.FAIL,
                    reasonHinglish = "Network test fail hua: $safeMsg",
                    fixAction = SelfTestFixAction.RUN_GEMINI_TEST,
                    fixLabel = "Retry"
                )
            }
        )
    }

    /**
     * Confirmed internal floating service start/stop test.
     * Saves original overlayEnabled & wakeWordEnabled, tests start/stop, and restores exact original state.
     */
    suspend fun runServiceStartStopCheck(): SelfTestCheckItem = withContext(Dispatchers.IO) {
        val originalOverlay = app.securePrefs.getCurrentConfig().overlayEnabled
        val originalWake = app.securePrefs.getCurrentConfig().wakeWordEnabled
        val hasOverlayPerm = Settings.canDrawOverlays(context)
        val hasMicPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasOverlayPerm) {
            return@withContext SelfTestCheckItem(
                id = "floating_service_toggle",
                title = "9. Floating Service Start/Stop Test",
                status = SelfTestStatus.FAIL,
                reasonHinglish = "Overlay permission missing hai. Pehle Android settings se allow karo.",
                fixAction = SelfTestFixAction.OPEN_OVERLAY_SETTINGS,
                fixLabel = "Fix"
            )
        }

        var testError: String? = null
        try {
            // Test overlay toggle ON with wake word left safe OFF during probe
            app.securePrefs.setWakeWordEnabled(false)
            app.securePrefs.setOverlayEnabled(true)
            testError = MaxiAssistantService.syncService(context, true)
            delay(650L)

            // Stop probe cleanly
            MaxiAssistantService.syncService(context, false)
            delay(350L)
        } catch (t: Throwable) {
            testError = "${t.javaClass.simpleName}: ${t.message ?: "service test error"}"
        } finally {
            // Restore original flags; if test failed, keep safe OFF state
            try {
                if (testError != null) {
                    app.securePrefs.setOverlayEnabled(false)
                    app.securePrefs.setWakeWordEnabled(false)
                    MaxiAssistantService.syncService(context, false)
                } else {
                    app.securePrefs.setOverlayEnabled(originalOverlay)
                    app.securePrefs.setWakeWordEnabled(originalWake)
                    val shouldRun = (originalOverlay && hasOverlayPerm) || (originalWake && hasMicPerm)
                    MaxiAssistantService.syncService(context, shouldRun)
                }
            } catch (_: Throwable) {
                try {
                    app.securePrefs.setOverlayEnabled(false)
                    app.securePrefs.setWakeWordEnabled(false)
                } catch (_: Throwable) {
                }
            }
        }

        return@withContext if (testError == null) {
            SelfTestCheckItem(
                id = "floating_service_toggle",
                title = "9. Floating Service Start/Stop Test",
                status = SelfTestStatus.PASS,
                reasonHinglish = "Service start/stop safe raha aur purani state (overlay=${onOff(originalOverlay)}, wake=${onOff(originalWake)}) restore ho gayi.",
                fixAction = SelfTestFixAction.RUN_SERVICE_TEST,
                fixLabel = "Re-test"
            )
        } else {
            SelfTestCheckItem(
                id = "floating_service_toggle",
                title = "9. Floating Service Start/Stop Test",
                status = SelfTestStatus.FAIL,
                reasonHinglish = "Service fail hua (safe OFF set kiya): $testError",
                fixAction = SelfTestFixAction.RUN_SERVICE_TEST,
                fixLabel = "Retry"
            )
        }
    }

    private fun checkGeminiApiKey(): SelfTestCheckItem {
        val hasKey = app.securePrefs.getCurrentConfig().geminiApiKey.isNotBlank()
        return if (hasKey) {
            SelfTestCheckItem(
                id = "gemini_api_key",
                title = "1. Gemini API Key",
                status = SelfTestStatus.PASS,
                reasonHinglish = "Key saved hai (masked status: SET)."
            )
        } else {
            SelfTestCheckItem(
                id = "gemini_api_key",
                title = "1. Gemini API Key",
                status = SelfTestStatus.FAIL,
                reasonHinglish = "Gemini API key empty hai. Settings me apni key daalo.",
                fixAction = SelfTestFixAction.OPEN_SETTINGS_KEYS,
                fixLabel = "Fix"
            )
        }
    }

    private fun checkGeminiModel(): SelfTestCheckItem {
        val model = app.securePrefs.getCurrentConfig().geminiModel.trim()
        return if (model.isNotEmpty()) {
            SelfTestCheckItem(
                id = "gemini_model",
                title = "2. Gemini Model Name",
                status = SelfTestStatus.PASS,
                reasonHinglish = "Configured model: $model"
            )
        } else {
            SelfTestCheckItem(
                id = "gemini_model",
                title = "2. Gemini Model Name",
                status = SelfTestStatus.FAIL,
                reasonHinglish = "Gemini model string khali hai. Settings me set karo.",
                fixAction = SelfTestFixAction.OPEN_SETTINGS_KEYS,
                fixLabel = "Fix"
            )
        }
    }

    private fun checkMicPermission(): SelfTestCheckItem {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        return if (granted) {
            SelfTestCheckItem(
                id = "mic_permission",
                title = "4. Microphone Permission",
                status = SelfTestStatus.PASS,
                reasonHinglish = "RECORD_AUDIO permission granted hai."
            )
        } else {
            SelfTestCheckItem(
                id = "mic_permission",
                title = "4. Microphone Permission",
                status = SelfTestStatus.FAIL,
                reasonHinglish = "Microphone permission missing hai. Voice aur Wake Word ke liye zaroori hai.",
                fixAction = SelfTestFixAction.OPEN_MIC_SETTINGS,
                fixLabel = "Fix"
            )
        }
    }

    private fun checkSttAvailability(): SelfTestCheckItem {
        val available = try {
            SpeechRecognizer.isRecognitionAvailable(context)
        } catch (_: Throwable) {
            false
        }
        val services = try {
            val intent = Intent("android.speech.RecognitionService")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.queryIntentServices(intent, 0)
            }
        } catch (_: Throwable) {
            emptyList()
        }

        return when {
            !available -> SelfTestCheckItem(
                id = "stt_hi_in",
                title = "5. STT (hi-IN) Availability",
                status = SelfTestStatus.FAIL,
                reasonHinglish = "Is device par SpeechRecognizer available nahi mila."
            )
            services.isEmpty() -> SelfTestCheckItem(
                id = "stt_hi_in",
                title = "5. STT (hi-IN) Availability",
                status = SelfTestStatus.MANUAL_CHECK,
                reasonHinglish = "Recognition available dikh raha hai, par koi RecognitionService query nahi hui. Phone par mic bolkar check karo."
            )
            else -> SelfTestCheckItem(
                id = "stt_hi_in",
                title = "5. STT (hi-IN) Availability",
                status = SelfTestStatus.MANUAL_CHECK,
                reasonHinglish = "STT ready hai (${services.size} service mila). Exact hi-IN Hindi language pack real phone par mic bolkar confirm karo."
            )
        }
    }

    private suspend fun checkAndroidHindiTts(): SelfTestCheckItem {
        val probe = withTimeoutOrNull(4000L) {
            suspendCancellableCoroutine<Pair<Int, Int>> { cont ->
                val engineRef = AtomicReference<TextToSpeech?>(null)
                val completed = AtomicBoolean(false)
                val pendingStatus = AtomicReference<Int?>(null)

                fun finishWith(status: Int) {
                    if (!completed.compareAndSet(false, true)) return
                    val tts = engineRef.getAndSet(null)
                    val langStatus = if (status == TextToSpeech.SUCCESS && tts != null) {
                        try {
                            val hiLocale = Locale.Builder().setLanguage("hi").setRegion("IN").build()
                            tts.isLanguageAvailable(hiLocale)
                        } catch (_: Throwable) {
                            TextToSpeech.LANG_NOT_SUPPORTED
                        }
                    } else if (status == TextToSpeech.SUCCESS) {
                        TextToSpeech.LANG_MISSING_DATA
                    } else {
                        TextToSpeech.LANG_NOT_SUPPORTED
                    }
                    try {
                        tts?.shutdown()
                    } catch (_: Throwable) {
                    }
                    if (cont.isActive) cont.resume(status to langStatus)
                }

                try {
                    val created = TextToSpeech(context) { status ->
                        // Store status before reading engineRef so an early synchronous callback never races
                        pendingStatus.set(status)
                        if (engineRef.get() != null) {
                            val st = pendingStatus.getAndSet(null)
                            if (st != null) finishWith(st)
                        }
                    }
                    engineRef.set(created)
                    val earlyStatus = pendingStatus.getAndSet(null)
                    if (earlyStatus != null) {
                        finishWith(earlyStatus)
                    }
                    cont.invokeOnCancellation {
                        if (completed.compareAndSet(false, true)) {
                            try {
                                engineRef.getAndSet(null)?.shutdown()
                            } catch (_: Throwable) {
                            }
                        }
                    }
                } catch (_: Throwable) {
                    completed.set(true)
                    try {
                        engineRef.getAndSet(null)?.shutdown()
                    } catch (_: Throwable) {
                    }
                    if (cont.isActive) cont.resume(TextToSpeech.ERROR to TextToSpeech.LANG_NOT_SUPPORTED)
                }
            }
        }

        if (probe == null) {
            return SelfTestCheckItem(
                id = "android_hindi_tts",
                title = "6. Android Hindi TTS",
                status = SelfTestStatus.MANUAL_CHECK,
                reasonHinglish = "TTS init 4 sec me complete nahi hua (device busy ya voice pack missing)."
            )
        }

        val (initStatus, langStatus) = probe
        if (initStatus != TextToSpeech.SUCCESS) {
            return SelfTestCheckItem(
                id = "android_hindi_tts",
                title = "6. Android Hindi TTS",
                status = SelfTestStatus.FAIL,
                reasonHinglish = "Android TextToSpeech initialize nahi ho paya (status=$initStatus)."
            )
        }

        return when {
            langStatus >= TextToSpeech.LANG_AVAILABLE -> SelfTestCheckItem(
                id = "android_hindi_tts",
                title = "6. Android Hindi TTS",
                status = SelfTestStatus.PASS,
                reasonHinglish = "hi-IN Hindi TTS available hai (fallback ready)."
            )
            langStatus == TextToSpeech.LANG_MISSING_DATA -> SelfTestCheckItem(
                id = "android_hindi_tts",
                title = "6. Android Hindi TTS",
                status = SelfTestStatus.MANUAL_CHECK,
                reasonHinglish = "TTS chalu hai par hi-IN Hindi voice data missing hai; default language fallback chalega."
            )
            else -> SelfTestCheckItem(
                id = "android_hindi_tts",
                title = "6. Android Hindi TTS",
                status = SelfTestStatus.MANUAL_CHECK,
                reasonHinglish = "hi-IN supported nahi hai (code=$langStatus); default voice fallback chalega."
            )
        }
    }

    private suspend fun checkWakeWordModelAndInit(): SelfTestCheckItem {
        val originalWake = app.securePrefs.getCurrentConfig().wakeWordEnabled
        val cfg = app.securePrefs.getCurrentConfig()
        val info = app.kwsModelManager.refreshModelInfoAsync()

        val files = listOf(
            "encoder" to info.encoderFile,
            "decoder" to info.decoderFile,
            "joiner" to info.joinerFile,
            "tokens.txt" to info.tokensFile,
            "keywords.txt" to info.keywordsFile
        )
        val missing = files.filter { (_, path) ->
            path.isBlank() || !File(path).let { it.exists() && it.length() > 0L }
        }.map { it.first }

        if (!info.isReady || missing.isNotEmpty()) {
            return SelfTestCheckItem(
                id = "wake_word_model",
                title = "7. Wake Word Model & Dry-Run Init",
                status = SelfTestStatus.FAIL,
                reasonHinglish = "Model incomplete (${missing.joinToString(", ").ifBlank { "files missing" }}). Settings se download karo.",
                fixAction = SelfTestFixAction.OPEN_SETTINGS_MODEL,
                fixLabel = "Fix"
            )
        }

        val sizeMb = String.format(Locale.US, "%.1f MB", info.totalSizeBytes / (1024f * 1024f))
        val probeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val probeEngine = SherpaWakeWordEngine(
            scope = probeScope,
            onKeywordDetected = {},
            onStatusLog = { _, _ -> },
            onEngineError = {}
        )
        val initResult = try {
            probeEngine.dryRunInitCheck(
                modelInfo = info,
                boostScore = cfg.kwsBoostScore,
                threshold = cfg.kwsThreshold
            )
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            try {
                probeEngine.release()
            } catch (_: Throwable) {
            }
            try {
                probeScope.cancel()
            } catch (_: Throwable) {
            }
        }

        // Restore original Wake Word flag unless dry-run crashed/failed
        return initResult.fold(
            onSuccess = { summary ->
                app.securePrefs.setWakeWordEnabled(originalWake)
                SelfTestCheckItem(
                    id = "wake_word_model",
                    title = "7. Wake Word Model & Dry-Run Init",
                    status = SelfTestStatus.PASS,
                    reasonHinglish = "Saari 5 files mili ($sizeMb). $summary. Toggle original=${onOff(originalWake)} restored."
                )
            },
            onFailure = { err ->
                // Crash-safe rule: force Wake Word OFF on native/init failure
                app.securePrefs.setWakeWordEnabled(false)
                val errText = (err.message ?: err.javaClass.simpleName).take(140)
                SelfTestCheckItem(
                    id = "wake_word_model",
                    title = "7. Wake Word Model & Dry-Run Init",
                    status = SelfTestStatus.FAIL,
                    reasonHinglish = "Init fail (Wake Word OFF kar diya): $errText",
                    fixAction = SelfTestFixAction.OPEN_SETTINGS_MODEL,
                    fixLabel = "Fix"
                )
            }
        )
    }

    private fun checkOverlayPermission(): SelfTestCheckItem {
        val granted = Settings.canDrawOverlays(context)
        return if (granted) {
            SelfTestCheckItem(
                id = "overlay_permission",
                title = "8. Floating Overlay Permission",
                status = SelfTestStatus.PASS,
                reasonHinglish = "SYSTEM_ALERT_WINDOW permission granted hai."
            )
        } else {
            SelfTestCheckItem(
                id = "overlay_permission",
                title = "8. Floating Overlay Permission",
                status = SelfTestStatus.FAIL,
                reasonHinglish = "Overlay permission OFF hai. Floating mascot dikhane ke liye allow karo.",
                fixAction = SelfTestFixAction.OPEN_OVERLAY_SETTINGS,
                fixLabel = "Fix"
            )
        }
    }

    private fun checkAccessibilityService(): SelfTestCheckItem {
        val enabledInSettings = MaxiAccessibilityService.isEnabledInSettings(context)
        val connected = MaxiAccessibilityService.instance != null
        return when {
            enabledInSettings && connected -> SelfTestCheckItem(
                id = "accessibility_service",
                title = "10. Accessibility Service",
                status = SelfTestStatus.PASS,
                reasonHinglish = "Settings me ON hai aur service connected bhi hai."
            )
            enabledInSettings && !connected -> SelfTestCheckItem(
                id = "accessibility_service",
                title = "10. Accessibility Service",
                status = SelfTestStatus.FAIL,
                reasonHinglish = "Settings me ON hai par service connected nahi hui. Toggle OFF karke dubara ON karo.",
                fixAction = SelfTestFixAction.OPEN_ACCESSIBILITY_SETTINGS,
                fixLabel = "Fix"
            )
            else -> SelfTestCheckItem(
                id = "accessibility_service",
                title = "10. Accessibility Service",
                status = SelfTestStatus.FAIL,
                reasonHinglish = "Accessibility OFF hai. Dekho Mode aur YouTube reply box ke liye enable karo.",
                fixAction = SelfTestFixAction.OPEN_ACCESSIBILITY_SETTINGS,
                fixLabel = "Fix"
            )
        }
    }

    private fun checkDekhoReadiness(): SelfTestCheckItem {
        val connected = MaxiAccessibilityService.instance != null
        val screenshotSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        val blocklistOk = MaxiAccessibilityService.isSensitivePackage("com.phonepe.app") &&
            MaxiAccessibilityService.isSensitivePackage("com.sbi.sbifreedomplus") &&
            MaxiAccessibilityService.isSensitivePackage("com.google.android.apps.authenticator2") &&
            !MaxiAccessibilityService.isSensitivePackage("com.google.android.youtube")

        return when {
            !blocklistOk -> SelfTestCheckItem(
                id = "dekho_readiness",
                title = "11. Dekho Mode Readiness",
                status = SelfTestStatus.FAIL,
                reasonHinglish = "Sensitive app blocklist verification fail hua."
            )
            !connected -> SelfTestCheckItem(
                id = "dekho_readiness",
                title = "11. Dekho Mode Readiness",
                status = SelfTestStatus.FAIL,
                reasonHinglish = "Accessibility connected nahi hai (screenshot API=${if (screenshotSupported) "OK" else "API<30"}, blocklist=OK).",
                fixAction = SelfTestFixAction.OPEN_ACCESSIBILITY_SETTINGS,
                fixLabel = "Fix"
            )
            !screenshotSupported -> SelfTestCheckItem(
                id = "dekho_readiness",
                title = "11. Dekho Mode Readiness",
                status = SelfTestStatus.MANUAL_CHECK,
                reasonHinglish = "Accessibility aur blocklist OK hain, par Android ${Build.VERSION.SDK_INT} par vision screenshot fallback available nahi (API 30+ chahiye)."
            )
            else -> SelfTestCheckItem(
                id = "dekho_readiness",
                title = "11. Dekho Mode Readiness",
                status = SelfTestStatus.PASS,
                reasonHinglish = "Accessibility connected, screenshot API (API ${Build.VERSION.SDK_INT}) supported, sensitive app blocklist active."
            )
        }
    }

    private fun checkAppLauncherDryRun(): SelfTestCheckItem {
        val results = APP_DRY_RUN_CASES.map { (displayName, romanCmd, devCmd) ->
            Triple(
                displayName,
                AppLauncher.dryRunMatch(context, romanCmd, displayName),
                AppLauncher.dryRunMatch(context, devCmd, displayName)
            )
        }
        val parserFailed = results.filter { !it.second.parserMatched || !it.third.parserMatched }
        val installedApps = results.filter { it.second.appInstalled }.map { it.first }
        val notInstalledApps = results.filter { !it.second.appInstalled }.map { it.first }

        return if (parserFailed.isNotEmpty()) {
            val badList = parserFailed.joinToString(", ") { it.first }
            SelfTestCheckItem(
                id = "app_launcher_dry_run",
                title = "12. AppLauncher Dry-Run (12 Apps)",
                status = SelfTestStatus.FAIL,
                reasonHinglish = "Roman/Devanagari dry-run match fail hua: $badList (koi app launch nahi ki)."
            )
        } else {
            val missingNote = if (notInstalledApps.isEmpty()) {
                "Saari 12 installed mili."
            } else {
                "Installed: ${installedApps.size}/12. Phone me nahi mili: ${notInstalledApps.joinToString(", ")}."
            }
            SelfTestCheckItem(
                id = "app_launcher_dry_run",
                title = "12. AppLauncher Dry-Run (12 Apps)",
                status = SelfTestStatus.PASS,
                reasonHinglish = "24/24 commands (12 Roman + 12 Devanagari) match ho gayi bina app khole. $missingNote"
            )
        }
    }

    private suspend fun checkInternalToggleRoundTrip(): SelfTestCheckItem {
        val original = app.securePrefs.getCurrentConfig()
        val origOverlay = original.overlayEnabled
        val origWake = original.wakeWordEnabled
        val origStyle = original.maxiStyle

        var error: String? = null
        try {
            // Test Maxi Style options save/read-back
            val probeStyles = listOf("AUTO", "FRIENDLY", "FORMAL", "PROFESSIONAL")
            for (style in probeStyles) {
                app.securePrefs.setMaxiStyle(style)
                val readBack = app.securePrefs.getCurrentConfig().maxiStyle
                if (readBack != style) {
                    error = "Style mismatch: expected=$style, got=$readBack"
                    break
                }
            }

            // Test Floating & Wake Word persistence round-trip safely without triggering service
            if (error == null) {
                val toggledOverlay = !origOverlay
                app.securePrefs.setOverlayEnabled(toggledOverlay)
                if (app.securePrefs.getCurrentConfig().overlayEnabled != toggledOverlay) {
                    error = "Overlay toggle save/load mismatch"
                }
            }
            if (error == null) {
                val toggledWake = !origWake
                app.securePrefs.setWakeWordEnabled(toggledWake)
                if (app.securePrefs.getCurrentConfig().wakeWordEnabled != toggledWake) {
                    error = "Wake Word toggle save/load mismatch"
                }
            }
        } catch (t: Throwable) {
            error = "${t.javaClass.simpleName}: ${t.message ?: "toggle error"}"
        } finally {
            try {
                if (error != null) {
                    app.securePrefs.setOverlayEnabled(false)
                    app.securePrefs.setWakeWordEnabled(false)
                    app.securePrefs.setMaxiStyle(origStyle)
                } else {
                    app.securePrefs.setOverlayEnabled(origOverlay)
                    app.securePrefs.setWakeWordEnabled(origWake)
                    app.securePrefs.setMaxiStyle(origStyle)
                }
            } catch (_: Throwable) {
            }
        }

        return if (error == null) {
            SelfTestCheckItem(
                id = "internal_toggle_roundtrip",
                title = "13. Internal Toggle Save/Restore",
                status = SelfTestStatus.PASS,
                reasonHinglish = "Floating, Wake Word aur Maxi Style (Auto/Friendly/Formal/Professional) save/load pass; original values restored."
            )
        } else {
            SelfTestCheckItem(
                id = "internal_toggle_roundtrip",
                title = "13. Internal Toggle Save/Restore",
                status = SelfTestStatus.FAIL,
                reasonHinglish = "Toggle test fail (safe OFF restored): $error"
            )
        }
    }

    private fun checkExpressionDrawables(): SelfTestCheckItem {
        val total = MaxiExpression.entries.size
        val missing = mutableListOf<String>()
        var customCount = 0

        for (expr in MaxiExpression.entries) {
            val (resId, isFallback) = ExpressionStyleEngine.resolveDrawableRes(context, expr)
            if (resId == 0) {
                return SelfTestCheckItem(
                    id = "expression_drawables",
                    title = "14. Expression Drawables (20 States)",
                    status = SelfTestStatus.FAIL,
                    reasonHinglish = "Fallback drawable bhi resolve nahi hua for ${expr.name}."
                )
            }
            if (isFallback) missing.add(expr.drawableName) else customCount++
        }

        val fallbackOk = try {
            ContextCompat.getDrawable(context, R.drawable.maxi_mascot) != null
        } catch (_: Throwable) {
            false
        }

        return when {
            !fallbackOk -> SelfTestCheckItem(
                id = "expression_drawables",
                title = "14. Expression Drawables (20 States)",
                status = SelfTestStatus.FAIL,
                reasonHinglish = "Fallback maxi_mascot.png load nahi hua."
            )
            missing.isNotEmpty() -> SelfTestCheckItem(
                id = "expression_drawables",
                title = "14. Expression Drawables (20 States)",
                status = SelfTestStatus.MANUAL_CHECK,
                reasonHinglish = "$customCount/$total custom PNG mile. ${missing.size} assets pending hain; fallback maxi_mascot.png + badge kaam kar raha hai."
            )
            else -> SelfTestCheckItem(
                id = "expression_drawables",
                title = "14. Expression Drawables (20 States)",
                status = SelfTestStatus.PASS,
                reasonHinglish = "Saare $total/$total custom expression PNG drawables ready hain."
            )
        }
    }

    private fun checkLauncherIcon(): SelfTestCheckItem {
        val iconOk = try {
            ContextCompat.getDrawable(context, R.mipmap.ic_launcher) != null
        } catch (_: Throwable) {
            false
        }
        val roundOk = try {
            ContextCompat.getDrawable(context, R.mipmap.ic_launcher_round) != null
        } catch (_: Throwable) {
            false
        }
        return if (iconOk && roundOk) {
            SelfTestCheckItem(
                id = "launcher_icon",
                title = "15. App Logo / Adaptive Icon",
                status = SelfTestStatus.PASS,
                reasonHinglish = "ic_launcher aur ic_launcher_round dono resources load ho rahe hain."
            )
        } else {
            SelfTestCheckItem(
                id = "launcher_icon",
                title = "15. App Logo / Adaptive Icon",
                status = SelfTestStatus.FAIL,
                reasonHinglish = "Launcher icon missing (normal=$iconOk, round=$roundOk)."
            )
        }
    }

    private fun checkBottomNavRoutes(): SelfTestCheckItem {
        val tabs = MaxiNavTab.entries
        val expected = listOf(MaxiNavTab.HOME, MaxiNavTab.SETTINGS)
        val ok = tabs.containsAll(expected) && tabs.map { it.label }.distinct().size == tabs.size
        return if (ok) {
            SelfTestCheckItem(
                id = "bottom_nav_routes",
                title = "16. Bottom Nav & Logs Route",
                status = SelfTestStatus.PASS,
                reasonHinglish = "Bottom bar routes verified: ${tabs.joinToString(" / ") { it.label }}. Logs route Settings > Developer > Logs me hai."
            )
        } else {
            SelfTestCheckItem(
                id = "bottom_nav_routes",
                title = "16. Bottom Nav & Logs Route",
                status = SelfTestStatus.FAIL,
                reasonHinglish = "Bottom nav routes incomplete ya duplicate hain."
            )
        }
    }

    private suspend fun checkLogsDataAndFilters(): SelfTestCheckItem {
        return try {
            val allLogs = app.repository.logs.first()
            val filterCount = LogCategory.entries.size
            val detail = if (allLogs.isEmpty()) {
                "Abhi 0 logs hain (empty state ready). $filterCount categories available."
            } else {
                val present = allLogs.map { it.category }.distinct().size
                "${allLogs.size} logs available ($present categories me). $filterCount filters ready."
            }
            SelfTestCheckItem(
                id = "logs_screen_filters",
                title = "17. Logs Data & Filters",
                status = SelfTestStatus.PASS,
                reasonHinglish = detail
            )
        } catch (t: Throwable) {
            SelfTestCheckItem(
                id = "logs_screen_filters",
                title = "17. Logs Data & Filters",
                status = SelfTestStatus.FAIL,
                reasonHinglish = "Logs read fail hua: ${t.message ?: t.javaClass.simpleName}"
            )
        }
    }

    private suspend fun checkSecurePreferencesRoundTrip(): SelfTestCheckItem {
        val res = app.securePrefs.runSelfTestDummyRoundTrip()
        return res.fold(
            onSuccess = {
                SelfTestCheckItem(
                    id = "secure_prefs_roundtrip",
                    title = "18. SecurePreferences Round-Trip",
                    status = SelfTestStatus.PASS,
                    reasonHinglish = "Dummy key read/write/delete pass hua. Real API keys touch nahi hui."
                )
            },
            onFailure = { err ->
                SelfTestCheckItem(
                    id = "secure_prefs_roundtrip",
                    title = "18. SecurePreferences Round-Trip",
                    status = SelfTestStatus.FAIL,
                    reasonHinglish = "EncryptedStorage round-trip fail: ${err.message ?: err.javaClass.simpleName}"
                )
            }
        )
    }

    /**
     * Generates a sanitized text report with zero API keys, zero screen text, and zero private data.
     */
    fun buildSanitizedReport(
        checks: List<SelfTestCheckItem>,
        manualItems: List<ManualCheckItem>
    ): String {
        val pass = checks.count { it.status == SelfTestStatus.PASS }
        val fail = checks.count { it.status == SelfTestStatus.FAIL }
        val manual = checks.count { it.status == SelfTestStatus.MANUAL_CHECK }
        val notTested = checks.count { it.status == SelfTestStatus.NOT_TESTED }
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())

        return buildString {
            appendLine("Maxi AI Self-Test Report ($time)")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Summary: PASS=$pass | FAIL=$fail | MANUAL=$manual | NOT TESTED=$notTested")
            appendLine("Privacy: No API keys, screen text, or comments included.")
            appendLine()
            checks.forEach { item ->
                appendLine("[${item.status.label}] ${item.title}")
                appendLine("  -> ${item.reasonHinglish}")
            }
            appendLine()
            appendLine("Manual Phone Checklist:")
            manualItems.forEach { m ->
                val box = if (m.checked) "[x]" else "[ ]"
                appendLine("$box ${m.label}")
            }
        }.trim()
    }

    private fun notTested(id: String, title: String) = SelfTestCheckItem(
        id = id,
        title = title,
        status = SelfTestStatus.NOT_TESTED,
        reasonHinglish = "Abhi test nahi chala. 'Sab Check Karo' dabao."
    )

    private fun onOff(flag: Boolean) = if (flag) "ON" else "OFF"

    companion object {
        private const val CHECKLIST_PREFS_NAME = "maxi_self_test_checklist"
        private val TAG_LEAK_REGEX = Regex("\\[(NEUTRAL|HAPPY|LAUGHING|FUNNY|BLUSH|SHY|SAD|CRYING|ANGRY|ANNOYED|POLITE|FORMAL|PROFESSIONAL|THINKING|CONFUSED|SURPRISED|EXCITED|PROUD|SLEEPY|SERIOUS|FRIENDLY)\\]", RegexOption.IGNORE_CASE)

        // All 12 supported apps tested with both Roman and Devanagari dry-run commands (no launch)
        private val APP_DRY_RUN_CASES = listOf(
            Triple("YouTube", "YouTube kholo", "यूट्यूब ओपन करो"),
            Triple("Chrome", "Chrome open karo", "क्रोम खोलो"),
            Triple("WhatsApp", "WhatsApp chalu karo", "व्हाट्सएप खोलो"),
            Triple("Camera", "Camera kholo", "कैमरा ओपन करो"),
            Triple("YouTube Studio", "YouTube Studio kholo", "यूट्यूब स्टूडियो खोलो"),
            Triple("Instagram", "Insta open", "इंस्टाग्राम खोलो"),
            Triple("Meta AI", "Meta AI kholo", "मेटा एआई खोलो"),
            Triple("ChatGPT", "ChatGPT open karo", "चैटजीपीटी खोलो"),
            Triple("Gemini", "Gemini kholo", "जेमिनी ओपन करो"),
            Triple("Claude", "Claude open karo", "क्लॉड खोलो"),
            Triple("DeepSeek", "DeepSeek kholo", "डीपसीक खोलो"),
            Triple("GitHub", "GitHub open", "गिटहब खोलो")
        )

        private val MANUAL_ITEMS = listOf(
            "voice_youtube" to "Voice se \"YouTube kholo\" bola, YouTube khula",
            "chat_insta" to "Chat mein \"Insta kholo\" likha, Instagram khula",
            "floating_drag" to "Floating girl drag hoti hai, box nahi dikhta",
            "dekho_summary" to "Dekho Mode ne dusri app ki screen samjhai",
            "yt_reply_no_autosend" to "YouTube comment reply box bhara, auto-send nahi hua",
            "wake_no_crash" to "Wake Word ON karne se app crash nahi hui",
            "expression_change" to "Expression baat ke hisaab se badla"
        )
    }
}
