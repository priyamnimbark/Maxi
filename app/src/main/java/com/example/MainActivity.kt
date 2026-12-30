package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.brain.SelfTestFixAction
import com.example.service.MaxiAccessibilityService
import com.example.ui.HomeScreen
import com.example.ui.LogsScreen
import com.example.ui.MainViewModel
import com.example.ui.PermissionStatusSnapshot
import com.example.ui.SelfTestScreen
import com.example.ui.SettingsScreen
import com.example.ui.components.FloatingPillBottomBar
import com.example.ui.components.LocalMotionPrefs
import com.example.ui.components.MaxiNavTab
import com.example.ui.components.MotionPrefs
import com.example.ui.components.PastelBackdrop
import com.example.ui.theme.AccentOrange
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkBlack
import com.example.ui.theme.InkMuted
import com.example.ui.theme.MaxiTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        )
        setContent {
            MaxiTheme {
                MaxiAppRoot()
            }
        }
    }
}

private data class PermissionRationalePrompt(
    val key: String,
    val title: String,
    val reason: String
)

@Composable
private fun MaxiAppRoot(
    viewModel: MainViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0

    var currentTab by rememberSaveable { mutableStateOf(MaxiNavTab.HOME) }
    var showSelfTest by rememberSaveable { mutableStateOf(false) }
    var showLogs by rememberSaveable { mutableStateOf(false) }
    var permTick by remember { mutableIntStateOf(0) }
    var micRequestedOnce by rememberSaveable { mutableStateOf(false) }
    var notifRequestedOnce by rememberSaveable { mutableStateOf(false) }
    var rationalePrompt by remember { mutableStateOf<PermissionRationalePrompt?>(null) }
    var pendingToggleAfterPermission by remember { mutableStateOf<String?>(null) }

    val config by viewModel.config.collectAsStateWithLifecycle()
    val status by viewModel.assistantStatus.collectAsStateWithLifecycle()
    val screenModeState by viewModel.screenModeState.collectAsStateWithLifecycle()
    val expressionState by viewModel.expressionState.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val logFilter by viewModel.selectedLogFilter.collectAsStateWithLifecycle()
    val modelInfo by viewModel.modelInfo.collectAsStateWithLifecycle()
    val downloadState by viewModel.downloadState.collectAsStateWithLifecycle()
    val feedback by viewModel.settingsFeedback.collectAsStateWithLifecycle()
    val testingApi by viewModel.testingApi.collectAsStateWithLifecycle()
    val selfTestChecks by viewModel.selfTestChecks.collectAsStateWithLifecycle()
    val manualChecklist by viewModel.manualChecklist.collectAsStateWithLifecycle()
    val selfTestRunning by viewModel.selfTestRunning.collectAsStateWithLifecycle()
    val geminiTestRunning by viewModel.geminiTestRunning.collectAsStateWithLifecycle()
    val serviceTestRunning by viewModel.serviceTestRunning.collectAsStateWithLifecycle()
    val selfTestFeedback by viewModel.selfTestFeedback.collectAsStateWithLifecycle()

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permTick++
        if (granted) {
            if (pendingToggleAfterPermission == "WAKE") {
                pendingToggleAfterPermission = null
                viewModel.setWakeWordEnabled(true)
            } else {
                viewModel.syncServiceWithConfig()
            }
        } else {
            pendingToggleAfterPermission = null
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permTick++
        if (granted) {
            if (pendingToggleAfterPermission == "WAKE") {
                val hasMic = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (hasMic) {
                    pendingToggleAfterPermission = null
                    viewModel.setWakeWordEnabled(true)
                } else {
                    rationalePrompt = PermissionRationalePrompt(
                        key = "MIC",
                        title = "Microphone Permission",
                        reason = "Hello Maxi wake word aur hi-IN voice input sunne ke liye microphone access zaroori hai."
                    )
                }
            } else {
                viewModel.syncServiceWithConfig()
            }
        } else {
            pendingToggleAfterPermission = null
        }
    }

    val overlayLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        permTick++
        if (pendingToggleAfterPermission == "OVERLAY" && Settings.canDrawOverlays(context)) {
            pendingToggleAfterPermission = null
            viewModel.setOverlayEnabled(true)
        } else {
            pendingToggleAfterPermission = null
            viewModel.syncServiceWithConfig()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permTick++
                viewModel.refreshModelInfo()
                viewModel.syncServiceWithConfig()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val batteryOptimizationIgnored = remember(permTick) {
        val pm = context.getSystemService(PowerManager::class.java)
        pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    }

    val permissions = remember(permTick) {
        val mic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true
        val overlay = Settings.canDrawOverlays(context)
        val accessibility = MaxiAccessibilityService.isEnabledInSettings(context)
        PermissionStatusSnapshot(
            micGranted = mic,
            notificationsGranted = notif,
            overlayGranted = overlay,
            accessibilityGranted = accessibility
        )
    }

    fun openAccessibilitySettings() {
        try {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            context.startActivity(intent)
        } catch (_: Exception) {
            val fallback = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            )
            context.startActivity(fallback)
        }
    }

    fun openBatterySettings() {
        try {
            val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            context.startActivity(intent)
        } catch (_: Exception) {
            val fallback = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            )
            context.startActivity(fallback)
        }
    }

    fun openAppDetailsSettings() {
        try {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            )
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    fun requestPermissionWithReason(key: String) {
        when (key) {
            "MIC" -> rationalePrompt = PermissionRationalePrompt(
                key = "MIC",
                title = "Microphone Permission",
                reason = "Hello Maxi wake word aur hi-IN voice input sunne ke liye microphone access zaroori hai."
            )
            "NOTIF" -> rationalePrompt = PermissionRationalePrompt(
                key = "NOTIF",
                title = "Notification Permission",
                reason = "Wake word aur floating mascot ko background me zinda rakhne ke liye ek persistent notification dikhana zaroori hai."
            )
            "OVERLAY" -> rationalePrompt = PermissionRationalePrompt(
                key = "OVERLAY",
                title = "Floating Overlay Permission",
                reason = "Floating Maxi mascot dusri apps ke upar dikhane aur Screen Dekho ya voice start karne ke liye overlay permission chahiye."
            )
        }
    }

    fun proceedPermission(key: String) {
        val activity = context as? Activity
        when (key) {
            "MIC" -> {
                val permanentlyDenied = micRequestedOnce &&
                    activity != null &&
                    !ActivityCompat.shouldShowRequestPermissionRationale(
                        activity,
                        Manifest.permission.RECORD_AUDIO
                    )
                if (permanentlyDenied) {
                    openAppDetailsSettings()
                } else {
                    micRequestedOnce = true
                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
            "NOTIF" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val permanentlyDenied = notifRequestedOnce &&
                        activity != null &&
                        !ActivityCompat.shouldShowRequestPermissionRationale(
                            activity,
                            Manifest.permission.POST_NOTIFICATIONS
                        )
                    if (permanentlyDenied) {
                        openAppDetailsSettings()
                    } else {
                        notifRequestedOnce = true
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }
            "OVERLAY" -> {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                )
                overlayLauncher.launch(intent)
            }
        }
    }

    fun handleToggleWakeWord(enable: Boolean) {
        if (enable && !permissions.notificationsGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pendingToggleAfterPermission = "WAKE"
            requestPermissionWithReason("NOTIF")
        } else if (enable && !permissions.micGranted) {
            pendingToggleAfterPermission = "WAKE"
            requestPermissionWithReason("MIC")
        } else {
            pendingToggleAfterPermission = null
            viewModel.setWakeWordEnabled(enable)
        }
    }

    fun handleToggleOverlay(enable: Boolean) {
        if (enable && !permissions.overlayGranted) {
            pendingToggleAfterPermission = "OVERLAY"
            requestPermissionWithReason("OVERLAY")
        } else {
            pendingToggleAfterPermission = null
            viewModel.setOverlayEnabled(enable)
        }
    }

    fun handleSelfTestFix(action: SelfTestFixAction) {
        when (action) {
            SelfTestFixAction.OPEN_SETTINGS_KEYS,
            SelfTestFixAction.OPEN_SETTINGS_MODEL -> {
                showSelfTest = false
                currentTab = MaxiNavTab.SETTINGS
            }
            SelfTestFixAction.OPEN_MIC_SETTINGS -> requestPermissionWithReason("MIC")
            SelfTestFixAction.OPEN_OVERLAY_SETTINGS -> requestPermissionWithReason("OVERLAY")
            SelfTestFixAction.OPEN_ACCESSIBILITY_SETTINGS -> openAccessibilitySettings()
            SelfTestFixAction.RUN_GEMINI_TEST -> viewModel.runGeminiSelfTest()
            SelfTestFixAction.RUN_SERVICE_TEST -> viewModel.runServiceToggleSelfTest()
            SelfTestFixAction.NONE -> Unit
        }
    }

    if (showSelfTest) {
        BackHandler { showSelfTest = false }
    } else if (showLogs) {
        BackHandler { showLogs = false }
    } else if (currentTab != MaxiNavTab.HOME) {
        BackHandler { currentTab = MaxiNavTab.HOME }
    }

    val motionPrefs = remember(config.reducedMotion, config.hapticFeedbackEnabled) {
        MotionPrefs(
            reducedMotion = config.reducedMotion,
            hapticsEnabled = config.hapticFeedbackEnabled
        )
    }

    val activeRoute = when {
        showSelfTest -> "SELF_TEST"
        showLogs -> "LOGS"
        currentTab == MaxiNavTab.SETTINGS -> "SETTINGS"
        else -> "HOME"
    }

    CompositionLocalProvider(LocalMotionPrefs provides motionPrefs) {
        PastelBackdrop(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = activeRoute,
                    transitionSpec = {
                        if (motionPrefs.reducedMotion) {
                            fadeIn(tween(160)) togetherWith fadeOut(tween(130))
                        } else {
                            val forward = routeRank(targetState) >= routeRank(initialState)
                            val inOffset: (Int) -> Int = { if (forward) it / 14 else -it / 14 }
                            val outOffset: (Int) -> Int = { if (forward) -it / 16 else it / 16 }
                            (fadeIn(tween(200)) + slideInHorizontally(tween(220), initialOffsetX = inOffset)) togetherWith
                                (fadeOut(tween(150)) + slideOutHorizontally(tween(180), targetOffsetX = outOffset))
                        }
                    },
                    label = "maxi_screen_transition"
                ) { route ->
                    when (route) {
                        "SELF_TEST" -> SelfTestScreen(
                            checks = selfTestChecks,
                            manualChecklist = manualChecklist,
                            isRunning = selfTestRunning,
                            geminiTestRunning = geminiTestRunning,
                            serviceTestRunning = serviceTestRunning,
                            feedbackMessage = selfTestFeedback,
                            reportTextProvider = viewModel::buildSelfTestReportText,
                            onRunAllChecks = viewModel::runSelfTest,
                            onRunGeminiTest = viewModel::runGeminiSelfTest,
                            onRunServiceTest = viewModel::runServiceToggleSelfTest,
                            onFixAction = ::handleSelfTestFix,
                            onToggleManualCheck = viewModel::toggleManualCheck,
                            onDismissFeedback = viewModel::clearSelfTestFeedback,
                            onBack = { showSelfTest = false }
                        )

                        "LOGS" -> LogsScreen(
                            logs = logs,
                            selectedFilter = logFilter,
                            onSelectFilter = viewModel::setLogFilter,
                            onClearLogs = viewModel::clearLogs,
                            onBack = { showLogs = false }
                        )

                        "SETTINGS" -> SettingsScreen(
                            config = config,
                            modelInfo = modelInfo,
                            downloadState = downloadState,
                            permissions = permissions,
                            feedbackMessage = feedback,
                            testingApi = testingApi,
                            onSaveKeys = viewModel::saveApiKeys,
                            onTestGemini = viewModel::testGemini,
                            onTestAzure = viewModel::testAzure,
                            onToggleWakeWord = ::handleToggleWakeWord,
                            onToggleOverlay = ::handleToggleOverlay,
                            onSelectMaxiStyle = viewModel::setMaxiStyle,
                            onToggleHaptics = viewModel::setHapticFeedbackEnabled,
                            onToggleReducedMotion = viewModel::setReducedMotion,
                            onDownloadModel = viewModel::downloadKwsModel,
                            onRegenerateKeywords = viewModel::regenerateKeywords,
                            onRequestPermission = ::requestPermissionWithReason,
                            onOpenAccessibilitySettings = ::openAccessibilitySettings,
                            batteryOptimizationIgnored = batteryOptimizationIgnored,
                            onOpenBatterySettings = ::openBatterySettings,
                            onDismissFeedback = viewModel::clearFeedback,
                            onOpenSelfTest = { showSelfTest = true },
                            onOpenLogs = { showLogs = true }
                        )

                        else -> HomeScreen(
                            status = status,
                            messages = messages,
                            geminiConfigured = config.geminiApiKey.isNotBlank(),
                            geminiModel = config.geminiModel,
                            wakeWordEnabled = config.wakeWordEnabled,
                            overlayEnabled = config.overlayEnabled,
                            modelReady = modelInfo.isReady,
                            accessibilityEnabled = permissions.accessibilityGranted,
                            screenModeState = screenModeState,
                            expressionState = expressionState,
                            imeVisible = imeVisible,
                            onMicClick = {
                                viewModel.onMicButtonPressed(
                                    hasMicPermission = permissions.micGranted,
                                    requestMicPermission = { requestPermissionWithReason("MIC") }
                                )
                            },
                            onMascotTap = {
                                viewModel.onHomeMascotTapped(
                                    hasMicPermission = permissions.micGranted,
                                    requestMicPermission = { requestPermissionWithReason("MIC") }
                                )
                            },
                            onScreenDekhoClick = viewModel::onScreenDekhoPressed,
                            onRegenerateYoutubeReply = viewModel::onRegenerateYoutubeReply,
                            onDismissScreenMode = viewModel::dismissScreenModeState,
                            onToggleOverlay = ::handleToggleOverlay,
                            onOpenSettings = { currentTab = MaxiNavTab.SETTINGS },
                            onOpenSelfTest = { showSelfTest = true },
                            onSendText = viewModel::sendTypedMessage,
                            onClearChat = viewModel::clearChat
                        )
                    }
                }

                // Floating white pill bottom bar (only Home & Settings; hidden on Logs/Self-Test/keyboard)
                if (!showSelfTest && !showLogs && !imeVisible) {
                    FloatingPillBottomBar(
                        currentTab = currentTab,
                        onSelectTab = { currentTab = it },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
    }

    rationalePrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = {
                pendingToggleAfterPermission = null
                rationalePrompt = null
            },
            shape = RoundedCornerShape(28.dp),
            containerColor = CardWhite,
            titleContentColor = InkBlack,
            textContentColor = InkMuted,
            title = { Text(prompt.title, fontWeight = FontWeight.SemiBold) },
            text = { Text(prompt.reason) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val key = prompt.key
                        rationalePrompt = null
                        proceedPermission(key)
                    }
                ) {
                    Text("Allow", color = AccentOrange, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingToggleAfterPermission = null
                        rationalePrompt = null
                    }
                ) {
                    Text("Cancel", color = InkMuted)
                }
            }
        )
    }
}

private fun routeRank(route: String): Int = when (route) {
    "HOME" -> 0
    "SETTINGS" -> 1
    "LOGS" -> 2
    "SELF_TEST" -> 3
    else -> 0
}
