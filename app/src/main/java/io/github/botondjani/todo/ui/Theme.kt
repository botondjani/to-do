package io.github.botondjani.todo.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import io.github.botondjani.todo.R

// Ink + paper + one strong accent. Orange fills carry ink text (white on orange fails contrast);
// orange text uses the darker tone in light mode.
private val Ink = Color(0xFF191714)
private val Paper = Color(0xFFF5F1EA)

val LightColors = lightColorScheme(
    primary = Color(0xFFC83E14),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFF5B2E),
    onPrimaryContainer = Ink,
    secondary = Color(0xFF6E675E),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF6D8CB),
    onSecondaryContainer = Ink,
    tertiary = Color(0xFF237A4B),
    onTertiary = Color.White,
    error = Color(0xFFC53A32),
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Color(0xFFEFE9DF),
    onSurfaceVariant = Color(0xFF6E675E),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFFBF8F3),
    surfaceContainerHigh = Color(0xFFF1ECE3),
    surfaceContainerHighest = Color(0xFFE9E2D7),
    outline = Color(0xFF8C8478),
    outlineVariant = Color(0xFFE4DDD2),
)

val DarkColors = darkColorScheme(
    primary = Color(0xFFFF6B42),
    onPrimary = Ink,
    primaryContainer = Color(0xFFFF6B42),
    onPrimaryContainer = Ink,
    secondary = Color(0xFFB5ADA2),
    onSecondary = Ink,
    secondaryContainer = Color(0xFF3D2C24),
    onSecondaryContainer = Color(0xFFF2EEE7),
    tertiary = Color(0xFF3DB876),
    onTertiary = Ink,
    error = Color(0xFFE5594F),
    background = Color(0xFF141311),
    onBackground = Color(0xFFF2EEE7),
    surface = Color(0xFF141311),
    onSurface = Color(0xFFF2EEE7),
    surfaceVariant = Color(0xFF26231F),
    onSurfaceVariant = Color(0xFF9A9287),
    surfaceContainerLowest = Color(0xFF0F0E0C),
    surfaceContainerLow = Color(0xFF1E1C19),
    surfaceContainer = Color(0xFF1A1816),
    surfaceContainerHigh = Color(0xFF26231F),
    surfaceContainerHighest = Color(0xFF2E2B27),
    outline = Color(0xFF7A7368),
    outlineVariant = Color(0xFF2E2B27),
)

/** Titles and big numbers. */
val Bricolage = FontFamily(
    Font(R.font.bricolage_600, FontWeight.SemiBold),
    Font(R.font.bricolage_700, FontWeight.Bold),
    Font(R.font.bricolage_800, FontWeight.ExtraBold),
)

/** All other UI text. */
val Manrope = FontFamily(
    Font(R.font.manrope_400, FontWeight.Normal),
    Font(R.font.manrope_500, FontWeight.Medium),
    Font(R.font.manrope_600, FontWeight.SemiBold),
    Font(R.font.manrope_700, FontWeight.Bold),
)

private val typography = Typography().run {
    fun display(style: androidx.compose.ui.text.TextStyle) = style.copy(fontFamily = Bricolage, fontWeight = FontWeight.Bold)
    fun ui(style: androidx.compose.ui.text.TextStyle, weight: FontWeight? = null) =
        style.copy(fontFamily = Manrope, fontWeight = weight ?: style.fontWeight)
    Typography(
        displayLarge = display(displayLarge), displayMedium = display(displayMedium), displaySmall = display(displaySmall),
        headlineLarge = display(headlineLarge), headlineMedium = display(headlineMedium), headlineSmall = display(headlineSmall),
        titleLarge = display(titleLarge),
        titleMedium = ui(titleMedium, FontWeight.SemiBold), titleSmall = ui(titleSmall, FontWeight.Bold),
        bodyLarge = ui(bodyLarge, FontWeight.Medium), bodyMedium = ui(bodyMedium), bodySmall = ui(bodySmall),
        labelLarge = ui(labelLarge, FontWeight.SemiBold), labelMedium = ui(labelMedium, FontWeight.SemiBold), labelSmall = ui(labelSmall),
    )
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors, typography = typography, content = content)
}
