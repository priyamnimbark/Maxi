package com.example.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.MaxiApplication
import com.example.brain.ExpressionStyleState
import com.example.brain.ManualCheckItem
import com.example.brain.MaxiStyle
import com.example.brain.ScreenModeState
import com.example.brain.SelfTestCheckItem
import com.example.brain.SelfTestEngine
import com.example.data.ApiConfig
import com.example.data.AssistantStatus
import com.example.data.ChatMessageEntity
import com.example.data.KwsModelInfo
import com.example.data.LogCategory
import com.example.data.LogEntryEntity
import com.example.data.ModelDownloadState
import com.example.service.MaxiAssistantService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as MaxiApplication
    private val context: Context get() = app.applicationContext

    val config: StateFlow<ApiConfig> = app.securePrefs.configFlow
    val assistantStatus: StateFlow<AssistantStatus> = app.coordinator.status
    val screenModeState: StateFlow<ScreenModeState> = app.coordinator.screenModeState
    val expressionState: StateFlow<ExpressionStyleState> = app.coordinator.expressionState
    val modelInfo: StateFlow<KwsModelInfo> = app.kwsModelManager.modelInfo
    val downloadState: StateFlow<ModelDownloadState> = app.kwsModelManager.downloadState

    val messages: StateFlow<List<ChatMessageEntity>> = app.repository.messages
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val logs: StateFlow<List<LogEntryEntity>> = app.repository.logs
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _selectedLogFilter = MutableStateFlow<String?>(null)
    val selectedLogFilter: StateFlow<String?> = _selectedLogFilter.asStateFlow()

    private val _settingsFeedback = MutableStateFlow<String?>(null)
    val settingsFeedback: StateFlow<String?> = _settingsFeedback.asStateFlow()

    private val _testingApi = MutableStateFlow(false)
    val testingApi: StateFlow<Boolean> = _testingApi.asStateFlow()

    private val selfTestEngine = SelfTestEngine(app)

    private val _selfTestChecks = MutableStateFlow(selfTestEngine.initialChecks())
    val selfTestChecks: StateFlow<List<SelfTestCheckItem>> = _selfTestChecks.asStateFlow()

    private val _manualChecklist = MutableStateFlow(selfTestEngine.loadManualChecklist())
    val manualChecklist: StateFlow<List<ManualCheckItem>> = _manualChecklist.asStateFlow()

    private val _selfTestRunning = MutableStateFlow(false)
    val selfTestRunning: StateFlow<Boolean> = _selfTestRunning.asStateFlow()

    private val _geminiTestRunning = MutableStateFlow(false)
    val geminiTestRunning: StateFlow<Boolean> = _geminiTestRunning.asStateFlow()

    private val _serviceTestRunning = MutableStateFlow(false)
    val serviceTestRunning: StateFlow<Boolean> = _serviceTestRunning.asStateFlow()

    private val _selfTestFeedback = MutableStateFlow<String?>(null)
    val selfTestFeedback: StateFlow<String?> = _selfTestFeedback.asStateFlow()

    fun setLogFilter(category: String?) {
        _selectedLogFilter.value = category
    }

    fun clearFeedback() {
        _settingsFeedback.value = null
    }

    fun onMicButtonPressed(hasMicPermission: Boolean, requestMicPermission: () -> Unit) {
        if (!hasMicPermission) {
            requestMicPermission()
            return
        }
        when (assistantStatus.value) {
            is AssistantStatus.SttListening,
            is AssistantStatus.Speaking -> app.coordinator.stopSpeakingOrListening()
            else -> app.coordinator.startVoiceCapture(trigger = "HOME_MIC")
        }
    }

    fun onHomeMascotTapped(hasMicPermission: Boolean, requestMicPermission: () -> Unit) {
        if (!hasMicPermission) {
            requestMicPermission()
            return
        }
        app.coordinator.startVoiceCapture(trigger = "HOME_MASCOT_TAP")
    }

    fun sendTypedMessage(text: String) {
        app.coordinator.submitTypedText(text)
    }

    fun onScreenDekhoPressed() {
        app.coordinator.triggerScreenUnderstanding()
    }

    fun onRegenerateYoutubeReply() {
        app.coordinator.regenerateYoutubeReply()
    }

    fun dismissScreenModeState() {
        app.coordinator.dismissScreenModeState()
    }

    fun saveApiKeys(
        geminiKey: String,
        geminiModel: String,
        azureKey: String,
        azureRegion: String,
        youtubeKey: String
    ) {
        viewModelScope.launch {
            app.securePrefs.saveKeys(
                geminiApiKey = geminiKey,
                geminiModel = geminiModel,
                azureSpeechKey = azureKey,
                azureRegion = azureRegion,
                youtubeApiKey = youtubeKey
            )
            app.repository.log(
                LogCategory.SYSTEM,
                "API keys saved (EncryptedSharedPreferences)",
                "gemini=${geminiKey.isNotBlank()} (${geminiModel.trim().ifBlank { ApiConfig.DEFAULT_GEMINI_MODEL }}) | azure=${azureKey.isNotBlank()} (${azureRegion.trim()}) | youtube=${youtubeKey.isNotBlank()}"
            )
            _settingsFeedback.value = "Keys encrypted storage me save ho gayi."
        }
    }

    fun testGemini(apiKey: String, model: String) {
        if (_testingApi.value) return
        viewModelScope.launch {
            _testingApi.value = true
            _settingsFeedback.value = "Gemini test chal raha hai..."
            val result = app.geminiClient.testConnection(apiKey, model)
            result.fold(
                onSuccess = { reply ->
                    app.repository.log(LogCategory.AI, "Gemini test OK", reply)
                    _settingsFeedback.value = "Gemini OK: $reply"
                },
                onFailure = { err ->
                    val msg = err.message ?: "failed"
                    app.repository.log(LogCategory.ERROR, "Gemini test failed", msg)
                    _settingsFeedback.value = "Gemini error: $msg"
                }
            )
            _testingApi.value = false
        }
    }

    fun testAzure(apiKey: String, region: String) {
        if (_testingApi.value) return
        viewModelScope.launch {
            _testingApi.value = true
            _settingsFeedback.value = "Azure Swara voice test chal raha hai..."
            val result = app.speechOutputManager.testAzure(apiKey, region)
            result.fold(
                onSuccess = {
                    app.repository.log(LogCategory.TTS, "Azure Swara test OK", "region=$region")
                    _settingsFeedback.value = "Azure Swara voice test OK."
                },
                onFailure = { err ->
                    val msg = err.message ?: "failed"
                    app.repository.log(LogCategory.ERROR, "Azure Swara test failed", msg)
                    _settingsFeedback.value = "Azure error: $msg"
                }
            )
            _testingApi.value = false
        }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        viewModelScope.launch {
            app.securePrefs.setWakeWordEnabled(enabled)
            app.repository.log(
                LogCategory.WAKE,
                if (enabled) "Wake word enabled" else "Wake word disabled"
            )
            syncServiceWithConfig()
        }
    }

    fun setOverlayEnabled(enabled: Boolean) {
        viewModelScope.launch {
            app.securePrefs.setOverlayEnabled(enabled)
            app.repository.log(
                LogCategory.SYSTEM,
                if (enabled) "Floating mascot overlay enabled" else "Floating mascot overlay disabled"
            )
            syncServiceWithConfig()
        }
    }

    fun setMaxiStyle(styleName: String) {
        viewModelScope.launch {
            val style = MaxiStyle.fromString(styleName)
            app.securePrefs.setMaxiStyle(style.name)
            app.coordinator.syncStyleFromSettings(style.name)
            app.repository.log(
                LogCategory.SYSTEM,
                "Maxi Style updated in Settings",
                "style=${style.name}"
            )
        }
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) {
        viewModelScope.launch {
            app.securePrefs.setHapticFeedbackEnabled(enabled)
        }
    }

    fun setReducedMotion(enabled: Boolean) {
        viewModelScope.launch {
            app.securePrefs.setReducedMotion(enabled)
        }
    }

    fun downloadKwsModel() {
        viewModelScope.launch {
            val cfg = config.value
            val result = app.kwsModelManager.downloadAndPrepare(
                boostScore = cfg.kwsBoostScore,
                threshold = cfg.kwsThreshold
            )
            result.onSuccess {
                _settingsFeedback.value = "Model ready! Logs tab me exact keywords.txt line verify karo."
                syncServiceWithConfig()
            }.onFailure { err ->
                _settingsFeedback.value = "Download failed: ${err.message}"
            }
        }
    }

    fun regenerateKeywords() {
        viewModelScope.launch {
            val cfg = config.value
            val result = app.kwsModelManager.regenerateKeywords(
                boostScore = cfg.kwsBoostScore,
                threshold = cfg.kwsThreshold
            )
            result.onSuccess {
                _settingsFeedback.value = "keywords.txt dubara ban gaya — Logs tab me check karo."
                syncServiceWithConfig()
            }.onFailure { err ->
                _settingsFeedback.value = err.message ?: "Failed"
            }
        }
    }

    fun syncServiceWithConfig() {
        val cfg = config.value
        val hasMicPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val hasOverlayPerm = Settings.canDrawOverlays(context)
        val shouldRun = (cfg.wakeWordEnabled && hasMicPerm) || (cfg.overlayEnabled && hasOverlayPerm)
        val error = MaxiAssistantService.syncService(context, shouldRun)
        if (error != null) {
            viewModelScope.launch {
                app.repository.log(LogCategory.ERROR, "Service start blocked", error)
                _settingsFeedback.value = "Service start fail: $error"
            }
        }
    }

    fun refreshModelInfo() {
        viewModelScope.launch {
            app.kwsModelManager.refreshModelInfoAsync()
        }
    }

    fun clearLogs() {
        viewModelScope.launch {
            app.repository.clearLogs()
        }
    }

    fun clearChat() {
        viewModelScope.launch {
            app.repository.clearChat()
        }
    }

    fun runSelfTest() {
        if (_selfTestRunning.value || _geminiTestRunning.value || _serviceTestRunning.value) return
        viewModelScope.launch {
            _selfTestRunning.value = true
            _selfTestFeedback.value = null
            try {
                val updated = selfTestEngine.runAllChecks(_selfTestChecks.value)
                _selfTestChecks.value = updated
            } finally {
                _selfTestRunning.value = false
            }
        }
    }

    fun runGeminiSelfTest() {
        if (_selfTestRunning.value || _geminiTestRunning.value || _serviceTestRunning.value) return
        viewModelScope.launch {
            _geminiTestRunning.value = true
            try {
                val result = selfTestEngine.runGeminiNetworkCheck()
                _selfTestChecks.value = _selfTestChecks.value.map {
                    if (it.id == result.id) result else it
                }
            } finally {
                _geminiTestRunning.value = false
            }
        }
    }

    fun runServiceToggleSelfTest() {
        if (_selfTestRunning.value || _geminiTestRunning.value || _serviceTestRunning.value) return
        viewModelScope.launch {
            _serviceTestRunning.value = true
            try {
                val result = selfTestEngine.runServiceStartStopCheck()
                _selfTestChecks.value = _selfTestChecks.value.map {
                    if (it.id == result.id) result else it
                }
            } finally {
                _serviceTestRunning.value = false
            }
        }
    }

    fun toggleManualCheck(key: String, checked: Boolean) {
        _manualChecklist.value = selfTestEngine.saveManualCheck(key, checked)
    }

    fun buildSelfTestReportText(): String {
        return selfTestEngine.buildSanitizedReport(
            checks = _selfTestChecks.value,
            manualItems = _manualChecklist.value
        )
    }

    fun clearSelfTestFeedback() {
        _selfTestFeedback.value = null
    }
}
