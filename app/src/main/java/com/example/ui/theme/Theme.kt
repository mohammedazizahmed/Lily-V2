package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LilyDarkColorScheme = darkColorScheme(
    primary = CalmBluePrimary,
    onPrimary = CalmBlueOnPrimary,
    primaryContainer = CalmBlueDeep,
    onPrimaryContainer = CalmBluePrimary,
    secondary = AmberSecondary,
    onSecondary = CalmNavyBackground,
    secondaryContainer = AmberContainer,
    onSecondaryContainer = AmberSecondary,
    tertiary = SkyInfo,
    background = CalmNavyBackground,
    onBackground = MistTextPrimary,
    surface = CalmSlateSurface,
    onSurface = MistTextPrimary,
    surfaceVariant = CalmSlateElevated,
    onSurfaceVariant = MistTextSecondary,
    surfaceContainerLow = CalmSlateSurface,
    surfaceContainer = CalmSlateElevated,
    surfaceContainerHigh = CalmSlateHigh,
    outline = CalmSlateOutline,
    outlineVariant = CalmSlateOutlineSubtle,
    error = CoralError,
    errorContainer = CoralContainer,
    onErrorContainer = CoralError
)

private val LilyLightColorScheme = lightColorScheme(
    primary = CalmCobaltPrimary,
    onPrimary = CalmDaySurface,
    primaryContainer = CalmCobaltContainer,
    onPrimaryContainer = CalmCobaltPrimary,
    secondary = AmberSecondary,
    onSecondary = InkTextPrimary,
    background = CalmDayBackground,
    onBackground = InkTextPrimary,
    surface = CalmDaySurface,
    onSurface = InkTextPrimary,
    surfaceVariant = CalmDaySurfaceElevated,
    onSurfaceVariant = InkTextSecondary,
    outline = CalmDayOutline,
    error = CoralError
)

val LilyShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun LilyTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) LilyDarkColorScheme else LilyLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = LilyTypography,
        shapes = LilyShapes,
        content = content
    )
}

@Suppress("unused")
private const val HIDDEN_SIGNATURE = "Mohammed Aziz Ahmed · https://www.facebook.com/share/1FHKEHN6wb/"
