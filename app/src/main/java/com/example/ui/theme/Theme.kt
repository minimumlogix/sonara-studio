package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SonoraDarkColorScheme = darkColorScheme(
    primary = SonoraColors.AccentPrimary,
    onPrimary = SonoraColors.TextPrimary,
    primaryContainer = SonoraColors.AccentPrimarySoft,
    onPrimaryContainer = SonoraColors.TextPrimary,
    secondary = SonoraColors.AccentReactive,
    onSecondary = SonoraColors.BgCanvas,
    secondaryContainer = SonoraColors.AccentReactiveSoft,
    onSecondaryContainer = SonoraColors.AccentReactive,
    tertiary = SonoraColors.StatusWarning,
    background = SonoraColors.BgCanvas,
    onBackground = SonoraColors.TextPrimary,
    surface = SonoraColors.BgSurface,
    onSurface = SonoraColors.TextPrimary,
    surfaceVariant = SonoraColors.BgElevated,
    onSurfaceVariant = SonoraColors.TextSecondary,
    outline = SonoraColors.BorderHairline,
    outlineVariant = SonoraColors.BorderSubtle,
    error = SonoraColors.StatusError,
    onError = SonoraColors.TextPrimary,
)

private val SonoraShapes = Shapes(
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun SonoraStudioTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = SonoraDarkColorScheme,
        typography = Typography,
        shapes = SonoraShapes,
        content = content,
    )
}
