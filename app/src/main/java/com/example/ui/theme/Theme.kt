package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val InRangeColorScheme = darkColorScheme(
  primary = BoneWhite,
  onPrimary = MatteBlack,
  primaryContainer = GraphiteElevated,
  onPrimaryContainer = BoneWhite,
  secondary = SignalGreen,
  onSecondary = MatteBlack,
  secondaryContainer = SignalGreenBg,
  onSecondaryContainer = SignalGreen,
  tertiary = ZincSecondary,
  onTertiary = MatteBlack,
  background = MatteBlack,
  onBackground = BoneWhite,
  surface = GraphiteSurface,
  onSurface = BoneWhite,
  surfaceVariant = GraphiteElevated,
  onSurfaceVariant = ZincSecondary,
  outline = HairlineBorder,
  outlineVariant = HairlineSubtle,
  error = SignalRed,
  onError = BoneWhite,
  errorContainer = SignalRedBg,
  onErrorContainer = SignalRed
)

private val InRangeShapes = Shapes(
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(22.dp),
  extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun InRangeTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = InRangeColorScheme,
    typography = InRangeTypography,
    shapes = InRangeShapes,
    content = content
  )
}
