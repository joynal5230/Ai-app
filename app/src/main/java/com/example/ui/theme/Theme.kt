package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = StudioCoral,
    onPrimary = StudioOnCoral,
    primaryContainer = StudioCoralContainer,
    onPrimaryContainer = StudioOnCoralContainer,
    secondary = StudioAmber,
    onSecondary = StudioOnAmber,
    secondaryContainer = StudioAmberContainer,
    onSecondaryContainer = StudioOnAmberContainer,
    tertiary = StudioViolet,
    onTertiary = StudioOnViolet,
    tertiaryContainer = StudioVioletContainer,
    onTertiaryContainer = StudioOnVioletContainer,
    background = ObsidianBg,
    onBackground = ObsidianOnSurface,
    surface = ObsidianSurface,
    onSurface = ObsidianOnSurface,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = ObsidianOnSurfaceMuted,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceVariant,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    outline = ObsidianOutline,
    error = StudioErrorDark,
)

private val LightColorScheme = lightColorScheme(
    primary = LightCoral,
    onPrimary = LightOnCoral,
    primaryContainer = LightCoralContainer,
    onPrimaryContainer = LightOnCoralContainer,
    secondary = LightAmber,
    onSecondary = LightOnAmber,
    secondaryContainer = LightAmberContainer,
    onSecondaryContainer = LightOnAmberContainer,
    tertiary = LightViolet,
    onTertiary = LightOnViolet,
    tertiaryContainer = LightVioletContainer,
    onTertiaryContainer = LightOnVioletContainer,
    background = AlabasterBg,
    onBackground = AlabasterOnSurface,
    surface = AlabasterSurface,
    onSurface = AlabasterOnSurface,
    surfaceVariant = AlabasterSurfaceVariant,
    onSurfaceVariant = AlabasterOnSurfaceMuted,
    surfaceContainerLowest = AlabasterSurface,
    surfaceContainerLow = AlabasterBg,
    surfaceContainer = AlabasterSurfaceVariant,
    outline = AlabasterOutline,
    error = StudioErrorLight,
)

val CreatorMateShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun CreatorMateTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = CreatorMateTypography,
        shapes = CreatorMateShapes,
        content = content,
    )
}
