package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val ReelGuardColorScheme = darkColorScheme(
    primary = ShieldBlue,
    onPrimary = Color.White,
    primaryContainer = ShieldTint,
    onPrimaryContainer = ShieldCyan,
    secondary = ShieldCyan,
    onSecondary = ObsidianVoid,
    secondaryContainer = MidnightElevated,
    onSecondaryContainer = TextPrimary,
    tertiary = ShieldGlow,
    onTertiary = ObsidianVoid,
    background = ObsidianVoid,
    onBackground = TextPrimary,
    surface = MidnightSurface,
    onSurface = TextPrimary,
    surfaceVariant = MidnightElevated,
    onSurfaceVariant = TextSecondary,
    outline = MidnightBorder,
    outlineVariant = MidnightSubtle,
    error = DangerRose,
    onError = Color.White,
    errorContainer = DangerRoseContainer,
    onErrorContainer = DangerRose,
)

private val ReelGuardShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun ReelGuardTheme(
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = ReelGuardColorScheme,
        typography = ReelGuardTypography,
        shapes = ReelGuardShapes,
        content = content,
    )
}
