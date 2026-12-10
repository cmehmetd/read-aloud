package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val ReadAloudDarkColorScheme = darkColorScheme(
    primary = DarkPrimaryWhite,
    onPrimary = DarkBackground,
    secondary = DarkMutedGray,
    onSecondary = DarkPrimaryWhite,
    background = DarkBackground,
    onBackground = DarkPrimaryWhite,
    surface = DarkBottomBar,
    onSurface = DarkPrimaryWhite,
    surfaceVariant = DarkSurfaceBox,
    onSurfaceVariant = DarkMutedGray,
    outline = DarkMutedGray,
    outlineVariant = DarkDivider,
    surfaceContainer = DarkSurfaceBox,
    surfaceContainerLow = DarkBottomBar,
    surfaceContainerHighest = DarkSwitchTrackOff,
    tertiary = DarkSwitchTrackOn
)

private val ReadAloudLightColorScheme = lightColorScheme(
    primary = LightPrimaryBlack,
    onPrimary = Color.White,
    secondary = LightMutedGray,
    onSecondary = Color.White,
    background = LightBackground,
    onBackground = LightPrimaryBlack,
    surface = LightBottomBar,
    onSurface = LightPrimaryBlack,
    surfaceVariant = LightSurfaceBox,
    onSurfaceVariant = LightMutedGray,
    outline = LightMutedGray,
    outlineVariant = LightDivider,
    surfaceContainer = LightSurfaceBox,
    surfaceContainerLow = LightBottomBar,
    surfaceContainerHighest = LightSwitchTrackOff,
    tertiary = LightSwitchTrackOn
)

private val ReadAloudShapes = Shapes(
    extraSmall = RoundedCornerShape(0.dp),
    small = RoundedCornerShape(0.dp),
    medium = RoundedCornerShape(0.dp),
    large = RoundedCornerShape(0.dp),
    extraLarge = RoundedCornerShape(0.dp)
)

@Composable
fun ReadAloudTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) ReadAloudDarkColorScheme else ReadAloudLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = ReadAloudShapes,
        content = content
    )
}
