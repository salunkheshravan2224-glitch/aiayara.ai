package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

enum class ThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System")
}

private val AiyaraDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = DeepNavyVoid,
    primaryContainer = Color(0xFF102854),
    onPrimaryContainer = SoftIce,
    secondary = NeonViolet,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF2B1859),
    onSecondaryContainer = PaleLavender,
    tertiary = ElectricBlue,
    onTertiary = Color.White,
    background = DeepNavyVoid,
    onBackground = TextPrimaryDark,
    surface = MidnightNavy,
    onSurface = TextPrimaryDark,
    surfaceVariant = Color(0xFF0F1D42),
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = DeepNavyVoid,
    surfaceContainerLow = Color(0xFF060E26),
    surfaceContainer = Color(0xFF0B1638),
    surfaceContainerHigh = Color(0xFF13224E),
    surfaceContainerHighest = Color(0xFF1B2E66),
    outline = Color(0xFF314887),
    outlineVariant = Color(0xFF1D2D5C),
    error = ErrorCoral,
    onError = Color.White,
    errorContainer = Color(0xFF3E1220),
    onErrorContainer = Color(0xFFFFD9E2)
)

private val AiyaraLightColorScheme = lightColorScheme(
    primary = RoyalBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E9FF),
    onPrimaryContainer = Color(0xFF07235C),
    secondary = DeepViolet,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEBE4FF),
    onSecondaryContainer = Color(0xFF2E1065),
    tertiary = DeepCyan,
    onTertiary = Color.White,
    background = Color(0xFFEEF5FF),
    onBackground = TextPrimaryLight,
    surface = Color(0xFFF6FAFF),
    onSurface = TextPrimaryLight,
    surfaceVariant = Color(0xFFE2EEFF),
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF4F8FF),
    surfaceContainer = Color(0xFFE6F0FF),
    surfaceContainerHigh = Color(0xFFD8E7FF),
    surfaceContainerHighest = Color(0xFFC8DCFF),
    outline = Color(0xFFAAC2F2),
    outlineVariant = Color(0xFFD2E2FC),
    error = Color(0xFFE11D48),
    onError = Color.White,
    errorContainer = Color(0xFFFFE4E6),
    onErrorContainer = Color(0xFF4C0519)
)

data class AiyaraExtendedColors(
    val isDark: Boolean,
    val orbCore: Color,
    val orbCyan: Color,
    val orbBlue: Color,
    val orbViolet: Color,
    val orbMagenta: Color,
    val ambientTop: Color,
    val ambientMid: Color,
    val ambientBottom: Color,
    val glassSurface: Color,
    val glassSurfaceHighlight: Color,
    val glassBorder: Color,
    val glassRimTop: Color,
    val glassRimBottom: Color,
    val glassNavFill: Color,
    val glassActivePill: Color,
    val glassSheen: Color,
    val success: Color,
    val warning: Color,
    val isCustomWallpaper: Boolean = false
)

private val DarkExtendedColors = AiyaraExtendedColors(
    isDark = true,
    orbCore = Color(0xFFE6FBFF),
    orbCyan = ElectricCyan,
    orbBlue = ElectricBlue,
    orbViolet = NeonViolet,
    orbMagenta = PlasmaMagenta,
    ambientTop = Color(0xFF060E2B),
    ambientMid = Color(0xFF081236),
    ambientBottom = Color(0xFF020612),
    glassSurface = Color(0x52122354),
    glassSurfaceHighlight = Color(0x38284CA0),
    glassBorder = Color(0x554FA8FF),
    glassRimTop = Color(0x99A5E8FF),
    glassRimBottom = Color(0x337C3AED),
    glassNavFill = Color(0x880B173B),
    glassActivePill = Color(0x4A22D3EE),
    glassSheen = Color(0x1EFFFFFF),
    success = SuccessEmerald,
    warning = WarningAmber
)

private val LightExtendedColors = AiyaraExtendedColors(
    isDark = false,
    orbCore = Color(0xFFFFFFFF),
    orbCyan = Color(0xFF06B6D4),
    orbBlue = Color(0xFF2563EB),
    orbViolet = Color(0xFF7C3AED),
    orbMagenta = Color(0xFFDB2777),
    ambientTop = Color(0xFFDCEBFF),
    ambientMid = Color(0xFFEBF1FF),
    ambientBottom = Color(0xFFF6F2FF),
    glassSurface = Color(0x94FFFFFF),
    glassSurfaceHighlight = Color(0xCCFFFFFF),
    glassBorder = Color(0x663B82F6),
    glassRimTop = Color(0xEEFFFFFF),
    glassRimBottom = Color(0x4D6366F1),
    glassNavFill = Color(0xB8F5F9FF),
    glassActivePill = Color(0x332563EB),
    glassSheen = Color(0x5CFFFFFF),
    success = Color(0xFF059669),
    warning = Color(0xFFD97706)
)

val LocalAiyaraColors = staticCompositionLocalOf { DarkExtendedColors }

val AiyaraShapes = Shapes(
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(30.dp),
    extraLarge = RoundedCornerShape(40.dp)
)

object AiyaraTheme {
    val extended: AiyaraExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalAiyaraColors.current
}

@Composable
fun AiyaraAiTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (darkTheme) AiyaraDarkColorScheme else AiyaraLightColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalAiyaraColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AiyaraTypography,
            shapes = AiyaraShapes,
            content = content
        )
    }
}
