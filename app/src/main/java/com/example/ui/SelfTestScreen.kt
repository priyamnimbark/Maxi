package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.brain.ManualCheckItem
import com.example.brain.SelfTestCheckItem
import com.example.brain.SelfTestFixAction
import com.example.brain.SelfTestStatus
import com.example.ui.components.BlackPillButton
import com.example.ui.components.CheckPopIcon
import com.example.ui.components.MaxiCard
import com.example.ui.components.SoftShakeContainer
import com.example.ui.components.StaggeredEntry
import com.example.ui.components.maxiPressBounce
import com.example.ui.theme.AccentOrange
import com.example.ui.theme.AccentOrangeSoft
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
import com.example.ui.theme.OnInkWhite
import com.example.ui.theme.SoftMintSurface
import com.example.ui.theme.SoftWarmSurface

@Composable
fun SelfTestScreen(
    checks: List<SelfTestCheckItem>,
    manualChecklist: List<ManualCheckItem>,
    isRunning: Boolean,
    geminiTestRunning: Boolean,
    serviceTestRunning: Boolean,
    feedbackMessage: String?,
    reportTextProvider: () -> String,
    onRunAllChecks: () -> Unit,
    onRunGeminiTest: () -> Unit,
    onRunServiceTest: () -> Unit,
    onFixAction: (SelfTestFixAction) -> Unit,
    onToggleManualCheck: (String, Boolean) -> Unit,
    onDismissFeedback: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showServiceConfirmDialog by remember { mutableStateOf(false) }
    var localCopiedNotice by remember { mutableStateOf<String?>(null) }

    val passCount = remember(checks) { checks.count { it.status == SelfTestStatus.PASS } }
    val failCount = remember(checks) { checks.count { it.status == SelfTestStatus.FAIL } }
    val manualCount = remember(checks) { checks.count { it.status == SelfTestStatus.MANUAL_CHECK } }
    val notTestedCount = remember(checks) { checks.count { it.status == SelfTestStatus.NOT_TESTED } }
    val tickedManual = remember(manualChecklist) { manualChecklist.count { it.checked } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val backInteraction = remember { MutableInteractionSource() }
            IconButton(
                onClick = onBack,
                interactionSource = backInteraction,
                modifier = Modifier
                    .maxiPressBounce(backInteraction)
                    .testTag("self_test_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = InkBlack
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Self-Test",
                    style = MaterialTheme.typography.headlineSmall,
                    color = InkBlack
                )
                Text(
                    text = "Real-phone health check · zero fake pass",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )
            }
            val refreshInteraction = remember { MutableInteractionSource() }
            IconButton(
                onClick = onRunAllChecks,
                enabled = !isRunning && !geminiTestRunning && !serviceTestRunning,
                interactionSource = refreshInteraction,
                modifier = Modifier
                    .maxiPressBounce(
                        refreshInteraction,
                        enabled = !isRunning && !geminiTestRunning && !serviceTestRunning
                    )
                    .testTag("self_test_refresh_icon")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = "Re-run checks",
                    tint = InkBlack
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Summary card
            item(key = "summary") {
                MaxiCard(
                    cornerRadius = 28.dp,
                    containerColor = CardWhite,
                    contentPadding = PaddingValues(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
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
                                imageVector = Icons.Outlined.HealthAndSafety,
                                contentDescription = null,
                                tint = InkBlack,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Health Summary",
                                style = MaterialTheme.typography.titleMedium,
                                color = InkBlack
                            )
                            Text(
                                text = "Manual checklist: $tickedManual/${manualChecklist.size} ticked",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted
                            )
                        }
                        if (isRunning || geminiTestRunning || serviceTestRunning) {
                            CircularProgressIndicator(
                                strokeWidth = 2.5.dp,
                                color = AccentOrange,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SummaryCountBox(
                            label = "PASS",
                            count = passCount,
                            bg = SoftMintSurface,
                            fg = ActiveGreenDot,
                            modifier = Modifier.weight(1f)
                        )
                        SummaryCountBox(
                            label = "FAIL",
                            count = failCount,
                            bg = ErrorPeachBg,
                            fg = ErrorDarkRed,
                            modifier = Modifier.weight(1f)
                        )
                        SummaryCountBox(
                            label = "MANUAL",
                            count = manualCount,
                            bg = AccentOrangeSoft,
                            fg = AccentOrange,
                            modifier = Modifier.weight(1f)
                        )
                        SummaryCountBox(
                            label = "PENDING",
                            count = notTestedCount,
                            bg = SoftWarmSurface,
                            fg = InkMuted,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    BlackPillButton(
                        text = if (isRunning) "Check chal raha hai..." else "Sab Check Karo",
                        icon = Icons.Rounded.PlayArrow,
                        isLoading = isRunning,
                        enabled = !geminiTestRunning && !serviceTestRunning,
                        onClick = onRunAllChecks,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("self_test_run_all_button")
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onRunGeminiTest,
                            enabled = !isRunning && !geminiTestRunning && !serviceTestRunning,
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("self_test_gemini_button")
                        ) {
                            Text(
                                text = if (geminiTestRunning) "Testing..." else "Gemini Test Karo",
                                color = InkBlack,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                val report = reportTextProvider()
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Maxi AI Self-Test Report", report))
                                localCopiedNotice = "Sanitized report copy ho gaya (no API keys, no screen text)."
                            },
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("self_test_copy_report_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = null,
                                tint = InkBlack,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Report Copy Karo",
                                color = InkBlack,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Optional feedback banner
            val bannerText = localCopiedNotice ?: feedbackMessage
            if (!bannerText.isNullOrBlank()) {
                item(key = "feedback_banner") {
                    MaxiCard(
                        cornerRadius = 20.dp,
                        containerColor = SoftWarmSurface,
                        borderColor = CardBorder,
                        contentPadding = PaddingValues(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = bannerText,
                                style = MaterialTheme.typography.bodySmall,
                                color = InkBlack,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    localCopiedNotice = null
                                    onDismissFeedback()
                                },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("OK", color = AccentOrange, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // Section label for 18 checks
            item(key = "checks_label") {
                Text(
                    text = "System Checks (${checks.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = InkBlack,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                )
            }

            itemsIndexed(checks, key = { _, it -> it.id }) { index, item ->
                StaggeredEntry(index = index.coerceAtMost(8), staggerMs = 40) {
                    SoftShakeContainer(trigger = item.status == SelfTestStatus.FAIL) {
                        SelfTestCheckCard(
                            item = item,
                            busy = isRunning ||
                                (item.id == "gemini_network" && geminiTestRunning) ||
                                (item.id == "floating_service_toggle" && serviceTestRunning),
                            onFixClick = {
                                when (item.fixAction) {
                                    SelfTestFixAction.RUN_SERVICE_TEST -> showServiceConfirmDialog = true
                                    SelfTestFixAction.RUN_GEMINI_TEST -> onRunGeminiTest()
                                    else -> onFixAction(item.fixAction)
                                }
                            }
                        )
                    }
                }
            }

            // Persistent Manual Phone Checklist
            item(key = "manual_checklist") {
                MaxiCard(
                    cornerRadius = 28.dp,
                    containerColor = CardWhite,
                    contentPadding = PaddingValues(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .testTag("self_test_manual_checklist_card")
                ) {
                    Text(
                        text = "Manual Phone Checklist",
                        style = MaterialTheme.typography.titleMedium,
                        color = InkBlack
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Real phone par try karke tick lagao. Status locally save hota hai.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    manualChecklist.forEach { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onToggleManualCheck(entry.key, !entry.checked) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = entry.checked,
                                onCheckedChange = { onToggleManualCheck(entry.key, it) },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = InkBlack,
                                    uncheckedColor = InkSubtle,
                                    checkmarkColor = OnInkWhite
                                ),
                                modifier = Modifier.testTag("manual_check_${entry.key}")
                            )
                            Text(
                                text = entry.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (entry.checked) InkMuted else InkBlack,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showServiceConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showServiceConfirmDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = CardWhite,
            titleContentColor = InkBlack,
            textContentColor = InkMuted,
            title = { Text("Floating Service Test?", fontWeight = FontWeight.SemiBold) },
            text = {
                Text("Maxi ek second ke liye floating overlay service start karke stop karegi aur uske baad aapki original setting restore kar degi. Aage badhein?")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showServiceConfirmDialog = false
                        onRunServiceTest()
                    },
                    modifier = Modifier.testTag("confirm_service_test_button")
                ) {
                    Text("Test Karo", color = AccentOrange, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showServiceConfirmDialog = false }) {
                    Text("Cancel", color = InkMuted)
                }
            }
        )
    }
}

@Composable
private fun SummaryCountBox(
    label: String,
    count: Int,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(1.dp, CardBorder.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = fg
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = InkCharcoal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SelfTestCheckCard(
    item: SelfTestCheckItem,
    busy: Boolean,
    onFixClick: () -> Unit
) {
    val (badgeBg, badgeFg, borderColor) = when (item.status) {
        SelfTestStatus.PASS -> Triple(SoftMintSurface, ActiveGreenDot, CardBorder)
        SelfTestStatus.FAIL -> Triple(ErrorPeachBg, ErrorDarkRed, ErrorPeachBorder)
        SelfTestStatus.MANUAL_CHECK -> Triple(AccentOrangeSoft, AccentOrange, CardBorder)
        SelfTestStatus.NOT_TESTED -> Triple(SoftWarmSurface, InkMuted, CardBorder)
    }

    MaxiCard(
        cornerRadius = 24.dp,
        containerColor = if (item.status == SelfTestStatus.FAIL) ErrorPeachBg.copy(alpha = 0.45f) else CardWhite,
        borderColor = borderColor,
        contentPadding = PaddingValues(15.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("self_test_card_${item.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = InkBlack,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            )
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(badgeBg)
                    .border(1.dp, badgeFg.copy(alpha = 0.25f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (item.status == SelfTestStatus.PASS) {
                    CheckPopIcon(
                        tint = ActiveGreenDot,
                        size = 13.dp,
                        contentDescription = null
                    )
                }
                Text(
                    text = item.status.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = badgeFg
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = item.reasonHinglish,
            style = MaterialTheme.typography.bodySmall,
            color = InkCharcoal
        )

        if (item.fixAction != SelfTestFixAction.NONE && !item.fixLabel.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                OutlinedButton(
                    onClick = onFixClick,
                    enabled = !busy,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("self_test_fix_${item.id}")
                ) {
                    Text(
                        text = item.fixLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (item.status == SelfTestStatus.FAIL) ErrorDarkRed else InkBlack
                    )
                }
            }
        }
    }
}
