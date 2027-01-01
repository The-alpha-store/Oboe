package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val DeckLabDarkColorScheme = darkColorScheme(
  primary = DeckACyan,
  onPrimary = ControlWell,
  primaryContainer = DeckACyanContainer,
  onPrimaryContainer = TextPrimary,
  secondary = DeckBAmber,
  onSecondary = ControlWell,
  secondaryContainer = DeckBAmberContainer,
  onSecondaryContainer = TextPrimary,
  tertiary = CuePurple,
  onTertiary = TextPrimary,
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

private val DeckLabShapes = Shapes(
  small = RoundedCornerShape(6.dp),
  medium = RoundedCornerShape(10.dp),
  large = RoundedCornerShape(14.dp),
)

@Composable
fun DeckLabTheme(
  content: @Composable () -> Unit,
) {
  MaterialTheme(
    colorScheme = DeckLabDarkColorScheme,
    typography = DeckLabTypography,
    shapes = DeckLabShapes,
    content = content,
  )
}
