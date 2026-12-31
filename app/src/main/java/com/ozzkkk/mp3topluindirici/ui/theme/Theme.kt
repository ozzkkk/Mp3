package com.ozzkkk.mp3topluindirici.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import com.ozzkkk.mp3topluindirici.domain.model.AppThemeMode

private val LightColors = lightColorScheme(
    primary = IndigoPrimary,
    secondary = TealSecondary,
    tertiary = IndigoLight,
    background = SoftSurface,
    surface = Color.White,
    surfaceVariant = Color(0xFFEEF0FA),
    onPrimary = Color.White,
    onSecondary = Color.White,
)

private val DarkColors = darkColorScheme(
    primary = IndigoLight,
    secondary = TealLight,
    tertiary = IndigoPrimary,
    background = DarkSurface,
    surface = Color(0xFF1E1E2A),
    surfaceVariant = Color(0xFF29293A),
    onPrimary = Color(0xFF1B1447),
    onSecondary = Color(0xFF06302C),
)

@Composable
fun Mp3Theme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }
    val colors = if (darkTheme) DarkColors else LightColors

    val window = (LocalContext.current as? Activity)?.window
    if (window != null) {
        SideEffect {
            window.statusBarColor = colors.background.toArgb()
            WindowCompat.getInsetsController(window, window.decorView)
                .isAppearanceLightStatusBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colors,
        typography = Mp3Typography,
        content = content,
    )
}
