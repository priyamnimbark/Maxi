package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.brain.MaxiStyle
import com.example.data.ApiConfig
import com.example.data.KwsModelInfo
import com.example.data.ModelDownloadState
import com.example.ui.components.BlackPillButton
import com.example.ui.components.MaxiCard
import com.example.ui.components.StaggeredEntry
import com.example.ui.components.maxiPressBounce
import com.example.ui.components.rememberArrowShiftDp
import com.example.ui.theme.AccentOrange
import com.example.ui.theme.ActiveGreenDot
import com.example.ui.theme.CardBorder
import com.example.ui.theme.CardWhite
import com.example.ui.theme.ErrorDarkRed
import com.example.ui.theme.ErrorPeachBg
import com.example.ui.theme.ErrorPeachBorder
import com.example.ui.theme.InkBlack
import com.example.ui.theme.InkCharcoal
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkSubtle
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.OnInkWhite
import com.example.ui.theme.SoftWarmSurface
import java.io.File
import java.util.Locale

data class PermissionStatusSnapshot(
    val micGranted: Boolean,
    val notificationsGranted: Boolean,
    val overlayGranted: Boolean,
    val accessibilityGranted: Boolean
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    config: ApiConfig,
    modelInfo: KwsModelInfo,
    downloadState: ModelDownloadState,
    permissions: PermissionStatusSnapshot,
    feedbackMessage: String?,
    testingApi: Boolean,
    onSaveKeys: (String, String, String, String, String) -> Unit,
    onTestGemini: (String, String) -> Unit,
    onTestAzure: (String, String) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onToggleOverlay: (Boolean) -> Unit,
    onSelectMaxiStyle: (String) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onToggleReducedMotion: (Boolean) -> Unit,
    onDownloadModel: () -> Unit,
    onRegenerateKeywords: () -> Unit,
    onRequestPermission: (String) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    batteryOptimizationIgnored: Boolean,
    onOpenBatterySettings: () -> Unit,
    onDismissFeedback: () -> Unit,
    onOpenSelfTest: () -> Unit,
    onOpenLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    var geminiKey by remember { mutableStateOf(config.geminiApiKey) }
    var geminiModel by remember { mutableStateOf(config.geminiModel) }
    var azureKey by remember { mutableStateOf(config.azureSpeechKey) }
    var azureRegion by remember { mutableStateOf(config.azureRegion) }
    var youtubeKey by remember { mutableStateOf(config.youtubeApiKey) }

    // Preserve dirty tracking so typing/clearing is never overwritten by config emissions
    var geminiKeyDirty by remember { mutableStateOf(false) }
    var geminiModelDirty by remember { mutableStateOf(false) }
    var azureKeyDirty by remember { mutableStateOf(false) }
    var azureRegionDirty by remember { mutableStateOf(false) }
    var youtubeKeyDirty by remember { mutableStateOf(false) }

    LaunchedEffect(
        config.geminiApiKey,
        config.geminiModel,
        config.azureSpeechKey,
        config.azureRegion,
        config.youtubeApiKey
    ) {
        if (!geminiKeyDirty) geminiKey = config.geminiApiKey
        if (!geminiModelDirty) geminiModel = config.geminiModel
        if (!azureKeyDirty) azureKey = config.azureSpeechKey
        if (!azureRegionDirty) azureRegion = config.azureRegion
        if (!youtubeKeyDirty) youtubeKey = config.youtubeApiKey
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                color = InkBlack
            )
            Text(
                text = "Keys EncryptedSharedPreferences me safe save hoti hain.",
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 4.dp,
                bottom = 112.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (!feedbackMessage.isNullOrBlank()) {
                item {
                    val isErr = feedbackMessage.contains("error", ignoreCase = true) ||
                        feedbackMessage.contains("fail", ignoreCase = true)
                    MaxiCard(
                        cornerRadius = 22.dp,
                        containerColor = if (isErr) ErrorPeachBg else CardWhite,
                        borderColor = if (isErr) ErrorPeachBorder else CardBorder,
                        contentPadding = PaddingValues(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = feedbackMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isErr) ErrorDarkRed else InkBlack,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onDismissFeedback,
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("OK", color = AccentOrange, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // Self-Test entry card
            item {
                StaggeredEntry(index = 0) {
                    SectionCard(title = "Self-Test", icon = Icons.Outlined.HealthAndSafety) {
                        Text(
                            text = "Real-phone health check: Gemini, Mic, STT, TTS, Wake Word, Overlay, Accessibility aur 12 apps dry-run verify karo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        BlackPillButton(
                            text = "Sab Check Karo",
                            icon = Icons.Outlined.HealthAndSafety,
                            onClick = onOpenSelfTest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_self_test_button")
                        )
                    }
                }
            }

            // 1. API Keys Card
            item {
                StaggeredEntry(index = 1) {
                SectionCard(title = "API Keys", icon = Icons.Outlined.Key) {
                    SecretKeyField(
                        label = "Gemini API Key",
                        value = geminiKey,
                        onValueChange = {
                            geminiKey = it
                            geminiKeyDirty = true
                        },
                        testTag = "gemini_key_input"
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = geminiModel,
                        onValueChange = {
                            geminiModel = it
                            geminiModelDirty = true
                        },
                        label = { Text("Gemini Model String") },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        colors = fieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gemini_model_input")
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    SecretKeyField(
                        label = "Azure Speech API Key",
                        value = azureKey,
                        onValueChange = {
                            azureKey = it
                            azureKeyDirty = true
                        },
                        testTag = "azure_key_input"
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = azureRegion,
                        onValueChange = {
                            azureRegion = it
                            azureRegionDirty = true
                        },
                        label = { Text("Azure Region (e.g. centralindia)") },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        colors = fieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("azure_region_input")
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    SecretKeyField(
                        label = "YouTube Data API Key (Phase 2)",
                        value = youtubeKey,
                        onValueChange = {
                            youtubeKey = it
                            youtubeKeyDirty = true
                        },
                        testTag = "youtube_key_input"
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    BlackPillButton(
                        text = "Save Keys Securely",
                        onClick = {
                            onSaveKeys(geminiKey, geminiModel, azureKey, azureRegion, youtubeKey)
                            geminiKeyDirty = false
                            geminiModelDirty = false
                            azureKeyDirty = false
                            azureRegionDirty = false
                            youtubeKeyDirty = false
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("save_keys_button")
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onTestGemini(geminiKey, geminiModel) },
                            enabled = !testingApi && geminiKey.isNotBlank(),
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("test_gemini_button")
                        ) {
                            Text("Test Gemini", color = InkBlack)
                        }
                        OutlinedButton(
                            onClick = { onTestAzure(azureKey, azureRegion) },
                            enabled = !testingApi && azureKey.isNotBlank() && azureRegion.isNotBlank(),
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("test_azure_button")
                        ) {
                            Text("Test Swara", color = InkBlack)
                        }
                    }
                }
                }
            }

            // 2. Voice Card (Mic, Notifications, Battery Survival)
            item {
                StaggeredEntry(index = 2) {
                SectionCard(title = "Voice", icon = Icons.Outlined.RecordVoiceOver) {
                    Text(
                        text = "Primary voice Azure hi-IN-SwaraNeural hai; key missing ya error pe Android hi-IN TTS automatic chalta hai.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    PermissionRow(
                        icon = Icons.Outlined.Mic,
                        title = "Microphone",
                        reason = "Wake word aur SpeechRecognizer (hi-IN) sunne ke liye",
                        granted = permissions.micGranted,
                        onGrantClick = { onRequestPermission("MIC") }
                    )
                    HorizontalDivider(color = CardBorder, thickness = 1.dp)
                    PermissionRow(
                        icon = Icons.Outlined.Notifications,
                        title = "Notifications",
                        reason = "Single foreground service ka persistent notification dikhane ke liye",
                        granted = permissions.notificationsGranted,
                        onGrantClick = { onRequestPermission("NOTIF") }
                    )
                    HorizontalDivider(color = CardBorder, thickness = 1.dp)
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.BatteryChargingFull,
                                    contentDescription = null,
                                    tint = if (batteryOptimizationIgnored) ActiveGreenDot else InkMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (batteryOptimizationIgnored) {
                                        "Battery Unrestricted"
                                    } else {
                                        "Battery Optimized"
                                    },
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = InkBlack
                                )
                            }
                            Text(
                                text = "Wake word background me chalne ke liye battery optimization off rakho.",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted
                            )
                        }
                        if (batteryOptimizationIgnored) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = "Unrestricted",
                                tint = ActiveGreenDot,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onOpenBatterySettings,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_battery_settings_button")
                    ) {
                        Text(
                            text = if (batteryOptimizationIgnored) {
                                "Open Battery Settings"
                            } else {
                                "Disable Battery Optimization"
                            },
                            color = InkBlack
                        )
                    }
                }
                }
            }

            // 3. Wake Word Card
            item {
                StaggeredEntry(index = 3) {
                SectionCard(title = "Wake Word", icon = Icons.Outlined.Mic) {
                    ToggleRow(
                        title = "Wake Word (Hello Maxi)",
                        subtitle = "Offline sherpa-onnx detection, single foreground notification",
                        checked = config.wakeWordEnabled,
                        onCheckedChange = onToggleWakeWord,
                        testTag = "wake_word_switch"
                    )
                    Text(
                        text = when {
                            config.wakeWordEnabled && modelInfo.isReady -> "Status: Active aur model ready hai."
                            config.wakeWordEnabled -> "Status: Model missing hai — neeche Model card se download karo."
                            else -> "Status: Band hai. Tap button backup hamesha available hai."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (config.wakeWordEnabled && !modelInfo.isReady) ErrorDarkRed else InkMuted
                    )
                }
                }
            }

            // 4. Floating Mascot Card
            item {
                StaggeredEntry(index = 4) {
                SectionCard(title = "Floating Mascot", icon = Icons.Outlined.Widgets) {
                    ToggleRow(
                        title = "Floating Maxi Mascot",
                        subtitle = "Tap = Screen Dekho / YouTube, Long-press = voice (same service)",
                        checked = config.overlayEnabled,
                        onCheckedChange = onToggleOverlay,
                        testTag = "overlay_switch"
                    )
                    HorizontalDivider(color = CardBorder, thickness = 1.dp)
                    PermissionRow(
                        icon = Icons.Outlined.Security,
                        title = "Floating Overlay Permission",
                        reason = "Floating Maxi mascot har app ke upar dikhane ke liye",
                        granted = permissions.overlayGranted,
                        onGrantClick = { onRequestPermission("OVERLAY") }
                    )
                }
                }
            }

            // 5. Accessibility Card
            item {
                StaggeredEntry(index = 5) {
                SectionCard(title = "Accessibility", icon = Icons.Outlined.Visibility) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        ) {
                            Text(
                                text = if (permissions.accessibilityGranted) {
                                    "Accessibility ON"
                                } else {
                                    "Accessibility OFF"
                                },
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (permissions.accessibilityGranted) AccentOrange else InkBlack
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Sirf jab aap floating Maxi ya \"Screen Dekho\" tap karte ho, tab current screen padhne aur YouTube reply box bharne ke liye chahiye. Background me automatic read nahi hota, banking/UPI/wallet/password apps blocked hain, aur text/screenshot save nahi hota.",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted
                            )
                        }
                        if (permissions.accessibilityGranted) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = "Accessibility enabled",
                                tint = ActiveGreenDot,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onOpenAccessibilitySettings,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_accessibility_settings_button")
                    ) {
                        Text(
                            text = if (permissions.accessibilityGranted) {
                                "Open Accessibility Settings"
                            } else {
                                "Enable Accessibility Service"
                            },
                            color = InkBlack
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "DND Access Phase 2 me, aur Contacts / Call / Location Phase 3 me maange jayenge.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSubtle
                    )
                }
                }
            }

            // 6. Maxi Style Card
            item {
                StaggeredEntry(index = 6) {
                val selectedStyle = MaxiStyle.fromString(config.maxiStyle)
                SectionCard(title = "Maxi Style") {
                    Text(
                        text = "Auto mode conversation ke hisaab se tone aur expression badalta hai. Voice se 'formal mein baat karo' ya 'normal ho jao' bhi bol sakte ho.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MaxiStyle.selectableModes.forEach { mode ->
                            val isSelected = selectedStyle == mode
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(CircleShape)
                                    .background(if (isSelected) InkBlack else SoftWarmSurface)
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) InkBlack else CardBorder,
                                        shape = CircleShape
                                    )
                                    .clickable { onSelectMaxiStyle(mode.name) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                    .testTag("maxi_style_${mode.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.displayLabel,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (isSelected) OnInkWhite else InkBlack
                                )
                            }
                        }
                    }
                }
                }
            }

            // 7. Model Card (Offline sherpa-onnx Mobile INT8)
            item {
                StaggeredEntry(index = 7) {
                SectionCard(title = "Model", icon = Icons.Outlined.Download) {
                    Text(
                        text = "sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01-mobile.tar.bz2",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = InkMuted
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    when (downloadState) {
                        is ModelDownloadState.Downloading -> {
                            val progress = if (downloadState.totalMb > 0f) {
                                (downloadState.progressPercent / 100f).coerceIn(0f, 1f)
                            } else 0f
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Downloading... %d%% (%.1f / %.1f MB)",
                                    downloadState.progressPercent,
                                    downloadState.downloadedMb,
                                    downloadState.totalMb
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = InkBlack
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { progress },
                                color = AccentOrange,
                                trackColor = CardBorder,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape)
                            )
                        }
                        is ModelDownloadState.Extracting -> {
                            Text(
                                text = downloadState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = InkBlack
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                color = AccentOrange,
                                trackColor = CardBorder,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape)
                            )
                        }
                        is ModelDownloadState.Failed -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(ErrorPeachBg)
                                    .padding(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ErrorOutline,
                                    contentDescription = null,
                                    tint = ErrorDarkRed,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = downloadState.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ErrorDarkRed
                                )
                            }
                        }
                        else -> Unit
                    }

                    if (modelInfo.isReady) {
                        Spacer(modifier = Modifier.height(8.dp))
                        val sizeMb = modelInfo.totalSizeBytes / (1024f * 1024f)
                        Text(
                            text = String.format(Locale.US, "Ready (%.1f MB)", sizeMb),
                            style = MaterialTheme.typography.labelLarge,
                            color = ActiveGreenDot
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(SoftWarmSurface)
                                .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "method: ${modelInfo.tokenizerMethod.ifBlank { "saved" }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkCharcoal
                            )
                            Text(
                                text = "keywords.txt: ${modelInfo.keywordsLine}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = InkBlack
                            )
                            Text(
                                text = "enc: ${File(modelInfo.encoderFile).name}",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkMuted
                            )
                            Text(
                                text = "dec: ${File(modelInfo.decoderFile).name}",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkMuted
                            )
                            Text(
                                text = "join: ${File(modelInfo.joinerFile).name}",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkMuted
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    val isBusy = downloadState is ModelDownloadState.Downloading ||
                        downloadState is ModelDownloadState.Extracting
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BlackPillButton(
                            text = if (modelInfo.isReady) "Re-download" else "Download Model",
                            icon = Icons.Outlined.Download,
                            enabled = !isBusy,
                            onClick = onDownloadModel,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("download_kws_model_button")
                        )
                        if (modelInfo.isReady) {
                            OutlinedButton(
                                onClick = onRegenerateKeywords,
                                enabled = !isBusy,
                                shape = CircleShape,
                                modifier = Modifier
                                    .height(52.dp)
                                    .testTag("regen_keywords_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Regenerate keywords.txt",
                                    tint = InkBlack,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                }
            }

            // 8. Motion & Haptics Card
            item {
                SectionCard(title = "Motion & Feedback", icon = Icons.Outlined.Tune) {
                    ToggleRow(
                        title = "Haptic Feedback",
                        subtitle = "Main buttons aur tab switch par bahut halka vibration feel",
                        checked = config.hapticFeedbackEnabled,
                        onCheckedChange = onToggleHaptics,
                        testTag = "haptic_feedback_switch"
                    )
                    HorizontalDivider(color = CardBorder, thickness = 1.dp)
                    ToggleRow(
                        title = "Motion Kam Karo",
                        subtitle = "Bounce aur mascot float band, sirf soft fade animations rahengi",
                        checked = config.reducedMotion,
                        onCheckedChange = onToggleReducedMotion,
                        testTag = "reduced_motion_switch"
                    )
                }
            }

            // 9. Developer Section (Logs moved here from bottom bar)
            item {
                val logsInteraction = remember { MutableInteractionSource() }
                val arrowShift = rememberArrowShiftDp(logsInteraction)
                SectionCard(title = "Developer", icon = Icons.Outlined.Terminal) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .maxiPressBounce(logsInteraction, withHaptic = true)
                            .clickable(
                                interactionSource = logsInteraction,
                                indication = null,
                                onClick = onOpenLogs
                            )
                            .padding(vertical = 8.dp)
                            .testTag("settings_open_logs_row"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(SoftWarmSurface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Terminal,
                                contentDescription = null,
                                tint = InkBlack,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Logs",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = InkBlack
                            )
                            Text(
                                text = "App ki technical history",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Open Logs",
                            tint = InkMuted,
                            modifier = Modifier
                                .size(22.dp)
                                .offset(x = arrowShift)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    icon: ImageVector? = null,
    content: @Composable () -> Unit
) {
    MaxiCard(
        cornerRadius = 28.dp,
        containerColor = CardWhite,
        contentPadding = PaddingValues(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(SoftWarmSurface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = InkBlack,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = InkBlack
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    val rowInteraction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .maxiPressBounce(rowInteraction, withHaptic = true)
            .clickable(
                interactionSource = rowInteraction,
                indication = null,
                onClick = { onCheckedChange(!checked) }
            )
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = InkBlack
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = AccentOrange,
                checkedTrackColor = InkBlack,
                checkedBorderColor = InkBlack,
                uncheckedThumbColor = InkMuted,
                uncheckedTrackColor = SoftWarmSurface,
                uncheckedBorderColor = CardBorder
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SecretKeyField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    testTag: String
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = if (visible) "Hide key" else "Show key",
                    tint = InkMuted
                )
            }
        },
        colors = fieldColors(),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    )
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    reason: String,
    granted: Boolean,
    onGrantClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = InkCharcoal,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = InkBlack
            )
            Text(
                text = reason,
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (granted) {
            Icon(
                imageVector = Icons.Outlined.CheckCircle,
                contentDescription = "Granted",
                tint = ActiveGreenDot,
                modifier = Modifier.size(22.dp)
            )
        } else {
            TextButton(
                onClick = onGrantClick,
                modifier = Modifier.height(48.dp)
            ) {
                Text("Allow", color = AccentOrange, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = InkBlack,
    unfocusedBorderColor = CardBorder,
    focusedLabelColor = InkBlack,
    unfocusedLabelColor = InkMuted,
    focusedTextColor = InkBlack,
    unfocusedTextColor = InkBlack,
    focusedContainerColor = Color(0xFFFCF9F6),
    unfocusedContainerColor = Color(0xFFFCF9F6),
    cursorColor = AccentOrange
)
