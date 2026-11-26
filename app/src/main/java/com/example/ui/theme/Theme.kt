package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val DualPadColorScheme =
  darkColorScheme(
    primary = LabCyan,
    onPrimary = LabOnCyan,
    primaryContainer = LabCyanDark,
    onPrimaryContainer = LabTextPrimary,
    secondary = LabEmerald,
    onSecondary = LabOnCyan,
    secondaryContainer = LabEmeraldContainer,
    onSecondaryContainer = LabEmerald,
    tertiary = LabAmber,
    tertiaryContainer = LabAmberContainer,
    onTertiaryContainer = LabAmber,
    error = LabCoral,
    errorContainer = LabCoralContainer,
    onErrorContainer = LabCoral,
    background = LabBackground,
    onBackground = LabTextPrimary,
    surface = LabSurface,
    onSurface = LabTextPrimary,
    surfaceVariant = LabSurfaceElevated,
    onSurfaceVariant = LabTextSecondary,
    surfaceContainerHigh = LabSurfaceHighest,
    outline = LabOutline
  )

@Composable
fun DualPadTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = DualPadColorScheme,
    typography = DualPadTypography,
    content = content
  )
}
