package com.example.ui

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.brain.ScreenModeState
import com.example.data.AssistantStatus
import com.example.data.ChatMessageEntity
import com.example.data.ChatSender
import com.example.data.TtsSource
import com.example.ui.theme.AcidLime
import com.example.ui.theme.DarkForestBg
import com.example.ui.theme.DarkForestOutline
import com.example.ui.theme.DarkForestSurface
import com.example.ui.theme.DarkForestSurfaceHigh
import com.example.ui.theme.ErrorFlat
import com.example.ui.theme.OnAcidLime
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WarningFlat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Home tab strictly matching the approved minimalist spec:
 * - Compact white pill mascot at top (tap backup)
 * - Single-line status below mascot with solid Acid Lime dot when listening
 * - Clean text-only chat thread (user right, Maxi left, no big cards)
 * - Fixed bottom mic bar: big Acid Lime mic button in center + compact keyboard toggle on side
 * - No waveform bars, no gradients, no emoji icons
 */
@Composable
fun HomeScreen(
    status: AssistantStatus,
    messages: List<ChatMessageEntity>,
    wakeWordEnabled: Boolean,
    modelReady: Boolean,
    accessibilityEnabled: Boolean,
    screenModeState: ScreenModeState,
    onMicClick: () -> Unit,
    onMascotTap: () -> Unit,
    onScreenDekhoClick: () -> Unit,
    onRegenerateYoutubeReply: () -> Unit,
    onDismissScreenMode: () -> Unit,
    onSendText: (String) -> Unit,
    onClearChat: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showTypeBar by remember { mutableStateOf(false) }
    var draftText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val isListening = status is AssistantStatus.WakeListening || status is AssistantStatus.SttListening
    val isBusy = status is AssistantStatus.Thinking || status is AssistantStatus.Speaking
    val isActiveCapture = status is AssistantStatus.SttListening || status is AssistantStatus.Speaking

    val statusText = when (status) {
        is AssistantStatus.WakeListening -> "Sun rahi hu - Hello Maxi bolo"
        is AssistantStatus.SttListening -> {
            if (status.partialText.isNotBlank()) status.partialText else "Sun rahi hu..."
        }
        is AssistantStatus.Thinking -> "Soch rahi hu..."
        is AssistantStatus.Speaking -> {
            if (status.source == TtsSource.AZURE) "Bol rahi hu (Swara)" else "Bol rahi hu (Android TTS)"
        }
        is AssistantStatus.ModelMissing -> "Model download karo - Settings tab me"
        is AssistantStatus.Error -> status.message
        AssistantStatus.Idle -> {
            if (wakeWordEnabled && !modelReady) "Model download karo - Settings tab me"
            else "Wake word band hai"
        }
    }

    val statusDotColor = when {
        isListening -> AcidLime
        isBusy -> WarningFlat
        status is AssistantStatus.Error -> ErrorFlat
        else -> TextTertiary
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkForestBg),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header row: compact white pill mascot centered + subtle clear chat icon on right
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, start = 16.dp, end = 8.dp)
        ) {
            CompactPillMascot(
                isListening = isListening,
                isBusy = isBusy,
                onClick = onMascotTap,
                modifier = Modifier
                    .align(Alignment.Center)
                    .testTag("home_mascot_pill")
            )

            if (messages.isNotEmpty()) {
                IconButton(
                    onClick = onClearChat,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .testTag("clear_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Clear chat",
                        tint = TextTertiary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Single-line status directly below mascot with solid Acid Lime dot when listening
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(statusDotColor)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = if (status is AssistantStatus.Error) ErrorFlat else TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }

        HorizontalDivider(color = DarkForestOutline, thickness = 1.dp)

        // Compact Screen Dekho action bar with live Accessibility ON/OFF status
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .background(DarkForestSurface)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (accessibilityEnabled) AcidLime else TextTertiary)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (accessibilityEnabled) "Accessibility ON" else "Accessibility OFF",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (accessibilityEnabled) AcidLime else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = onScreenDekhoClick,
                enabled = !screenModeState.isProcessing,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("screen_dekho_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Visibility,
                    contentDescription = null,
                    tint = if (accessibilityEnabled) AcidLime else TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (screenModeState.isProcessing) "Dekh rahi hu..." else "Screen Dekho",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (accessibilityEnabled) TextPrimary else TextSecondary
                )
            }
        }

        // Transient in-memory card for YouTube reply / top 3 candidates / status (never stored in Room)
        val hasScreenOverlayContent = screenModeState.candidateComments.isNotEmpty() ||
            !screenModeState.lastYoutubeReply.isNullOrBlank() ||
            !screenModeState.statusNote.isNullOrBlank()
        if (hasScreenOverlayContent) {
            ScreenModePanel(
                state = screenModeState,
                onRegenerate = onRegenerateYoutubeReply,
                onDismiss = onDismissScreenMode,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }

        HorizontalDivider(color = DarkForestOutline, thickness = 1.dp)

        // Clean text-only chat thread (user right, Maxi left, no big cards)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 640.dp)
        ) {
            if (messages.isEmpty()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Maxi",
                        style = MaterialTheme.typography.headlineSmall,
                        color = AcidLime
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Hello Maxi bolo ya neeche mic button tap karo.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        ChatMessageRow(message = msg)
                    }
                }
            }
        }

        // Optional compact inline typing input (backup for noisy rooms)
        if (showTypeBar) {
            HorizontalDivider(color = DarkForestOutline, thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DarkForestSurface)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    placeholder = {
                        Text(
                            text = "Type karo Hinglish me...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextTertiary
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = DarkForestOutline,
                        unfocusedBorderColor = DarkForestOutline,
                        focusedContainerColor = DarkForestBg,
                        unfocusedContainerColor = DarkForestBg,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = AcidLime
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (draftText.isNotBlank()) {
                                onSendText(draftText)
                                draftText = ""
                            }
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_text_input")
                )
                Spacer(modifier = Modifier.width(4.dp))
                IconButton(
                    onClick = {
                        if (draftText.isNotBlank()) {
                            onSendText(draftText)
                            draftText = ""
                        }
                    },
                    enabled = draftText.isNotBlank(),
                    modifier = Modifier.testTag("chat_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send message",
                        tint = if (draftText.isNotBlank()) AcidLime else TextTertiary
                    )
                }
            }
        }

        // Fixed bottom mic bar: big Acid Lime mic button centered, small type icon on side
        HorizontalDivider(color = DarkForestOutline, thickness = 1.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(DarkForestBg)
                .padding(horizontal = 24.dp, vertical = 14.dp)
        ) {
            // Left spacer keeps mic visually centered
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(48.dp)
            )

            // Center big Acid Lime mic button
            Surface(
                onClick = onMicClick,
                shape = CircleShape,
                color = if (isActiveCapture) ErrorFlat else AcidLime,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(64.dp)
                    .testTag("home_mic_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isActiveCapture) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = if (isActiveCapture) "Stop listening" else "Start voice input",
                        tint = OnAcidLime,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }

            // Right compact keyboard backup toggle
            IconButton(
                onClick = { showTypeBar = !showTypeBar },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .testTag("toggle_type_input_button")
            ) {
                Icon(
                    imageVector = if (showTypeBar) Icons.Rounded.Close else Icons.Outlined.Keyboard,
                    contentDescription = if (showTypeBar) "Close keyboard input" else "Type message",
                    tint = if (showTypeBar) TextPrimary else TextSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun CompactPillMascot(
    isListening: Boolean,
    isBusy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Transparent full-character mascot artwork (~110dp height), no card or circular crop
    Box(
        modifier = modifier
            .height(110.dp)
            .widthIn(min = 84.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.maxi_mascot),
            contentDescription = "Maxi mascot",
            contentScale = ContentScale.Fit,
            modifier = Modifier.height(110.dp)
        )

        if (isListening || isBusy) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 6.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (isListening) AcidLime else WarningFlat)
                    .border(1.dp, DarkForestBg, CircleShape)
            )
        }
    }
}

@Composable
private fun ChatMessageRow(message: ChatMessageEntity) {
    val isMaxi = message.sender == ChatSender.MAXI.name
    val timeStr = remember(message.timestamp) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestamp))
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMaxi) Alignment.Start else Alignment.End
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isMaxi) {
                Text(
                    text = "Maxi",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = AcidLime
                )
                if (message.ttsSource != TtsSource.NONE.name) {
                    Text(
                        text = if (message.ttsSource == TtsSource.AZURE.name) "Swara" else "Android TTS",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextTertiary
                    )
                }
                Text(
                    text = timeStr,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
            } else {
                Text(
                    text = timeStr,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
                Text(
                    text = "You",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = message.text,
            style = MaterialTheme.typography.bodyLarge,
            color = if (isMaxi) TextPrimary else TextPrimary.copy(alpha = 0.92f),
            textAlign = if (isMaxi) TextAlign.Start else TextAlign.End,
            modifier = Modifier
                .widthIn(max = 310.dp)
                .then(
                    if (!isMaxi) {
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(DarkForestSurfaceHigh)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    } else {
                        Modifier
                    }
                )
        )
        if (isMaxi && !message.intentJson.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = message.intentJson,
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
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
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(DarkForestSurface)
            .border(1.dp, DarkForestOutline, RoundedCornerShape(10.dp))
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 10.dp)
            .testTag("screen_mode_panel")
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
                        "YouTube Reply ($lang | $emotion)"
                    }
                    else -> "Screen Dekho"
                },
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = AcidLime,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dismiss_screen_mode_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss screen mode panel",
                    tint = TextTertiary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (!state.statusNote.isNullOrBlank()) {
            Text(
                text = state.statusNote,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                modifier = Modifier.padding(end = 8.dp)
            )
        }

        if (state.candidateComments.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            state.candidateComments.forEachIndexed { idx, comment ->
                Text(
                    text = "${idx + 1}. $comment",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 8.dp, bottom = 4.dp)
                )
            }
        } else if (!state.lastYoutubeReply.isNullOrBlank()) {
            if (!state.lastYoutubeMeaning.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Matlab: ${state.lastYoutubeMeaning}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = state.lastYoutubeReply,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                modifier = Modifier.padding(end = 8.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp),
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
                        tint = AcidLime,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Dusra bana",
                        color = AcidLime,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}
