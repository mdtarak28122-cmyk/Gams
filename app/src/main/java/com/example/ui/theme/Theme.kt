package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val StudioDarkColorScheme = darkColorScheme(
    primary = CyanPrecision,
    onPrimary = StudioObsidian,
    primaryContainer = CyanContainer,
    onPrimaryContainer = CyanPrecision,
    secondary = IndigoStudio,
    onSecondary = StudioObsidian,
    secondaryContainer = IndigoContainer,
    onSecondaryContainer = IndigoStudio,
    tertiary = AmberNotice,
    onTertiary = StudioObsidian,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = AmberNotice,
    background = StudioBackground,
    onBackground = TextPrimary,
    surface = StudioSurface,
    onSurface = TextPrimary,
    surfaceVariant = StudioSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = StudioObsidian,
    surfaceContainerLow = StudioBackground,
    surfaceContainer = StudioSurface,
    surfaceContainerHigh = StudioSurfaceElevated,
    surfaceContainerHighest = StudioSurfaceBright,
    outline = StudioOutline,
    outlineVariant = StudioOutlineSubtle,
    error = CoralAlert,
    onError = StudioObsidian,
    errorContainer = CoralContainer,
    onErrorContainer = CoralAlert,
)

private val StudioShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
)

@Composable
fun AvatarStudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = StudioDarkColorScheme,
        typography = AppTypography,
        shapes = StudioShapes,
        content = content,
    )
}
