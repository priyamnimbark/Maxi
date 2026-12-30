package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val MaxiDarkColorScheme = darkColorScheme(
    primary = AcidLime,
    onPrimary = OnAcidLime,
    primaryContainer = AcidLimeMuted,
    onPrimaryContainer = AcidLime,
    secondary = TextSecondary,
    onSecondary = DarkForestBg,
    secondaryContainer = DarkForestSurfaceHigh,
    onSecondaryContainer = TextPrimary,
    tertiary = MascotWhite,
    onTertiary = MascotEyes,
    background = DarkForestBg,
    onBackground = TextPrimary,
    surface = DarkForestSurface,
    onSurface = TextPrimary,
    surfaceVariant = DarkForestSurfaceHigh,
    onSurfaceVariant = TextSecondary,
    outline = DarkForestOutline,
    outlineVariant = DarkForestOutline,
    error = ErrorFlat,
    onError = DarkForestBg,
    errorContainer = ErrorSurface,
    onErrorContainer = ErrorFlat
)

val MaxiShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp)
)

@Composable
fun MaxiTheme(
    content: @Composable () -> Unit
) {
    // Maxi AI always uses its signature Dark Forest + Acid Lime flat theme (no dynamic color override)
    MaterialTheme(
        colorScheme = MaxiDarkColorScheme,
        typography = AppTypography,
        shapes = MaxiShapes,
        content = content
    )
}
