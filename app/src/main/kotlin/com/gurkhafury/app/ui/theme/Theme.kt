package com.gurkhafury.app.ui.theme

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

// Used on Android 11 and older (no wallpaper colours): a red scheme seeded from the team colour #FF4655.
private val FallbackDark = darkColorScheme(
  primary = Color(0xFFFFB3B2), onPrimary = Color(0xFF68000F), primaryContainer = Color(0xFF92001B), onPrimaryContainer = Color(0xFFFFDAD8),
  secondary = Color(0xFFE6BDBB), onSecondary = Color(0xFF442929), secondaryContainer = Color(0xFF5D3F3E), onSecondaryContainer = Color(0xFFFFDAD8),
  tertiary = Color(0xFFE4C28D), onTertiary = Color(0xFF412D05), tertiaryContainer = Color(0xFF5B421A), onTertiaryContainer = Color(0xFFFFDEA9),
  background = Color(0xFF1A1111), onBackground = Color(0xFFF1DEDD), surface = Color(0xFF1A1111), onSurface = Color(0xFFF1DEDD),
  surfaceVariant = Color(0xFF534342), onSurfaceVariant = Color(0xFFD8C2C0), outline = Color(0xFFA08C8B),
  error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
)
private val FallbackLight = lightColorScheme(
  primary = Color(0xFFBB1B2E), onPrimary = Color.White, primaryContainer = Color(0xFFFFDAD8), onPrimaryContainer = Color(0xFF410006),
  secondary = Color(0xFF775654), onSecondary = Color.White, secondaryContainer = Color(0xFFFFDAD8), onSecondaryContainer = Color(0xFF2C1514),
  tertiary = Color(0xFF745B2E), onTertiary = Color.White, tertiaryContainer = Color(0xFFFFDEA9), onTertiaryContainer = Color(0xFF281900),
  background = Color(0xFFFFF8F7), onBackground = Color(0xFF231918), surface = Color(0xFFFFF8F7), onSurface = Color(0xFF231918),
  surfaceVariant = Color(0xFFF5DDDB), onSurfaceVariant = Color(0xFF534342), outline = Color(0xFF857372),
  error = Color(0xFFBA1A1A), onError = Color.White,
)

// Material You uses large, soft corners.
private val GfShapes = Shapes(
  extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun GurkhaTheme(dark: Boolean = isSystemInDarkTheme(), dynamic: Boolean = true, ambient: Boolean = false, content: @Composable () -> Unit) {
  val ctx = LocalContext.current
  val scheme = when {
    dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    dark -> FallbackDark
    else -> FallbackLight
  }
  // with the animated background on, screens are see-through so it shows behind them
  MaterialTheme(colorScheme = if (ambient) scheme.copy(background = Color.Transparent) else scheme, shapes = GfShapes, content = content)
}
