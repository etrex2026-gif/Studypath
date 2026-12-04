package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val StudyPathLightColors = lightColorScheme(
    primary = Navy900,
    onPrimary = Color.White,
    primaryContainer = Indigo100,
    onPrimaryContainer = Navy900,
    secondary = Indigo500,
    onSecondary = Color.White,
    secondaryContainer = Indigo50,
    onSecondaryContainer = Navy800,
    tertiary = Sky500,
    onTertiary = Color.White,
    tertiaryContainer = Sky100,
    onTertiaryContainer = Navy900,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    outlineVariant = Color(0xFFE0E7F3),
    error = Rose600,
    onError = Color.White,
    errorContainer = Rose100,
    onErrorContainer = Color(0xFF7F1D1D),
)

private val StudyPathDarkColors = darkColorScheme(
    primary = Indigo400,
    onPrimary = Navy950,
    primaryContainer = Navy700,
    onPrimaryContainer = Color.White,
    secondary = Sky400,
    onSecondary = Navy950,
    secondaryContainer = Navy800,
    onSecondaryContainer = Sky100,
    tertiary = Emerald400,
    onTertiary = Navy950,
    tertiaryContainer = Color(0xFF064E3B),
    onTertiaryContainer = Emerald100,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = Color(0xFF1F3054),
    error = Rose400,
    onError = Navy950,
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Rose100,
)

val StudyPathShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

enum class ThemePreference {
    SYSTEM,
    LIGHT,
    DARK;

    companion object {
        fun fromString(value: String?): ThemePreference =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: SYSTEM
    }
}

@Composable
fun StudyPathTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themePreference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }

    MaterialTheme(
        colorScheme = if (darkTheme) StudyPathDarkColors else StudyPathLightColors,
        typography = StudyPathTypography,
        shapes = StudyPathShapes,
        content = content,
    )
}
