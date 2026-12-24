package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
  primary = OceanTealPrimary,
  onPrimary = OnOceanTealPrimary,
  primaryContainer = OceanTealPrimaryContainer,
  onPrimaryContainer = OnOceanTealPrimaryContainer,
  secondary = OceanTealSecondary,
  onSecondary = OnOceanTealSecondary,
  secondaryContainer = OceanTealSecondaryContainer,
  onSecondaryContainer = OnOceanTealSecondaryContainer,
  tertiary = CoralTertiary,
  onTertiary = OnCoralTertiary,
  tertiaryContainer = CoralTertiaryContainer,
  onTertiaryContainer = OnCoralTertiaryContainer,
  background = LightBackground,
  onBackground = LightOnBackground,
  surface = LightSurface,
  onSurface = LightOnSurface,
  surfaceVariant = LightSurfaceVariant,
  onSurfaceVariant = LightOnSurfaceVariant,
  outline = LightOutline,
  outlineVariant = LightOutlineVariant,
  surfaceContainerLowest = LightSurfaceContainerLowest,
  surfaceContainerLow = LightSurfaceContainerLow,
  surfaceContainer = LightSurfaceContainer,
  surfaceContainerHigh = LightSurfaceContainerHigh,
  surfaceContainerHighest = LightSurfaceContainerHighest,
  error = ErrorLight,
  onError = OnErrorLight,
  errorContainer = ErrorContainerLight,
  onErrorContainer = OnErrorContainerLight,
)

private val DarkColorScheme = darkColorScheme(
  primary = DarkPrimary,
  onPrimary = DarkOnPrimary,
  primaryContainer = DarkPrimaryContainer,
  onPrimaryContainer = DarkOnPrimaryContainer,
  secondary = DarkSecondary,
  onSecondary = DarkOnSecondary,
  secondaryContainer = DarkSecondaryContainer,
  onSecondaryContainer = DarkOnSecondaryContainer,
  tertiary = DarkTertiary,
  onTertiary = DarkOnTertiary,
  tertiaryContainer = DarkTertiaryContainer,
  onTertiaryContainer = DarkOnTertiaryContainer,
  background = DarkBackground,
  onBackground = DarkOnBackground,
  surface = DarkSurface,
  onSurface = DarkOnSurface,
  surfaceVariant = DarkSurfaceVariant,
  onSurfaceVariant = DarkOnSurfaceVariant,
  outline = DarkOutline,
  outlineVariant = DarkOutlineVariant,
  surfaceContainerLowest = DarkSurfaceContainerLowest,
  surfaceContainerLow = DarkSurfaceContainerLow,
  surfaceContainer = DarkSurfaceContainer,
  surfaceContainerHigh = DarkSurfaceContainerHigh,
  surfaceContainerHighest = DarkSurfaceContainerHighest,
  error = ErrorDark,
  onError = OnErrorDark,
  errorContainer = ErrorContainerDark,
  onErrorContainer = OnErrorContainerDark,
)

val ChitChatShapes = Shapes(
  extraSmall = RoundedCornerShape(8.dp),
  small = RoundedCornerShape(14.dp),
  medium = RoundedCornerShape(20.dp),
  large = RoundedCornerShape(26.dp),
  extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun ChitChatTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  dynamicColor: Boolean = true,
  content: @Composable () -> Unit,
) {
  val colorScheme = when {
    dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
      val context = LocalContext.current
      if (darkTheme) {
        val dynamic = dynamicDarkColorScheme(context)
        val tintedBg = lerp(DarkBackground, dynamic.primary, 0.10f)
        dynamic.copy(
          background = tintedBg,
          surface = tintedBg,
          surfaceContainerLow = lerp(DarkSurfaceContainerLow, dynamic.primary, 0.10f),
          surfaceContainer = lerp(DarkSurfaceContainer, dynamic.primary, 0.12f),
          surfaceContainerHigh = lerp(DarkSurfaceContainerHigh, dynamic.primary, 0.14f),
          surfaceContainerHighest = lerp(DarkSurfaceContainerHighest, dynamic.primary, 0.16f),
        )
      } else {
        val dynamic = dynamicLightColorScheme(context)
        val tintedBg = lerp(LightBackground, dynamic.primary, 0.05f)
        dynamic.copy(
          background = tintedBg,
          surface = tintedBg,
          surfaceContainerLow = lerp(LightSurfaceContainerLow, dynamic.primary, 0.04f),
          surfaceContainer = lerp(LightSurfaceContainer, dynamic.primary, 0.06f),
          surfaceContainerHigh = lerp(LightSurfaceContainerHigh, dynamic.primary, 0.08f),
          surfaceContainerHighest = lerp(LightSurfaceContainerHighest, dynamic.primary, 0.10f),
        )
      }
    }
    darkTheme -> DarkColorScheme
    else -> LightColorScheme
  }

  MaterialTheme(
    colorScheme = colorScheme,
    shapes = ChitChatShapes,
    typography = ChitChatTypography,
    content = content,
  )
}
