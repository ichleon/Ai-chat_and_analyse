package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

// Dark Obsidian Workstation palette
val DarkBackground = Color(0xFF0B0F14)
val DarkSurface = Color(0xFF11161D)
val DarkSurfaceVariant = Color(0xFF19212C)
val DarkSurfaceElevated = Color(0xFF1E2734)
val DarkOutline = Color(0xFF2B3646)
val DarkOnSurface = Color(0xFFE6EDF3)
val DarkOnSurfaceVariant = Color(0xFF94A3B8)

// Light Crisp Slate palette
val LightBackground = Color(0xFFF4F6FA)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFE9EEF5)
val LightOutline = Color(0xFFCBD5E1)
val LightOnSurface = Color(0xFF0F172A)
val LightOnSurfaceVariant = Color(0xFF475569)

// Semantic Status Tokens
val StatusSuccess = Color(0xFF10B981)
val StatusWarning = Color(0xFFF59E0B)
val StatusError = Color(0xFFEF4444)

fun Color.contrastText(): Color = if (this.luminance() > 0.45f) Color(0xFF0B0F14) else Color.White

fun Color.shiftHue(degrees: Float): Color {
  val hsl = FloatArray(3)
  androidx.core.graphics.ColorUtils.colorToHSL(
    android.graphics.Color.argb(
      (alpha * 255).toInt(),
      (red * 255).toInt(),
      (green * 255).toInt(),
      (blue * 255).toInt(),
    ),
    hsl,
  )
  hsl[0] = (hsl[0] + degrees + 360f) % 360f
  val rgb = androidx.core.graphics.ColorUtils.HSLToColor(hsl)
  return Color(rgb)
}
