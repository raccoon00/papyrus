package io.github.raccoon00.papyrus.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val ColorSecondary = Color(0xFF6B7C6B)

private val LightColors = lightColorScheme(
    primary = Accent,
    onPrimary = SurfacePaper,
    primaryContainer = AccentSoft,
    onPrimaryContainer = Ink,
    secondary = ColorSecondary,
    onSecondary = SurfacePaper,
    background = Paper,
    onBackground = Ink,
    surface = SurfacePaper,
    onSurface = Ink,
    surfaceVariant = PaperVariant,
    onSurfaceVariant = InkMuted,
    outline = OutlinePaper,
    outlineVariant = OutlinePaper,
)

private val DarkColors = darkColorScheme(
    primary = AccentSoft,
    onPrimary = Ink,
    primaryContainer = Color(0xFF53431F),
    onPrimaryContainer = Paper,
    secondary = Color(0xFFD9C58E),
    background = Color(0xFF17191C),
    onBackground = Color(0xFFEDE7DA),
    surface = Color(0xFF202329),
    onSurface = Color(0xFFEDE7DA),
    surfaceVariant = Color(0xFF2B2F36),
    onSurfaceVariant = Color(0xFFB9B3A7),
    outline = Color(0xFF4A4F57),
    outlineVariant = Color(0xFF3B4047),
)

@Composable
fun PapyrusTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colors.background.toArgb()
            window.navigationBarColor = colors.background.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
    MaterialTheme(colorScheme = colors, content = content)
}
