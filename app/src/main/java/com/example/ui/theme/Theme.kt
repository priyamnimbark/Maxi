package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val MaxiLightColorScheme = lightColorScheme(
    primary = InkBlack,
    onPrimary = OnInkWhite,
    primaryContainer = SoftWarmSurface,
    onPrimaryContainer = InkBlack,
    secondary = AccentOrange,
    onSecondary = OnInkWhite,
    secondaryContainer = AccentOrangeSoft,
    onSecondaryContainer = InkBlack,
    tertiary = PastelMint,
    onTertiary = InkBlack,
    background = CreamBg,
    onBackground = InkBlack,
    surface = CardWhite,
    onSurface = InkBlack,
    surfaceVariant = SoftWarmSurface,
    onSurfaceVariant = InkMuted,
    outline = CardBorder,
    outlineVariant = CardBorder,
    error = ErrorDarkRed,
    onError = OnInkWhite,
    errorContainer = ErrorPeachBg,
    onErrorContainer = ErrorDarkRed
)

val MaxiShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(30.dp)
)

@Composable
fun MaxiTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MaxiLightColorScheme,
        typography = AppTypography,
        shapes = MaxiShapes,
        content = content
    )
}
