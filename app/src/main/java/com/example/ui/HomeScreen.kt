package com.example.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.dp
import com.example.brain.ExpressionStyleEngine
import com.example.brain.ExpressionStyleState
import com.example.brain.ScreenModeState
import com.example.data.AssistantStatus
import com.example.data.ChatMessageEntity
import com.example.data.ChatSender
import com.example.data.TtsSource
import com.example.ui.components.BlackPillButton
import com.example.ui.components.ChatBubbleEntry
import com.example.ui.components.ListeningPulseRing
import com.example.ui.components.LocalMotionPrefs
import com.example.ui.components.MaxiCard
import com.example.ui.components.MaxiStatusChip
import com.example.ui.components.SoftShakeContainer
import com.example.ui.components.SpeakingPulseRings
import com.example.ui.components.StaggeredEntry
import com.example.ui.components.TypingDotsIndicator
import com.example.ui.components.VoiceWaveformBars
import com.example.ui.components.maxiPressBounce
import com.example.ui.components.rememberMascotIdleFloatDp
import com.example.ui.theme.AccentOrange
import com.example.ui.theme.AccentOrangeSoft
import com.example.ui.theme.ActiveGreenDot
import com.example.ui.theme.CardBorder
import com.example.ui.theme.CardShadowTint
import com.example.ui.theme.CardWhite
import com.example.ui.theme.ErrorDarkRed
import com.example.ui.theme.ErrorPeachBg
import com.example.ui.theme.ErrorPeachBorder
import com.example.ui.theme.InkBlack
import com.example.ui.theme.InkCharcoal
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkSubtle
import com.example.ui.theme.OnInkWhite
import com.example.ui.theme.PastelMint
import com.example.ui.theme.PastelPeach
import com.example.ui.theme.PastelSky
import com.example.ui.theme.SoftMintSurface
import com.example.ui.theme.SoftSkySurface
import com.example.ui.theme.SoftWarmSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    status: AssistantStatus,
    messages: List<ChatMessageEntity>,
    geminiConfigured: Boolean,
    geminiModel: String,
    wakeWordEnabled: Boolean,
    overlayEnabled: Boolean,
    modelReady: Boolean,
    accessibilityEnabled: Boolean,
    screenModeState: ScreenModeState,
    expressionState: ExpressionStyleState,
    imeVisible: Boolean,
    onMicClick: () -> Unit,
    onMascotTap: () -> Unit,
    onScreenDekhoClick: () -> Unit,
    onRegenerateYoutubeReply: () -> Unit,
    onDismissScreenMode: () -> Unit,
    onToggleOverlay: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSelfTest: () -> Unit,
    onSendText: (String) -> Unit,
    onClearChat: () -> Unit,
    modifier: Modifier = Modifier
) {
    var draftText by remember { mutableStateOf("") }
    var appCommandTipVisible by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val uiScope = rememberCoroutineScope()

    val todayKey = LocalDate.now()
    val todayLabel = remember(todayKey) {
        todayKey.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()))
    }

    var previousMessageCount by remember { mutableIntStateOf(messages.size) }
    LaunchedEffect(messages.size) {
        if (messages.size > previousMessageCount) {
            val lastIdx = listState.layoutInfo.totalItemsCount - 1
            if (lastIdx >= 0) {
                listState.animateScrollToItem(lastIdx)
            }
        }
        previousMessageCount = messages.size
    }

    val isListening = status is AssistantStatus.WakeListening || status is AssistantStatus.SttListening
    val isSttActive = status is AssistantStatus.SttListening
    val isThinking = status is AssistantStatus.Thinking
    val isSpeaking = status is AssistantStatus.Speaking
    val isBusy = isThinking || isSpeaking
    val isActiveCapture = isSttActive || isSpeaking

    val statusText = when (status) {
        is AssistantStatus.WakeListening -> "Sun rahi hu · Hello Maxi bolo"
        is AssistantStatus.SttListening -> {
            if (status.partialText.isNotBlank()) status.partialText else "Sun rahi hu..."
        }
        is AssistantStatus.Thinking -> "Soch rahi hu..."
        is AssistantStatus.Speaking -> {
            if (status.source == TtsSource.AZURE) "Bol rahi hu (Swara)" else "Bol rahi hu (Android TTS)"
        }
        is AssistantStatus.ModelMissing -> "Wake word model download karo"
        is AssistantStatus.Error -> status.message
        AssistantStatus.Idle -> {
            if (wakeWordEnabled && !modelReady) "Wake word model missing"
            else "Ready to help"
        }
    }

    val statusDotColor = when {
        status is AssistantStatus.Error -> ErrorDarkRed
        isListening -> AccentOrange
        isBusy -> ActiveGreenDot
        else -> InkMuted
    }

    val navBottomReserve = if (imeVisible) 8.dp else 94.dp

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 12.dp,
                bottom = 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Greeting Header: small "Welcome back", large Serif "Maxi AI", real date
            item(key = "header") {
                StaggeredEntry(index = 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Welcome back",
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkMuted
                            )
                            Text(
                                text = "Maxi AI",
                                style = MaterialTheme.typography.displaySmall,
                                color = InkBlack
                            )
                            Text(
                                text = todayLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = InkSubtle
                            )
                        }

                        if (messages.isNotEmpty()) {
                            val clearInteraction = remember { MutableInteractionSource() }
                            IconButton(
                                onClick = onClearChat,
                                interactionSource = clearInteraction,
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .maxiPressBounce(clearInteraction)
                                    .testTag("clear_chat_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Clear chat",
                                    tint = InkMuted,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 2. Center soft pastel arch/blob area with transparent Maxi mascot + live motion
            item(key = "hero_mascot") {
                StaggeredEntry(index = 1) {
                    SoftShakeContainer(trigger = (status as? AssistantStatus.Error)?.message) {
                        HeroMascotSection(
                            isListening = isListening,
                            isSttActive = isSttActive,
                            isThinking = isThinking,
                            isSpeaking = isSpeaking,
                            isBusy = isBusy,
                            statusText = statusText,
                            statusDotColor = statusDotColor,
                            isError = status is AssistantStatus.Error,
                            expressionState = expressionState,
                            onMascotTap = onMascotTap
                        )
                    }
                }
            }

            // 3. Primary Black Pill Button: "Maxi se baat karo" with listening pulse ring
            item(key = "primary_cta") {
                StaggeredEntry(index = 2) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSttActive) {
                            ListeningPulseRing(
                                active = true,
                                modifier = Modifier.size(width = 300.dp, height = 74.dp)
                            )
                        }
                        BlackPillButton(
                            text = if (isActiveCapture) "Ruk jao" else "Maxi se baat karo",
                            icon = if (isActiveCapture) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            containerColor = if (isActiveCapture) ErrorDarkRed else InkBlack,
                            onClick = onMicClick,
                            modifier = Modifier
                                .fillMaxWidth(0.86f)
                                .testTag("home_mic_button")
                        )
                    }
                }
            }

            // 4. Two white status cards side by side (REAL state only) + Sab Check Karo CTA
            item(key = "status_cards") {
                StaggeredEntry(index = 3) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            RealStatusCard(
                                title = "Gemini",
                                value = if (geminiConfigured) "Ready" else "Key missing",
                                subtitle = geminiModel.ifBlank { "Not set" },
                                dotColor = if (geminiConfigured) ActiveGreenDot else AccentOrange,
                                onClick = onOpenSettings,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("status_card_gemini")
                            )
                            RealStatusCard(
                                title = "Wake Word",
                                value = when {
                                    wakeWordEnabled && modelReady -> "ON · Ready"
                                    wakeWordEnabled -> "ON · No model"
                                    else -> "OFF"
                                },
                                subtitle = if (accessibilityEnabled) "Access. ON" else "Access. OFF",
                                dotColor = when {
                                    wakeWordEnabled && modelReady -> ActiveGreenDot
                                    wakeWordEnabled -> AccentOrange
                                    else -> InkMuted
                                },
                                onClick = onOpenSettings,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("status_card_wake")
                            )
                        }
                        BlackPillButton(
                            text = "Sab Check Karo",
                            icon = Icons.Outlined.HealthAndSafety,
                            onClick = onOpenSelfTest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("home_self_test_button")
                        )
                    }
                }
            }

            // 5. Four real wired Quick Action Cards (Dekho Mode, YouTube Comment, App Kholo, Floating Mascot)
            item(key = "quick_actions") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Quick Actions",
                        style = MaterialTheme.typography.titleSmall,
                        color = InkBlack,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        QuickActionCard(
                            icon = Icons.Outlined.Visibility,
                            title = "Dekho Mode",
                            subtitle = if (screenModeState.isProcessing) "Dekh rahi hu..." else "Screen samjho",
                            tintSurface = SoftSkySurface,
                            badgeActive = accessibilityEnabled,
                            onClick = onScreenDekhoClick,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("screen_dekho_button")
                        )
                        QuickActionCard(
                            icon = Icons.Outlined.Forum,
                            title = "YouTube Comment",
                            subtitle = if (!screenModeState.lastYoutubeParentComment.isNullOrBlank()) {
                                "Dusra reply bana"
                            } else {
                                "Comment reply mode"
                            },
                            tintSurface = AccentOrangeSoft,
                            badgeActive = !screenModeState.lastYoutubeReply.isNullOrBlank(),
                            onClick = {
                                if (!screenModeState.lastYoutubeParentComment.isNullOrBlank()) {
                                    onRegenerateYoutubeReply()
                                } else {
                                    onScreenDekhoClick()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("youtube_comment_action_card")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        QuickActionCard(
                            icon = Icons.Outlined.Apps,
                            title = "App Kholo",
                            subtitle = "Voice ya type se",
                            tintSurface = SoftMintSurface,
                            badgeActive = appCommandTipVisible,
                            onClick = {
                                appCommandTipVisible = true
                                uiScope.launch {
                                    delay(80)
                                    try {
                                        focusRequester.requestFocus()
                                    } catch (_: Exception) {
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("app_kholo_action_card")
                        )
                        QuickActionCard(
                            icon = Icons.Outlined.Widgets,
                            title = "Floating Mascot",
                            subtitle = if (overlayEnabled) "ON · Tap to hide" else "OFF · Tap to show",
                            tintSurface = SoftWarmSurface,
                            badgeActive = overlayEnabled,
                            onClick = { onToggleOverlay(!overlayEnabled) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("floating_mascot_action_card")
                        )
                    }

                    if (appCommandTipVisible) {
                        MaxiCard(
                            cornerRadius = 20.dp,
                            containerColor = SoftMintSurface,
                            borderColor = CardBorder,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Bolo ya type karo: \"YouTube kholo\", \"Chrome open karo\", \"यूट्यूब ओपन करो\"",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkCharcoal,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { appCommandTipVisible = false }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Hide tip",
                                        tint = InkMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 6. Transient in-memory Screen Dekho / YouTube reply card
            val hasScreenOverlayContent = screenModeState.candidateComments.isNotEmpty() ||
                !screenModeState.lastYoutubeReply.isNullOrBlank() ||
                !screenModeState.statusNote.isNullOrBlank()
            if (hasScreenOverlayContent) {
                item(key = "screen_mode_panel") {
                    ScreenModePanel(
                        state = screenModeState,
                        onRegenerate = onRegenerateYoutubeReply,
                        onDismiss = onDismissScreenMode,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // 7. Clean Chat Thread section
            if (messages.isEmpty()) {
                item(key = "empty_chat") {
                    MaxiCard(
                        cornerRadius = 26.dp,
                        containerColor = CardWhite.copy(alpha = 0.88f),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Baat shuru karo",
                            style = MaterialTheme.typography.titleSmall,
                            color = InkBlack
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Hello Maxi bolo, upar button dabao, ya neeche type karke bhejo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                    }
                }
            } else {
                item(key = "chat_label") {
                    Text(
                        text = "Conversation",
                        style = MaterialTheme.typography.titleSmall,
                        color = InkBlack,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                    )
                }
                items(messages, key = { "msg_${it.id}" }) { msg ->
                    ChatBubbleEntry {
                        ChatMessageRow(message = msg)
                    }
                }
            }

            if (isThinking) {
                item(key = "thinking_typing_dots") {
                    ChatBubbleEntry {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Start
                        ) {
                            MaxiCard(
                                cornerRadius = 22.dp,
                                containerColor = CardWhite,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Maxi soch rahi hai",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkMuted
                                    )
                                    TypingDotsIndicator(dotColor = AccentOrange)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Fixed White Floating Pill Input Bar right above Floating Pill Bottom Nav
        FloatingChatInputBar(
            value = draftText,
            onValueChange = { draftText = it },
            isActiveCapture = isActiveCapture,
            focusRequester = focusRequester,
            onMicClick = onMicClick,
            onSend = {
                if (draftText.isNotBlank()) {
                    onSendText(draftText)
                    draftText = ""
                    appCommandTipVisible = false
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .padding(horizontal = 16.dp)
                .padding(bottom = navBottomReserve)
                .then(if (imeVisible) Modifier.navigationBarsPadding() else Modifier)
        )
    }
}

@Composable
private fun HeroMascotSection(
    isListening: Boolean,
    isSttActive: Boolean,
    isThinking: Boolean,
    isSpeaking: Boolean,
    isBusy: Boolean,
    statusText: String,
    statusDotColor: Color,
    isError: Boolean,
    expressionState: ExpressionStyleState,
    onMascotTap: () -> Unit
) {
    val context = LocalContext.current
    val motionPrefs = LocalMotionPrefs.current
    val (drawableRes, _) = remember(expressionState.expression) {
        ExpressionStyleEngine.resolveDrawableRes(context, expressionState.expression)
    }
    var pulseTrigger by remember { mutableStateOf(false) }
    LaunchedEffect(expressionState.expression) {
        if (!motionPrefs.reducedMotion) {
            pulseTrigger = true
            delay(150)
            pulseTrigger = false
        }
    }
    val exprScale by animateFloatAsState(
        targetValue = if (pulseTrigger && !motionPrefs.reducedMotion) 1.07f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "home_mascot_expr_scale"
    )
    val idleFloatDp = rememberMascotIdleFloatDp()
    val mascotInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Soft pastel static blob area + speaking pulse rings + gently floating transparent mascot
        Box(
            modifier = Modifier
                .size(width = 230.dp, height = 196.dp)
                .background(Color.Transparent)
                .maxiPressBounce(mascotInteraction)
                .clickable(
                    interactionSource = mascotInteraction,
                    indication = null,
                    onClick = onMascotTap
                )
                .testTag("home_mascot_pill"),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(PastelPeach.copy(alpha = 0.72f), Color.Transparent),
                        center = Offset(w * 0.62f, h * 0.44f),
                        radius = w * 0.50f
                    ),
                    radius = w * 0.50f,
                    center = Offset(w * 0.62f, h * 0.44f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(PastelMint.copy(alpha = 0.68f), Color.Transparent),
                        center = Offset(w * 0.36f, h * 0.62f),
                        radius = w * 0.46f
                    ),
                    radius = w * 0.46f,
                    center = Offset(w * 0.36f, h * 0.62f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(PastelSky.copy(alpha = 0.60f), Color.Transparent),
                        center = Offset(w * 0.44f, h * 0.28f),
                        radius = w * 0.38f
                    ),
                    radius = w * 0.38f,
                    center = Offset(w * 0.44f, h * 0.28f)
                )
            }

            // Soft pastel pulse rings ONLY while Maxi is speaking
            SpeakingPulseRings(
                isSpeaking = isSpeaking,
                modifier = Modifier.fillMaxSize()
            )

            Image(
                painter = painterResource(id = drawableRes),
                contentDescription = "Maxi mascot (${expressionState.badgeText})",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .height(184.dp)
                    .offset(y = idleFloatDp)
                    .background(Color.Transparent)
                    .graphicsLayer {
                        scaleX = exprScale
                        scaleY = exprScale
                    }
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Live expression/style pill directly from real state
        MaxiStatusChip(
            label = "${expressionState.activeStyle.displayLabel} mode · ${expressionState.expression.displayLabel}",
            dotColor = if (isListening || isBusy || expressionState.manualOverrideStyle != null) {
                AccentOrange
            } else {
                InkBlack
            },
            modifier = Modifier.testTag("home_expression_badge")
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 16.dp)
        ) {
            if (isSttActive) {
                VoiceWaveformBars(color = AccentOrange)
                Spacer(modifier = Modifier.width(8.dp))
            } else if (isThinking) {
                TypingDotsIndicator(dotColor = AccentOrange, dotSize = 5.dp)
                Spacer(modifier = Modifier.width(8.dp))
            } else {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusDotColor)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) ErrorDarkRed else InkCharcoal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun RealStatusCard(
    title: String,
    value: String,
    subtitle: String,
    dotColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    MaxiCard(
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(14.dp),
        modifier = modifier
            .maxiPressBounce(interactionSource, withHaptic = true)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = InkMuted
            )
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = InkBlack,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = InkSubtle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun QuickActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tintSurface: Color,
    badgeActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    MaxiCard(
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(14.dp),
        modifier = modifier
            .maxiPressBounce(interactionSource, withHaptic = true)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(tintSurface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = InkBlack,
                    modifier = Modifier.size(20.dp)
                )
            }
            if (badgeActive) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(AccentOrange)
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = InkBlack,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = InkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ChatMessageRow(message: ChatMessageEntity) {
    val isMaxi = message.sender == ChatSender.MAXI.name
    val context = LocalContext.current
    val (avatarRes, _) = remember {
        ExpressionStyleEngine.resolveDrawableRes(context, com.example.brain.MaxiExpression.NEUTRAL)
    }
    val timeStr = remember(message.timestamp) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestamp))
    }

    if (isMaxi) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.Start
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(SoftSkySurface)
                    .border(1.dp, CardBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = avatarRes),
                    contentDescription = "Maxi avatar",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(30.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            MaxiCard(
                cornerRadius = 22.dp,
                containerColor = CardWhite,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier.widthIn(max = 280.dp)
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkBlack
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (message.ttsSource != TtsSource.NONE.name) {
                        Text(
                            text = if (message.ttsSource == TtsSource.AZURE.name) "Swara" else "Android TTS",
                            style = MaterialTheme.typography.labelSmall,
                            color = AccentOrange
                        )
                    }
                    Text(
                        text = timeStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSubtle
                    )
                }
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.End
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = InkBlack,
                modifier = Modifier
                    .widthIn(max = 280.dp)
                    .shadow(
                        elevation = 4.dp,
                        shape = RoundedCornerShape(22.dp),
                        ambientColor = CardShadowTint,
                        spotColor = CardShadowTint
                    )
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnInkWhite,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
                )
            }
            Text(
                text = timeStr,
                style = MaterialTheme.typography.labelSmall,
                color = InkSubtle,
                modifier = Modifier.padding(top = 3.dp, end = 6.dp)
            )
        }
    }
}

@Composable
private fun FloatingChatInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    isActiveCapture: Boolean,
    focusRequester: FocusRequester,
    onMicClick: () -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .shadow(
                elevation = 10.dp,
                shape = CircleShape,
                ambientColor = CardShadowTint,
                spotColor = CardShadowTint
            )
            .clip(CircleShape)
            .background(CardWhite)
            .border(1.dp, CardBorder, CircleShape)
            .padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = "Type karo Hinglish me...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSubtle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = InkBlack),
                cursorBrush = SolidColor(AccentOrange),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .testTag("chat_text_input")
            )
        }

        val micInteraction = remember { MutableInteractionSource() }
        IconButton(
            onClick = onMicClick,
            interactionSource = micInteraction,
            modifier = Modifier
                .maxiPressBounce(micInteraction, withHaptic = true)
                .testTag("input_bar_mic_button")
        ) {
            Icon(
                imageVector = if (isActiveCapture) Icons.Rounded.Stop else Icons.Rounded.Mic,
                contentDescription = if (isActiveCapture) "Stop listening" else "Voice input",
                tint = if (isActiveCapture) ErrorDarkRed else InkCharcoal,
                modifier = Modifier.size(22.dp)
            )
        }

        val sendEnabled = value.isNotBlank()
        val sendInteraction = remember { MutableInteractionSource() }
        Surface(
            onClick = onSend,
            enabled = sendEnabled,
            interactionSource = sendInteraction,
            shape = CircleShape,
            color = if (sendEnabled) InkBlack else InkBlack.copy(alpha = 0.25f),
            modifier = Modifier
                .size(48.dp)
                .maxiPressBounce(sendInteraction, enabled = sendEnabled, withHaptic = true)
                .testTag("chat_send_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Send,
                    contentDescription = "Send message",
                    tint = OnInkWhite,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun ScreenModePanel(
    state: ScreenModeState,
    onRegenerate: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    MaxiCard(
        cornerRadius = 24.dp,
        containerColor = if (state.statusNote?.contains("private", ignoreCase = true) == true) {
            ErrorPeachBg
        } else {
            CardWhite
        },
        borderColor = if (state.statusNote?.contains("private", ignoreCase = true) == true) {
            ErrorPeachBorder
        } else {
            CardBorder
        },
        contentPadding = PaddingValues(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 12.dp),
        modifier = modifier.testTag("screen_mode_panel")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = when {
                    state.candidateComments.isNotEmpty() -> "Candidate Comments"
                    !state.lastYoutubeReply.isNullOrBlank() -> {
                        val lang = state.lastYoutubeReplyLanguage ?: "Hinglish"
                        val emotion = state.lastYoutubeEmotion ?: "neutral"
                        "YouTube Reply ($lang · $emotion)"
                    }
                    else -> "Screen Dekho"
                },
                style = MaterialTheme.typography.titleSmall,
                color = AccentOrange,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dismiss_screen_mode_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss screen mode panel",
                    tint = InkMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (!state.statusNote.isNullOrBlank()) {
            Text(
                text = state.statusNote,
                style = MaterialTheme.typography.bodySmall,
                color = InkCharcoal,
                modifier = Modifier.padding(end = 10.dp)
            )
        }

        if (state.candidateComments.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            state.candidateComments.forEachIndexed { idx, comment ->
                Text(
                    text = "${idx + 1}. $comment",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkBlack,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 10.dp, bottom = 4.dp)
                )
            }
        } else if (!state.lastYoutubeReply.isNullOrBlank()) {
            if (!state.lastYoutubeMeaning.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Matlab: ${state.lastYoutubeMeaning}",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted,
                    modifier = Modifier.padding(end = 10.dp)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = state.lastYoutubeReply,
                style = MaterialTheme.typography.bodyMedium,
                color = InkBlack,
                modifier = Modifier.padding(end = 10.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 6.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onRegenerate,
                    enabled = !state.isProcessing,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("regenerate_youtube_reply_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = InkBlack,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Dusra bana",
                        color = InkBlack,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}
