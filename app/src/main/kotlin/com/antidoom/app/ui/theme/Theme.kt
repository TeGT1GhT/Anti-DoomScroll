package com.antidoom.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import com.antidoom.app.data.ThemeMode
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Спокійна палітра «Digital Wellbeing»: глибокий бірюзовий, лавандовий, теплий бурштин.
private val Teal40 = Color(0xFF1F6F63)
private val Teal80 = Color(0xFF8AD6C5)
private val Teal90 = Color(0xFFB9F0E2)
private val Teal20 = Color(0xFF00382F)
private val Lavender40 = Color(0xFF5B5E9E)
private val Lavender80 = Color(0xFFC1C3FF)
private val Lavender90 = Color(0xFFE1E0FF)
private val Amber40 = Color(0xFF8A5A00)
private val Amber80 = Color(0xFFFFB952)
private val Amber90 = Color(0xFFFFDDB3)

/** Кольори для категорій / графіків, однакові в обох темах. */
object AppColors {
    val math = Color(0xFF4F8DF7)
    val physical = Color(0xFF2FBF8F)
    val logic = Color(0xFFA066F0)
    val trivia = Color(0xFFF2A93B)
    val success = Color(0xFF2E9E6A)
    val error = Color(0xFFE0525B)
    val shapes = listOf(
        Color(0xFFE85D75), Color(0xFF4F8DF7), Color(0xFF2FBF8F), Color(0xFFF2A93B), Color(0xFFA066F0),
    )
}

private val LightColors = lightColorScheme(
    primary = Teal40,
    onPrimary = Color.White,
    primaryContainer = Teal90,
    onPrimaryContainer = Teal20,
    secondary = Lavender40,
    onSecondary = Color.White,
    secondaryContainer = Lavender90,
    onSecondaryContainer = Color(0xFF16194F),
    tertiary = Amber40,
    onTertiary = Color.White,
    tertiaryContainer = Amber90,
    onTertiaryContainer = Color(0xFF2C1700),
    background = Color(0xFFF5F8F7),
    onBackground = Color(0xFF171D1B),
    surface = Color(0xFFF5F8F7),
    onSurface = Color(0xFF171D1B),
    surfaceVariant = Color(0xFFDBE5E1),
    onSurfaceVariant = Color(0xFF3F4946),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFEFF4F2),
    surfaceContainer = Color(0xFFE9EFED),
    surfaceContainerHigh = Color(0xFFE3EAE7),
    surfaceContainerHighest = Color(0xFFDDE4E1),
    outline = Color(0xFF6F7976),
    outlineVariant = Color(0xFFBFC9C5),
    error = Color(0xFFBA1A1A),
)

private val DarkColors = darkColorScheme(
    primary = Teal80,
    onPrimary = Teal20,
    primaryContainer = Color(0xFF005045),
    onPrimaryContainer = Teal90,
    secondary = Lavender80,
    onSecondary = Color(0xFF2B2E6D),
    secondaryContainer = Color(0xFF434585),
    onSecondaryContainer = Lavender90,
    tertiary = Amber80,
    onTertiary = Color(0xFF4A2800),
    tertiaryContainer = Color(0xFF6A4300),
    onTertiaryContainer = Amber90,
    background = Color(0xFF0E1413),
    onBackground = Color(0xFFDDE4E1),
    surface = Color(0xFF0E1413),
    onSurface = Color(0xFFDDE4E1),
    surfaceVariant = Color(0xFF3F4946),
    onSurfaceVariant = Color(0xFFBFC9C5),
    surfaceContainerLowest = Color(0xFF090F0E),
    surfaceContainerLow = Color(0xFF161D1B),
    surfaceContainer = Color(0xFF1A211F),
    surfaceContainerHigh = Color(0xFF252B2A),
    surfaceContainerHighest = Color(0xFF2F3634),
    outline = Color(0xFF899390),
    outlineVariant = Color(0xFF3F4946),
    error = Color(0xFFFFB4AB),
)

private val AppTypography = Typography().let { t ->
    t.copy(
        displaySmall = t.displaySmall.copy(fontWeight = FontWeight.SemiBold),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    )
}

@Composable
fun AntiDoomTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        content = content,
    )
}

/** Тема з урахуванням налаштування «Тема оформлення». */
@Composable
fun AntiDoomThemeFor(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    AntiDoomTheme(dark, content)
}

