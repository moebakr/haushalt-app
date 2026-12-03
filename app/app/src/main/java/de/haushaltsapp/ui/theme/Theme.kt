package de.haushaltsapp.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Green = Color(0xFF2E7D5B)
private val GreenLight = Color(0xFF8BD5B0)

private val LightColors = lightColorScheme(
  primary = Green,
  onPrimary = Color.White,
  primaryContainer = Color(0xFFB9F0D2),
  onPrimaryContainer = Color(0xFF002114),
  secondary = Color(0xFF4E6356),
  tertiary = Color(0xFF3C6472),
  background = Color(0xFFFBFDF8),
  surface = Color(0xFFFBFDF8),
)

private val DarkColors = darkColorScheme(
  primary = GreenLight,
  onPrimary = Color(0xFF003824),
  primaryContainer = Color(0xFF005236),
  onPrimaryContainer = Color(0xFFB9F0D2),
  secondary = Color(0xFFB5CCBC),
  tertiary = Color(0xFFA4CDDD),
  background = Color(0xFF191C1A),
  surface = Color(0xFF191C1A),
)

@Composable
fun HaushaltsTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colors = when {
    dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
      val context = LocalContext.current
      if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    darkTheme -> DarkColors
    else -> LightColors
  }
  MaterialTheme(colorScheme = colors, content = content)
}
