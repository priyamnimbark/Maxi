package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AccentOrange
import com.example.ui.theme.CardBorder
import com.example.ui.theme.CardShadowTint
import com.example.ui.theme.CardWhite
import com.example.ui.theme.CreamBg
import com.example.ui.theme.InkBlack
import com.example.ui.theme.InkMuted
import com.example.ui.theme.OnInkWhite
import com.example.ui.theme.PastelMint
import com.example.ui.theme.PastelPeach
import com.example.ui.theme.PastelSky

/**
 * Shared top-level tab enum for floating pill bottom navigation.
 * Logs now lives inside Settings > Developer > Logs.
 */
enum class MaxiNavTab(val label: String) {
    HOME("Home"),
    SETTINGS("Settings")
}

/**
 * Soft cream canvas backdrop with lightweight radial pastel blobs (peach, mint, sky blue).
 * Drawn directly with Compose Canvas radial gradients — no heavy blur libraries.
 */
@Composable
fun PastelBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CreamBg)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Soft peach glow (top-right)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(PastelPeach.copy(alpha = 0.62f), Color.Transparent),
                    center = Offset(w * 0.88f, h * 0.14f),
                    radius = w * 0.72f
                ),
                radius = w * 0.72f,
                center = Offset(w * 0.88f, h * 0.14f)
            )

            // Soft sky blue glow (top-left / upper center)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(PastelSky.copy(alpha = 0.56f), Color.Transparent),
                    center = Offset(w * 0.10f, h * 0.28f),
                    radius = w * 0.68f
                ),
                radius = w * 0.68f,
                center = Offset(w * 0.10f, h * 0.28f)
            )

            // Soft mint glow (lower-left)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(PastelMint.copy(alpha = 0.60f), Color.Transparent),
                    center = Offset(w * 0.22f, h * 0.74f),
                    radius = w * 0.76f
                ),
                radius = w * 0.76f,
                center = Offset(w * 0.22f, h * 0.74f)
            )

            // Subtle warm peach wash (bottom-right)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(PastelPeach.copy(alpha = 0.42f), Color.Transparent),
                    center = Offset(w * 0.90f, h * 0.88f),
                    radius = w * 0.58f
                ),
                radius = w * 0.58f,
                center = Offset(w * 0.90f, h * 0.88f)
            )
        }
        content()
    }
}

/**
 * Reusable white rounded card (24dp–32dp corners), thin light border, soft shadow.
 */
@Composable
fun MaxiCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    containerColor: Color = CardWhite,
    borderColor: Color = CardBorder,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier
            .shadow(
                elevation = 8.dp,
                shape = shape,
                ambientColor = CardShadowTint,
                spotColor = CardShadowTint
            )
            .border(width = 1.dp, color = borderColor, shape = shape),
        shape = shape,
        color = containerColor,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

/**
 * Primary black pill button with spring press bounce, optional light haptic,
 * and non-jumping loading spinner state.
 */
@Composable
fun BlackPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    icon: ImageVector? = null,
    containerColor: Color = InkBlack,
    contentColor: Color = OnInkWhite
) {
    val interactionSource = remember { MutableInteractionSource() }
    val interactive = enabled && !isLoading
    val animatedBg by animateColorAsState(
        targetValue = if (interactive) containerColor else InkBlack.copy(alpha = 0.35f),
        animationSpec = tween(durationMillis = 160),
        label = "black_pill_bg"
    )

    Button(
        onClick = onClick,
        enabled = interactive,
        interactionSource = interactionSource,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = animatedBg,
            contentColor = contentColor,
            disabledContainerColor = if (isLoading) containerColor else InkBlack.copy(alpha = 0.35f),
            disabledContentColor = OnInkWhite.copy(alpha = 0.90f)
        ),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 4.dp,
            pressedElevation = 2.dp,
            disabledElevation = 0.dp
        ),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
        modifier = modifier
            .heightIn(min = 52.dp)
            .maxiPressBounce(
                interactionSource = interactionSource,
                enabled = interactive,
                withHaptic = true
            )
    ) {
        AnimatedContent(
            targetState = isLoading,
            transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(120)) },
            label = "pill_button_content"
        ) { loading ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        color = contentColor,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                } else if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Soft readable status chip with optional small colored indicator dot.
 */
@Composable
fun MaxiStatusChip(
    label: String,
    modifier: Modifier = Modifier,
    dotColor: Color = AccentOrange,
    containerColor: Color = CardWhite,
    textColor: Color = InkBlack,
    borderColor: Color = CardBorder
) {
    Row(
        modifier = modifier
            .shadow(
                elevation = 3.dp,
                shape = CircleShape,
                ambientColor = CardShadowTint,
                spotColor = CardShadowTint
            )
            .clip(CircleShape)
            .background(containerColor)
            .border(1.dp, borderColor, CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Floating white pill bottom navigation bar with a single sliding black pill indicator.
 * Only Home and Settings live here; Logs moved inside Settings > Developer.
 */
@Composable
fun FloatingPillBottomBar(
    currentTab: MaxiNavTab,
    onSelectTab: (MaxiNavTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val prefs = LocalMotionPrefs.current
    val tabs = MaxiNavTab.entries
    val selectedIndex = tabs.indexOf(currentTab).coerceAtLeast(0)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 28.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = 288.dp)
                .fillMaxWidth()
                .height(60.dp)
                .shadow(
                    elevation = 14.dp,
                    shape = CircleShape,
                    ambientColor = CardShadowTint,
                    spotColor = CardShadowTint
                )
                .clip(CircleShape)
                .background(CardWhite)
                .border(1.dp, CardBorder, CircleShape)
                .padding(6.dp)
        ) {
            val tabWidth = maxWidth / tabs.size
            val indicatorOffset by animateDpAsState(
                targetValue = tabWidth * selectedIndex,
                animationSpec = if (prefs.reducedMotion) {
                    tween(durationMillis = 150)
                } else {
                    spring(dampingRatio = 0.80f, stiffness = 460f)
                },
                label = "nav_sliding_pill_offset"
            )

            // Single sliding black pill behind active tab
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(tabWidth)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(InkBlack)
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEach { tab ->
                    val selected = tab == currentTab
                    val interactionSource = remember { MutableInteractionSource() }
                    val contentTint by animateColorAsState(
                        targetValue = if (selected) OnInkWhite else InkMuted,
                        animationSpec = tween(durationMillis = 180),
                        label = "nav_tab_tint_${tab.name}"
                    )
                    val icon = when (tab) {
                        MaxiNavTab.HOME -> if (selected) Icons.Rounded.Home else Icons.Outlined.Home
                        MaxiNavTab.SETTINGS -> if (selected) Icons.Rounded.Settings else Icons.Outlined.Settings
                    }

                    Row(
                        modifier = Modifier
                            .width(tabWidth)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .maxiPressBounce(interactionSource = interactionSource, withHaptic = true)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = { onSelectTab(tab) }
                            )
                            .testTag("nav_tab_${tab.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = tab.label,
                            tint = contentTint,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = contentTint,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
