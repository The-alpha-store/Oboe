package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val DeckLabColorScheme =
  darkColorScheme(
    primary = DeckACyan,
    onPrimary = ConsoleBackground,
    primaryContainer = DeckACyanContainer,
    onPrimaryContainer = DeckACyan,
    secondary = DeckBAmber,
    onSecondary = ConsoleBackground,
    secondaryContainer = DeckBAmberContainer,
    onSecondaryContainer = DeckBAmber,
    tertiary = MeterGreen,
    onTertiary = ConsoleBackground,
    background = ConsoleBackground,
    onBackground = TextPrimary,
    surface = DeckSurface,
    onSurface = TextPrimary,
    surfaceVariant = DeckSurfaceRaised,
    onSurfaceVariant = TextSecondary,
    outline = HairlineBorder,
    outlineVariant = HairlineSubtle,
    error = MeterClipRed,
    onError = TextPrimary,
  )

private val DeckLabShapes =
  Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
  )

@Composable
fun DeckLabTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = DeckLabColorScheme,
    typography = DeckLabTypography,
    shapes = DeckLabShapes,
    content = content,
  )
}
