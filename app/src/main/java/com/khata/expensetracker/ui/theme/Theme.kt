package com.khata.expensetracker.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class KhataColors(
    val income: Color,
    val expense: Color,
    val incomeContainer: Color,
    val expenseContainer: Color,
    val isDark: Boolean,
    /** Saturated colours for filled buttons with white text (good contrast in both themes). */
    val incomeSolid: Color = IncomeGreen,
    val expenseSolid: Color = ExpenseCoral,
)

val LocalKhataColors = staticCompositionLocalOf {
    KhataColors(IncomeGreen, ExpenseCoral, Color(0xFFE3F6EC), Color(0xFFFDE7E7), false)
}

private val LightScheme = lightColorScheme(
    primary = Brand,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3F2E4),
    onPrimaryContainer = Color(0xFF00382A),
    secondary = Color(0xFF3F6656),
    secondaryContainer = Color(0xFFDCEBE4),
    onSecondaryContainer = Color(0xFF13241D),
    tertiary = Color(0xFFB7791F),
    background = LightBg,
    onBackground = Color(0xFF151A18),
    surface = LightSurface,
    onSurface = Color(0xFF151A18),
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = Color(0xFF55615C),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFF0F3F2),
    surfaceContainerHighest = Color(0xFFE8EDEB),
    outline = Color(0xFFC3CCC8),
    outlineVariant = Color(0xFFE1E6E4),
    error = ExpenseCoral,
)

private val DarkScheme = darkColorScheme(
    primary = BrandLight,
    onPrimary = Color(0xFF00382A),
    primaryContainer = Color(0xFF0E5A41),
    onPrimaryContainer = Color(0xFFC9F3E1),
    secondary = Color(0xFFA9CEBE),
    secondaryContainer = Color(0xFF2B3D36),
    onSecondaryContainer = Color(0xFFDCEBE4),
    tertiary = Color(0xFFF4BF6B),
    background = DarkBg,
    onBackground = Color(0xFFE4EAE7),
    surface = DarkSurface,
    onSurface = Color(0xFFE4EAE7),
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = Color(0xFFA9B5B0),
    surfaceContainer = DarkSurface,
    surfaceContainerLow = DarkSurface,
    surfaceContainerHigh = Color(0xFF202925),
    surfaceContainerHighest = Color(0xFF2A3430),
    outline = Color(0xFF4A5652),
    outlineVariant = Color(0xFF2E3834),
    error = ExpenseCoralDarkTheme,
)

@Composable
fun KhataTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    val colors = if (darkTheme)
        KhataColors(IncomeGreenDarkTheme, ExpenseCoralDarkTheme, Color(0xFF173A2A), Color(0xFF45201F), true)
    else
        KhataColors(IncomeGreen, ExpenseCoral, Color(0xFFE3F6EC), Color(0xFFFDE7E7), false)
    CompositionLocalProvider(LocalKhataColors provides colors) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            typography = Typography,
            content = content,
        )
    }
}
