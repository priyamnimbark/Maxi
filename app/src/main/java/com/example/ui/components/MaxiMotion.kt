package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AccentOrange
import com.example.ui.theme.ActiveGreenDot
import com.example.ui.theme.InkMuted
import com.example.ui.theme.PastelMint
import com.example.ui.theme.PastelPeach
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Global motion preferences controlled from Settings ("Motion Kam Karo" and "Haptic Feedback").
 */
@Immutable
data class MotionPrefs(
    val reducedMotion: Boolean = false,
    val hapticsEnabled: Boolean = true
)

val LocalMotionPrefs = compositionLocalOf { MotionPrefs() }

/**
 * Reusable spring-physics press bounce modifier:
 * 1.0 -> 0.96 on press -> 1.03 overshoot -> 1.0 settle (~180-260ms).
 * Subtle upward lift feel via graphicsLayer (zero layout shift).
 * Disabled elements never bounce. Reduced Motion switches to soft alpha dim only.
 */
fun Modifier.maxiPressBounce(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    withHaptic: Boolean = false
): Modifier = composed {
    val prefs = LocalMotionPrefs.current
    val haptics = LocalHapticFeedback.current
    val pressed by interactionSource.collectIsPressedAsState()
    var wasPressed by remember { mutableStateOf(false) }

    val scale = remember { Animatable(1f) }
    val liftY = remember { Animatable(0f) }
    val alphaDim by animateFloatAsState(
        targetValue = if (enabled && pressed && prefs.reducedMotion) 0.84f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "reduced_press_alpha"
    )

    LaunchedEffect(pressed, enabled, prefs.reducedMotion) {
        if (!enabled || prefs.reducedMotion) {
            scale.snapTo(1f)
            liftY.snapTo(0f)
            wasPressed = false
            return@LaunchedEffect
        }
        if (pressed) {
            wasPressed = true
            if (withHaptic && prefs.hapticsEnabled) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            launch {
                scale.animateTo(
                    targetValue = 0.96f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 750f)
                )
            }
            launch {
                liftY.animateTo(
                    targetValue = 1.5f,
                    animationSpec = spring(dampingRatio = 0.8f, stiffness = 750f)
                )
            }
        } else if (wasPressed) {
            wasPressed = false
            launch {
                scale.animateTo(
                    targetValue = 1.03f,
                    animationSpec = spring(dampingRatio = 0.65f, stiffness = 620f)
                )
                scale.animateTo(
                    targetValue = 1.0f,
                    animationSpec = spring(dampingRatio = 0.6f, stiffness = 500f)
                )
            }
            launch {
                liftY.animateTo(
                    targetValue = -1.5f,
                    animationSpec = spring(dampingRatio = 0.7f, stiffness = 600f)
                )
                liftY.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.75f, stiffness = 480f)
                )
            }
        }
    }

    val density = LocalDensity.current
    this.graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
        translationY = liftY.value * density.density
        alpha = alphaDim
    }
}

/**
 * One-time staggered entry animation (fade + subtle upward slide, 40-60ms per index).
 * In Reduced Motion mode: soft fade only (no slide).
 */
@Composable
fun StaggeredEntry(
    index: Int,
    modifier: Modifier = Modifier,
    staggerMs: Int = 45,
    content: @Composable () -> Unit
) {
    val prefs = LocalMotionPrefs.current
    val alpha = remember { Animatable(0f) }
    val offsetY = remember { Animatable(if (prefs.reducedMotion) 0f else 18f) }

    LaunchedEffect(Unit) {
        val delayMs = (index * staggerMs).coerceAtMost(320)
        if (delayMs > 0) delay(delayMs.toLong())
        launch {
            alpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = if (prefs.reducedMotion) 180 else 220, easing = FastOutSlowInEasing)
            )
        }
        if (!prefs.reducedMotion) {
            launch {
                offsetY.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f)
                )
            }
        } else {
            offsetY.snapTo(0f)
        }
    }

    val density = LocalDensity.current
    Box(
        modifier = modifier.graphicsLayer {
            this.alpha = alpha.value
            this.translationY = offsetY.value * density.density
        }
    ) {
        content()
    }
}

/**
 * One-time spring pop-in animation for newly appearing chat bubbles (fade + scale 0.95 -> 1.0).
 */
@Composable
fun ChatBubbleEntry(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val prefs = LocalMotionPrefs.current
    val alpha = remember { Animatable(0f) }
    val scale = remember { Animatable(if (prefs.reducedMotion) 1f else 0.95f) }

    LaunchedEffect(Unit) {
        launch {
            alpha.animateTo(1f, animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing))
        }
        if (!prefs.reducedMotion) {
            launch {
                scale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.68f, stiffness = 460f)
                )
            }
        } else {
            scale.snapTo(1f)
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            this.alpha = alpha.value
            scaleX = scale.value
            scaleY = scale.value
        }
    ) {
        content()
    }
}

/**
 * One-time gentle left-right shake for error cards. Disabled in Reduced Motion mode.
 */
@Composable
fun SoftShakeContainer(
    trigger: Any?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val prefs = LocalMotionPrefs.current
    val offsetX = remember { Animatable(0f) }

    LaunchedEffect(trigger) {
        if (trigger == null || trigger == false || prefs.reducedMotion) {
            offsetX.snapTo(0f)
            return@LaunchedEffect
        }
        val steps = listOf(-6f, 6f, -4f, 4f, -2f, 0f)
        for (target in steps) {
            offsetX.animateTo(target, animationSpec = tween(durationMillis = 42, easing = LinearEasing))
        }
    }

    val density = LocalDensity.current
    Box(
        modifier = modifier.graphicsLayer {
            translationX = offsetX.value * density.density
        }
    ) {
        content()
    }
}

/**
 * One-time check icon pop animation for PASS statuses and voice command success.
 */
@Composable
fun CheckPopIcon(
    tint: Color = ActiveGreenDot,
    size: Dp = 18.dp,
    contentDescription: String? = "Success",
    modifier: Modifier = Modifier
) {
    val prefs = LocalMotionPrefs.current
    val scale = remember { Animatable(if (prefs.reducedMotion) 1f else 0.4f) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch {
            alpha.animateTo(1f, animationSpec = tween(160))
        }
        if (!prefs.reducedMotion) {
            launch {
                scale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.45f, stiffness = 500f)
                )
            }
        }
    }

    Icon(
        imageVector = Icons.Rounded.CheckCircle,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                this.alpha = alpha.value
                scaleX = scale.value
                scaleY = scale.value
            }
    )
}

/**
 * Expanding pastel pulse rings behind the mascot while Maxi is speaking.
 * Infinite ONLY while isSpeaking == true and Reduced Motion is OFF.
 */
@Composable
fun SpeakingPulseRings(
    isSpeaking: Boolean,
    modifier: Modifier = Modifier
) {
    val prefs = LocalMotionPrefs.current
    if (!isSpeaking || prefs.reducedMotion) return

    val transition = rememberInfiniteTransition(label = "speaking_rings")
    val p1 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_p1"
    )
    val p2 by transition.animateFloat(
        initialValue = 0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_p2"
    )

    Canvas(modifier = modifier) {
        val baseRadius = size.minDimension * 0.28f
        val extraRadius = size.minDimension * 0.22f

        val frac1 = p1
        drawCircle(
            color = PastelPeach.copy(alpha = (1f - frac1) * 0.55f),
            radius = baseRadius + extraRadius * frac1,
            center = center
        )

        val frac2 = p2 % 1f
        drawCircle(
            color = PastelMint.copy(alpha = (1f - frac2) * 0.50f),
            radius = baseRadius + extraRadius * frac2,
            center = center
        )
    }
}

/**
 * Soft orange pulse ring around the mic button while listening.
 * Infinite ONLY while active == true and Reduced Motion is OFF.
 */
@Composable
fun ListeningPulseRing(
    active: Boolean,
    color: Color = AccentOrange,
    modifier: Modifier = Modifier
) {
    val prefs = LocalMotionPrefs.current
    if (!active || prefs.reducedMotion) return

    val transition = rememberInfiniteTransition(label = "mic_pulse")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "mic_pulse_p"
    )

    Canvas(modifier = modifier) {
        val r = (size.minDimension * 0.42f) + (size.minDimension * 0.14f * progress)
        drawCircle(
            color = color.copy(alpha = (1f - progress) * 0.35f),
            radius = r,
            center = center
        )
    }
}

/**
 * Lightweight 4-bar waveform animation shown while STT is actively listening.
 */
@Composable
fun VoiceWaveformBars(
    color: Color = AccentOrange,
    modifier: Modifier = Modifier
) {
    val prefs = LocalMotionPrefs.current
    val baseHeights = listOf(8.dp, 14.dp, 11.dp, 7.dp)

    if (prefs.reducedMotion) {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            baseHeights.forEach { h ->
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(h)
                        .clip(CircleShape)
                        .background(color)
                )
            }
        }
        return
    }

    val transition = rememberInfiniteTransition(label = "voice_wave")
    val factors = listOf(
        transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "w0"
        ).value,
        transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.4f,
            animationSpec = infiniteRepeatable(tween(520, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "w1"
        ).value,
        transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(tween(380, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "w2"
        ).value,
        transition.animateFloat(
            initialValue = 0.9f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(tween(480, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "w3"
        ).value
    )

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        factors.forEach { f ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(16.dp * f)
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}

/**
 * 3-dot bouncing typing indicator shown while waiting for Gemini reply.
 * Infinite ONLY while rendered and Reduced Motion is OFF.
 */
@Composable
fun TypingDotsIndicator(
    dotColor: Color = InkMuted,
    dotSize: Dp = 6.dp,
    modifier: Modifier = Modifier
) {
    val prefs = LocalMotionPrefs.current
    if (prefs.reducedMotion) {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(3) {
                Box(
                    modifier = Modifier
                        .size(dotSize)
                        .clip(CircleShape)
                        .background(dotColor.copy(alpha = 0.7f))
                )
            }
        }
        return
    }

    val transition = rememberInfiniteTransition(label = "typing_dots")
    val offsets = (0..2).map { i ->
        transition.animateFloat(
            initialValue = 0f,
            targetValue = -4.5f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 480, delayMillis = i * 110, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dot_$i"
        ).value
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        offsets.forEach { dy ->
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .offset(y = dy.dp)
                    .clip(CircleShape)
                    .background(dotColor.copy(alpha = 0.78f))
            )
        }
    }
}

/**
 * Helper to return gentle idle vertical float offset in dp (<= 2.5dp).
 * Strictly zero when Reduced Motion is enabled.
 */
@Composable
fun rememberMascotIdleFloatDp(): Dp {
    val prefs = LocalMotionPrefs.current
    if (prefs.reducedMotion) return 0.dp
    val transition = rememberInfiniteTransition(label = "mascot_idle_float")
    val dy by transition.animateFloat(
        initialValue = -2.5f,
        targetValue = 2.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "mascot_float_y"
    )
    return dy.dp
}

/**
 * Smoothly moves a trailing arrow slightly right while a row is pressed.
 */
@Composable
fun rememberArrowShiftDp(interactionSource: InteractionSource): Dp {
    val prefs = LocalMotionPrefs.current
    val pressed by interactionSource.collectIsPressedAsState()
    val shift by animateDpAsState(
        targetValue = if (pressed && !prefs.reducedMotion) 4.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 520f),
        label = "row_arrow_shift"
    )
    return shift
}
