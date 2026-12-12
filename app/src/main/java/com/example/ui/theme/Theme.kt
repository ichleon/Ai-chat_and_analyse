package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.local.ThemeMode

private val AppShapes =
  Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp),
  )

@Composable
fun DataMindTheme(
  themeMode: ThemeMode = ThemeMode.DARK,
  accentColor: Color = Color(0xFF00D2FF),
  content: @Composable () -> Unit,
) {
  val isDark =
    when (themeMode) {
      ThemeMode.SYSTEM -> isSystemInDarkTheme()
      ThemeMode.DARK -> true
      ThemeMode.LIGHT -> false
    }

  val secondary = accentColor.shiftHue(38f)
  val tertiary = accentColor.shiftHue(-45f)

  val colorScheme =
    if (isDark) {
      darkColorScheme(
        primary = accentColor,
        onPrimary = accentColor.contrastText(),
        primaryContainer = lerp(DarkSurfaceVariant, accentColor, 0.22f),
        onPrimaryContainer = DarkOnSurface,
        secondary = secondary,
        onSecondary = secondary.contrastText(),
        secondaryContainer = lerp(DarkSurfaceVariant, secondary, 0.18f),
        onSecondaryContainer = DarkOnSurface,
        tertiary = tertiary,
        onTertiary = tertiary.contrastText(),
        background = DarkBackground,
        onBackground = DarkOnSurface,
        surface = DarkSurface,
        onSurface = DarkOnSurface,
        surfaceVariant = DarkSurfaceVariant,
        onSurfaceVariant = DarkOnSurfaceVariant,
        surfaceContainer = DarkSurfaceVariant,
        surfaceContainerHigh = DarkSurfaceElevated,
        outline = DarkOutline,
        error = StatusError,
        onError = Color.White,
      )
    } else {
      lightColorScheme(
        primary = accentColor,
        onPrimary = accentColor.contrastText(),
        primaryContainer = lerp(LightSurface, accentColor, 0.16f),
        onPrimaryContainer = LightOnSurface,
        secondary = secondary,
        onSecondary = secondary.contrastText(),
        secondaryContainer = lerp(LightSurfaceVariant, secondary, 0.16f),
        onSecondaryContainer = LightOnSurface,
        tertiary = tertiary,
        onTertiary = tertiary.contrastText(),
        background = LightBackground,
        onBackground = LightOnSurface,
        surface = LightSurface,
        onSurface = LightOnSurface,
        surfaceVariant = LightSurfaceVariant,
        onSurfaceVariant = LightOnSurfaceVariant,
        surfaceContainer = LightSurfaceVariant,
        surfaceContainerHigh = LightSurface,
        outline = LightOutline,
        error = StatusError,
        onError = Color.White,
      )
    }

  val view = LocalView.current
  if (!view.isInEditMode) {
    SideEffect {
      val window = (view.context as? Activity)?.window
      if (window != null) {
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !isDark
        WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !isDark
      }
    }
  }

  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    shapes = AppShapes,
    content = content,
  )
}
