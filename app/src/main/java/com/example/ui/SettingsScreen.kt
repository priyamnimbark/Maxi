package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.ApiConfig
import com.example.data.KwsModelInfo
import com.example.data.ModelDownloadState
import com.example.ui.theme.AcidLime
import com.example.ui.theme.DarkForestBg
import com.example.ui.theme.DarkForestOutline
import com.example.ui.theme.DarkForestSurface
import com.example.ui.theme.DarkForestSurfaceHigh
import com.example.ui.theme.ErrorFlat
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.OnAcidLime
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import java.io.File
import java.util.Locale

data class PermissionStatusSnapshot(
    val micGranted: Boolean,
    val notificationsGranted: Boolean,
    val overlayGranted: Boolean,
    val accessibilityGranted: Boolean
)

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
    onDownloadModel: () -> Unit,
    onRegenerateKeywords: () -> Unit,
    onRequestPermission: (String) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    batteryOptimizationIgnored: Boolean,
    onOpenBatterySettings: () -> Unit,
    onDismissFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    var geminiKey by remember { mutableStateOf(config.geminiApiKey) }
    var geminiModel by remember { mutableStateOf(config.geminiModel) }
    var azureKey by remember { mutableStateOf(config.azureSpeechKey) }
    var azureRegion by remember { mutableStateOf(config.azureRegion) }
    var youtubeKey by remember { mutableStateOf(config.youtubeApiKey) }

    // Track whether the user has edited each field so config updates never overwrite typing or clears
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
            .background(DarkForestBg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary
            )
            Text(
                text = "Keys EncryptedSharedPreferences me save hoti hain.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }

        HorizontalDivider(color = DarkForestOutline, thickness = 1.dp)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (!feedbackMessage.isNullOrBlank()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(DarkForestSurfaceHigh)
                            .border(1.dp, DarkForestOutline, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = feedbackMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onDismissFeedback) {
                            Text("OK", color = AcidLime)
                        }
                    }
                }
            }

            // 1. Voice & Floating Mascot Toggles (single foreground service)
            item {
                SectionCard(title = "Assistant Service") {
                    ToggleRow(
                        title = "Wake Word (Hello Maxi)",
                        subtitle = "Offline sherpa-onnx detection, single foreground notification",
                        checked = config.wakeWordEnabled,
                        onCheckedChange = onToggleWakeWord,
                        testTag = "wake_word_switch"
                    )
                    HorizontalDivider(color = DarkForestOutline, thickness = 1.dp)
                    ToggleRow(
                        title = "Floating Pill Mascot",
                        subtitle = "Screen pe tap backup pill overlay (same service)",
                        checked = config.overlayEnabled,
                        onCheckedChange = onToggleOverlay,
                        testTag = "overlay_switch"
                    )
                }
            }

            // 2. Offline sherpa-onnx Mobile INT8 Model Download & Verification
            item {
                SectionCard(title = "Offline Wake Word Model (Mobile INT8)") {
                    Text(
                        text = "Archive: sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01-mobile.tar.bz2",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = TextSecondary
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
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { progress },
                                color = AcidLime,
                                trackColor = DarkForestOutline,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        is ModelDownloadState.Extracting -> {
                            Text(
                                text = downloadState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                color = AcidLime,
                                trackColor = DarkForestOutline,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        is ModelDownloadState.Failed -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.ErrorOutline,
                                    contentDescription = null,
                                    tint = ErrorFlat,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = downloadState.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ErrorFlat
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
                            style = MaterialTheme.typography.labelMedium,
                            color = AcidLime
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(DarkForestBg)
                                .border(1.dp, DarkForestOutline, RoundedCornerShape(8.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "method: ${modelInfo.tokenizerMethod.ifBlank { "saved" }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                            Text(
                                text = "keywords.txt: ${modelInfo.keywordsLine}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = TextPrimary
                            )
                            Text(
                                text = "enc: ${File(modelInfo.encoderFile).name}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextTertiary
                            )
                            Text(
                                text = "dec: ${File(modelInfo.decoderFile).name}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextTertiary
                            )
                            Text(
                                text = "join: ${File(modelInfo.joinerFile).name}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextTertiary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    val isBusy = downloadState is ModelDownloadState.Downloading ||
                        downloadState is ModelDownloadState.Extracting
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onDownloadModel,
                            enabled = !isBusy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AcidLime,
                                contentColor = OnAcidLime
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("download_kws_model_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (modelInfo.isReady) "Re-download" else "Download Model")
                        }
                        if (modelInfo.isReady) {
                            OutlinedButton(
                                onClick = onRegenerateKeywords,
                                enabled = !isBusy,
                                modifier = Modifier.testTag("regen_keywords_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Regenerate keywords.txt",
                                    tint = TextPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 3. Encrypted API Keys
            item {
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
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = {
                            onSaveKeys(geminiKey, geminiModel, azureKey, azureRegion, youtubeKey)
                            geminiKeyDirty = false
                            geminiModelDirty = false
                            azureKeyDirty = false
                            azureRegionDirty = false
                            youtubeKeyDirty = false
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AcidLime,
                            contentColor = OnAcidLime
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("save_keys_button")
                    ) {
                        Text("Save Keys Securely")
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onTestGemini(geminiKey, geminiModel) },
                            enabled = !testingApi && geminiKey.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("test_gemini_button")
                        ) {
                            Text("Test Gemini", color = TextPrimary)
                        }
                        OutlinedButton(
                            onClick = { onTestAzure(azureKey, azureRegion) },
                            enabled = !testingApi && azureKey.isNotBlank() && azureRegion.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("test_azure_button")
                        ) {
                            Text("Test Swara", color = TextPrimary)
                        }
                    }
                }
            }

            // 4. Permissions Checklist (Phase 1 active; Phase 2/3 clearly marked)
            item {
                SectionCard(title = "Permissions (Phase 1)", icon = Icons.Outlined.Security) {
                    PermissionRow(
                        icon = Icons.Outlined.Mic,
                        title = "Microphone",
                        reason = "Wake word aur SpeechRecognizer (hi-IN) sunne ke liye",
                        granted = permissions.micGranted,
                        onGrantClick = { onRequestPermission("MIC") }
                    )
                    HorizontalDivider(color = DarkForestOutline, thickness = 1.dp)
                    PermissionRow(
                        icon = Icons.Outlined.Notifications,
                        title = "Notifications",
                        reason = "Single foreground service ka persistent notification dikhane ke liye",
                        granted = permissions.notificationsGranted,
                        onGrantClick = { onRequestPermission("NOTIF") }
                    )
                    HorizontalDivider(color = DarkForestOutline, thickness = 1.dp)
                    PermissionRow(
                        icon = Icons.Outlined.Widgets,
                        title = "Floating Overlay",
                        reason = "White pill mascot tap backup har app pe dikhane ke liye",
                        granted = permissions.overlayGranted,
                        onGrantClick = { onRequestPermission("OVERLAY") }
                    )
                    HorizontalDivider(color = DarkForestOutline, thickness = 1.dp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "DND Access Phase 2 me, aur Contacts / Call / Location Phase 3 me ek-ek karke maange jayenge.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary
                    )
                }
            }

            // 4b. Accessibility Service (Screen Dekho & YouTube Comment War Mode)
            item {
                SectionCard(title = "Accessibility (Screen Dekho)", icon = Icons.Outlined.Visibility) {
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
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (permissions.accessibilityGranted) AcidLime else TextPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Sirf jab aap floating Maxi pill ya \"Screen Dekho\" tap karte ho, tab current screen ka visible text padhne aur YouTube reply box bharne ke liye chahiye. Background me automatic read nahi hota, banking/UPI/wallet/password apps blocked hain, aur screen text Room ya Logs me save nahi hota.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        if (permissions.accessibilityGranted) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = "Accessibility enabled",
                                tint = AcidLime,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onOpenAccessibilitySettings,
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
                            color = TextPrimary
                        )
                    }
                }
            }

            // 5. Battery & OEM Background Survival (never auto-requested on launch)
            item {
                SectionCard(title = "Battery & Background", icon = Icons.Outlined.BatteryChargingFull) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = if (batteryOptimizationIgnored) {
                                    "Unrestricted (optimization off)"
                                } else {
                                    "Optimized (background kill risk)"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (batteryOptimizationIgnored) AcidLime else TextPrimary
                            )
                            Text(
                                text = "Wake word service background me chalne ke liye Android battery settings me Maxi AI ko Unrestricted rakho.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        if (batteryOptimizationIgnored) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = "Unrestricted",
                                tint = AcidLime,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onOpenBatterySettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_battery_settings_button")
                    ) {
                        Text(
                            text = if (batteryOptimizationIgnored) "Open Battery Settings" else "Disable Battery Optimization",
                            color = TextPrimary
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(DarkForestSurface)
            .border(1.dp, DarkForestOutline, RoundedCornerShape(12.dp))
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = TextPrimary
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = OnAcidLime,
                checkedTrackColor = AcidLime,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = DarkForestSurfaceHigh,
                uncheckedBorderColor = DarkForestOutline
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
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = if (visible) "Hide key" else "Show key",
                    tint = TextSecondary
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
            tint = TextSecondary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
            Text(text = reason, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (granted) {
            Icon(
                imageVector = Icons.Outlined.CheckCircle,
                contentDescription = "Granted",
                tint = AcidLime,
                modifier = Modifier.size(22.dp)
            )
        } else {
            TextButton(onClick = onGrantClick) {
                Text("Allow", color = AcidLime)
            }
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = AcidLime,
    unfocusedBorderColor = DarkForestOutline,
    focusedLabelColor = AcidLime,
    unfocusedLabelColor = TextSecondary,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedContainerColor = DarkForestBg,
    unfocusedContainerColor = DarkForestBg,
    cursorColor = AcidLime
)
