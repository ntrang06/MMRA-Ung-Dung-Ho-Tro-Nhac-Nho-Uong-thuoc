
package com.example.project_lttbd.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

import com.example.project_lttbd.data.model.AppearancePreferences
import com.example.project_lttbd.data.model.UserProfileManager

private val LightColorScheme = lightColorScheme(
    primary = MmraPrimary,
    onPrimary = MmraOnPrimary,
    primaryContainer = MmraPrimaryContainer,
    onPrimaryContainer = MmraOnPrimaryContainer,

    secondary = MmraSecondary,
    onSecondary = Color.White,
    secondaryContainer = MmraSurfaceVariant,
    onSecondaryContainer = MmraTextPrimary,

    background = MmraBackground,
    onBackground = MmraTextPrimary,

    surface = MmraSurface,
    onSurface = MmraTextPrimary,
    surfaceVariant = MmraSurfaceVariant,
    onSurfaceVariant = MmraTextSecondary,

    outline = MmraOutline,
    outlineVariant = Color(0xFFD0DEDA),

    error = MmraError,
    onError = Color.White,
    errorContainer = MmraErrorContainer,
    onErrorContainer = MmraOnErrorContainer
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF94DCC7),
    onPrimary = Color(0xFF113C32),
    primaryContainer = Color(0xFF345A4D),
    onPrimaryContainer = Color(0xFFE7F3EE),

    secondary = Color(0xFFB8CEC3),
    onSecondary = Color(0xFF182722),
    secondaryContainer = Color(0xFF30463B),
    onSecondaryContainer = Color(0xFFE7F3EE),

    background = Color(0xFF182722),
    onBackground = Color(0xFFE7F3EE),

    surface = Color(0xFF25372F),
    onSurface = Color(0xFFE7F3EE),
    surfaceVariant = Color(0xFF30463B),
    onSurfaceVariant = Color(0xFFB8CEC3),

    outline = Color(0xFF718D7E),
    outlineVariant = Color(0xFF42594C),

    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

@Composable
fun MMRATheme(
    darkTheme: Boolean =
        AppearancePreferences.isDarkModeEnabled,
    content: @Composable () -> Unit
) {
    val systemDensity = LocalDensity.current

    val largeTextEnabled =
        UserProfileManager.isLargeTextEnabled

    val textMultiplier =
        if (largeTextEnabled) 1.15f else 1f

    val accessibleDensity = Density(
        density = systemDensity.density,
        fontScale =
            systemDensity.fontScale * textMultiplier
    )

    CompositionLocalProvider(
        LocalDensity provides accessibleDensity
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) {
                DarkColorScheme
            } else {
                LightColorScheme
            },
            typography = Typography,
            content = content
        )
    }
}
