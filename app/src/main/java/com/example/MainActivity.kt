package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.service.MaxiAccessibilityService
import com.example.ui.HomeScreen
import com.example.ui.LogsScreen
import com.example.ui.MainViewModel
import com.example.ui.PermissionStatusSnapshot
import com.example.ui.SettingsScreen
import com.example.ui.theme.AcidLime
import com.example.ui.theme.AcidLimeMuted
import com.example.ui.theme.DarkForestBg
import com.example.ui.theme.DarkForestSurface
import com.example.ui.theme.MaxiTheme
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaxiTheme {
                MaxiAppRoot()
            }
        }
    }
}

private enum class MaxiTab(val label: String) {
    HOME("Home"),
    LOGS("Logs"),
    SETTINGS("Settings")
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

    var currentTab by rememberSaveable { mutableStateOf(MaxiTab.HOME) }
    var permTick by remember { mutableIntStateOf(0) }
    var rationalePrompt by remember { mutableStateOf<PermissionRationalePrompt?>(null) }

    val config by viewModel.config.collectAsStateWithLifecycle()
    val status by viewModel.assistantStatus.collectAsStateWithLifecycle()
    val screenModeState by viewModel.screenModeState.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val logFilter by viewModel.selectedLogFilter.collectAsStateWithLifecycle()
    val modelInfo by viewModel.modelInfo.collectAsStateWithLifecycle()
    val downloadState by viewModel.downloadState.collectAsStateWithLifecycle()
    val feedback by viewModel.settingsFeedback.collectAsStateWithLifecycle()
    val testingApi by viewModel.testingApi.collectAsStateWithLifecycle()

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permTick++
        if (granted) {
            viewModel.syncServiceWithConfig()
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permTick++
        if (granted) {
            viewModel.syncServiceWithConfig()
        }
    }

    val overlayLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        permTick++
        viewModel.syncServiceWithConfig()
    }

    // Refresh permission, battery status, and model state off main thread on resume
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
                reason = "White pill mascot dusri apps ke upar dikhane aur tap-backup se voice start karne ke liye overlay permission chahiye."
            )
        }
    }

    fun proceedPermission(key: String) {
        when (key) {
            "MIC" -> micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            "NOTIF" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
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

    // Back button returns from Logs/Settings to Home
    if (currentTab != MaxiTab.HOME) {
        BackHandler { currentTab = MaxiTab.HOME }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = DarkForestBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            NavigationBar(
                containerColor = DarkForestSurface,
                tonalElevation = 0.dp,
                windowInsets = WindowInsets.navigationBars
            ) {
                MaxiTab.entries.forEach { tab ->
                    val selected = currentTab == tab
                    val icon = when (tab) {
                        MaxiTab.HOME -> if (selected) Icons.Rounded.Home else Icons.Outlined.Home
                        MaxiTab.LOGS -> if (selected) Icons.Rounded.Terminal else Icons.Outlined.Terminal
                        MaxiTab.SETTINGS -> if (selected) Icons.Rounded.Settings else Icons.Outlined.Settings
                    }
                    NavigationBarItem(
                        selected = selected,
                        onClick = { currentTab = tab },
                        icon = { Icon(imageVector = icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = AcidLime,
                            selectedTextColor = AcidLime,
                            indicatorColor = AcidLimeMuted,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        ),
                        modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }
    ) { innerPadding ->
        when (currentTab) {
            MaxiTab.HOME -> HomeScreen(
                status = status,
                messages = messages,
                wakeWordEnabled = config.wakeWordEnabled,
                modelReady = modelInfo.isReady,
                accessibilityEnabled = permissions.accessibilityGranted,
                screenModeState = screenModeState,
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
                onSendText = viewModel::sendTypedMessage,
                onClearChat = viewModel::clearChat,
                modifier = Modifier.padding(innerPadding)
            )

            MaxiTab.LOGS -> LogsScreen(
                logs = logs,
                selectedFilter = logFilter,
                onSelectFilter = viewModel::setLogFilter,
                onClearLogs = viewModel::clearLogs,
                modifier = Modifier.padding(innerPadding)
            )

            MaxiTab.SETTINGS -> SettingsScreen(
                config = config,
                modelInfo = modelInfo,
                downloadState = downloadState,
                permissions = permissions,
                feedbackMessage = feedback,
                testingApi = testingApi,
                onSaveKeys = viewModel::saveApiKeys,
                onTestGemini = viewModel::testGemini,
                onTestAzure = viewModel::testAzure,
                onToggleWakeWord = { enable ->
                    if (enable && !permissions.notificationsGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        requestPermissionWithReason("NOTIF")
                    } else if (enable && !permissions.micGranted) {
                        requestPermissionWithReason("MIC")
                    } else {
                        viewModel.setWakeWordEnabled(enable)
                    }
                },
                onToggleOverlay = { enable ->
                    if (enable && !permissions.overlayGranted) {
                        requestPermissionWithReason("OVERLAY")
                    } else {
                        viewModel.setOverlayEnabled(enable)
                    }
                },
                onDownloadModel = viewModel::downloadKwsModel,
                onRegenerateKeywords = viewModel::regenerateKeywords,
                onRequestPermission = ::requestPermissionWithReason,
                onOpenAccessibilitySettings = ::openAccessibilitySettings,
                batteryOptimizationIgnored = batteryOptimizationIgnored,
                onOpenBatterySettings = ::openBatterySettings,
                onDismissFeedback = viewModel::clearFeedback,
                modifier = Modifier.padding(innerPadding)
            )
        }
    }

    rationalePrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = { rationalePrompt = null },
            containerColor = DarkForestSurface,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text(prompt.title) },
            text = { Text(prompt.reason) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val key = prompt.key
                        rationalePrompt = null
                        proceedPermission(key)
                    }
                ) {
                    Text("Allow", color = AcidLime)
                }
            },
            dismissButton = {
                TextButton(onClick = { rationalePrompt = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}
