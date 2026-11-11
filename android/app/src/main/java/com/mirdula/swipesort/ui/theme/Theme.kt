package com.mirdula.swipesort.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = AccentVioletLight,
    onPrimary = Color(0xFF1B0B3A),
    primaryContainer = AccentViolet,
    onPrimaryContainer = Color.White,
    secondary = AlbumBlue,
    onSecondary = Color.White,
    error = DeleteRed,
    background = DarkBackground,
    onBackground = Color(0xFFECEAF2),
    surface = DarkBackground,
    onSurface = Color(0xFFECEAF2),
    surfaceVariant = DarkSurfaceHigh,
    onSurfaceVariant = Color(0xFFB9B6C6),
    surfaceContainer = DarkSurface,
    surfaceContainerHigh = DarkSurfaceHigh,
)

private val LightColors = lightColorScheme(
    primary = AccentViolet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6DCFF),
    onPrimaryContainer = Color(0xFF24005B),
    secondary = AlbumBlue,
    onSecondary = Color.White,
    error = DeleteRed,
    background = LightBackground,
    onBackground = Color(0xFF17151F),
    surface = LightBackground,
    onSurface = Color(0xFF17151F),
    surfaceVariant = LightSurfaceHigh,
    onSurfaceVariant = Color(0xFF55516A),
    surfaceContainer = Color.White,
    surfaceContainerHigh = LightSurfaceHigh,
)

/** Follows the phone's light/dark setting. */
@Composable
fun SwipeSortTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
