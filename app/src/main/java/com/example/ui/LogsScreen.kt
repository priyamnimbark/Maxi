package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.LogCategory
import com.example.data.LogEntryEntity
import com.example.ui.components.MaxiCard
import com.example.ui.components.maxiPressBounce
import com.example.ui.theme.AccentOrange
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
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.OnInkWhite
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogsScreen(
    logs: List<LogEntryEntity>,
    selectedFilter: String?,
    onSelectFilter: (String?) -> Unit,
    onClearLogs: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Primary requested chips first (All, Voice, Wake, Dekho, Error), plus detailed category chips
    val filters = listOf(
        null to "All",
        "VOICE" to "Voice",
        LogCategory.WAKE.name to "Wake",
        "DEKHO" to "Dekho",
        LogCategory.ERROR.name to "Error",
        LogCategory.PARSER.name to "Parser",
        LogCategory.AI.name to "AI",
        LogCategory.TTS.name to "TTS",
        LogCategory.SYSTEM.name to "System"
    )

    val filtered = remember(logs, selectedFilter) {
        when (selectedFilter) {
            null -> logs
            "VOICE" -> logs.filter {
                it.category == LogCategory.STT.name || it.category == LogCategory.TTS.name
            }
            "DEKHO" -> logs.filter { entry ->
                val text = "${entry.title} ${entry.detail}".lowercase(Locale.ROOT)
                text.contains("screen") ||
                    text.contains("dekho") ||
                    text.contains("youtube") ||
                    text.contains("screenshot") ||
                    text.contains("vision") ||
                    text.contains("comment")
            }
            else -> logs.filter { it.category == selectedFilter }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .widthIn(max = 640.dp)
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Serif Header with Back arrow (returns to Settings)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 10.dp, top = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val backInteraction = remember { MutableInteractionSource() }
            IconButton(
                onClick = onBack,
                interactionSource = backInteraction,
                modifier = Modifier
                    .maxiPressBounce(backInteraction)
                    .testTag("logs_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to Settings",
                    tint = InkBlack
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Logs",
                    style = MaterialTheme.typography.headlineSmall,
                    color = InkBlack
                )
                Text(
                    text = "${filtered.size} events",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )
            }
            val clearInteraction = remember { MutableInteractionSource() }
            IconButton(
                onClick = onClearLogs,
                enabled = logs.isNotEmpty(),
                interactionSource = clearInteraction,
                modifier = Modifier
                    .maxiPressBounce(clearInteraction, enabled = logs.isNotEmpty())
                    .testTag("clear_logs_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Clear logs",
                    tint = if (logs.isNotEmpty()) InkBlack else InkSubtle
                )
            }
        }

        // Pill Filter Chips (selected = black pill white text, others = white pill dark text)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            filters.forEach { (key, label) ->
                val selected = selectedFilter == key
                val chipInteraction = remember { MutableInteractionSource() }
                val bgColor by animateColorAsState(
                    targetValue = if (selected) InkBlack else CardWhite,
                    animationSpec = tween(durationMillis = 180),
                    label = "log_chip_bg"
                )
                val textColor by animateColorAsState(
                    targetValue = if (selected) OnInkWhite else InkCharcoal,
                    animationSpec = tween(durationMillis = 180),
                    label = "log_chip_fg"
                )
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .maxiPressBounce(chipInteraction)
                        .shadow(
                            elevation = if (selected) 5.dp else 2.dp,
                            shape = CircleShape,
                            ambientColor = CardShadowTint,
                            spotColor = CardShadowTint
                        )
                        .clip(CircleShape)
                        .background(bgColor)
                        .border(
                            width = 1.dp,
                            color = if (selected) InkBlack else CardBorder,
                            shape = CircleShape
                        )
                        .clickable(
                            interactionSource = chipInteraction,
                            indication = null,
                            onClick = { onSelectFilter(key) }
                        )
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                        .testTag("log_filter_${label.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = textColor,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(bottom = 100.dp),
                contentAlignment = Alignment.Center
            ) {
                MaxiCard(
                    cornerRadius = 28.dp,
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 24.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Outlined.Terminal,
                            contentDescription = null,
                            tint = InkMuted,
                            modifier = Modifier.size(30.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Abhi koi log nahi hai.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkCharcoal
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = 6.dp,
                    bottom = 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filtered, key = { it.id }) { entry ->
                    LogEntryCard(entry)
                }
            }
        }
    }
}

@Composable
private fun LogEntryCard(entry: LogEntryEntity) {
    val isError = entry.category == LogCategory.ERROR.name
    val timeStr = remember(entry.timestamp) {
        SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()).format(Date(entry.timestamp))
    }
    val tagColor = when {
        isError -> ErrorDarkRed
        entry.category == LogCategory.WAKE.name -> AccentOrange
        else -> InkMuted
    }

    MaxiCard(
        cornerRadius = 24.dp,
        containerColor = if (isError) ErrorPeachBg else CardWhite,
        borderColor = if (isError) ErrorPeachBorder else CardBorder,
        contentPadding = PaddingValues(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = entry.category,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = tagColor
            )
            Text(
                text = timeStr,
                style = MaterialTheme.typography.labelSmall,
                color = if (isError) ErrorDarkRed.copy(alpha = 0.8f) else InkSubtle
            )
        }
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = entry.title,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (isError) ErrorDarkRed else InkBlack
        )
        if (entry.detail.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = entry.detail,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = if (isError) ErrorDarkRed.copy(alpha = 0.92f) else InkCharcoal
            )
        }
    }
}
