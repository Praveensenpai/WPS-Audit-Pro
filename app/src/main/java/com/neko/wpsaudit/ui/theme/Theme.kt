package com.neko.wpsaudit.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neko.wpsaudit.core.util.ThemeMode

private val DarkColors = darkColorScheme(
    primary = Color(0xFF56E3C2),
    onPrimary = Color(0xFF00382E),
    primaryContainer = Color(0xFF0C5B4C),
    onPrimaryContainer = Color(0xFFB5FFEC),
    secondary = Color(0xFF7DD8FF),
    onSecondary = Color(0xFF003547),
    secondaryContainer = Color(0xFF124E63),
    onSecondaryContainer = Color(0xFFC9F0FF),
    tertiary = Color(0xFFFFD27A),
    onTertiary = Color(0xFF442B00),
    tertiaryContainer = Color(0xFF624100),
    onTertiaryContainer = Color(0xFFFFDEA1),
    background = Color(0xFF061319),
    onBackground = Color(0xFFE2F0F3),
    surface = Color(0xFF0A1C24),
    onSurface = Color(0xFFE2F0F3),
    surfaceVariant = Color(0xFF17313B),
    onSurfaceVariant = Color(0xFFB6CAD2),
    surfaceContainer = Color(0xFF0E232C),
    surfaceContainerHigh = Color(0xFF132B35),
    surfaceContainerLow = Color(0xFF0B1E26),
    outline = Color(0xFF3B5A66),
    outlineVariant = Color(0xFF223E49),
    error = Color(0xFFFF8A8A),
    onError = Color(0xFF5B0000),
    errorContainer = Color(0xFF5E1616),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFD7E9EE),
    inverseOnSurface = Color(0xFF10232B),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF006B5B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFA0F2DF),
    onPrimaryContainer = Color(0xFF00201A),
    secondary = Color(0xFF006783),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFBCE9FF),
    onSecondaryContainer = Color(0xFF001F29),
    tertiary = Color(0xFF7A5800),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDEA1),
    onTertiaryContainer = Color(0xFF271900),
    background = Color(0xFFF2F8F9),
    onBackground = Color(0xFF10212B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF10212B),
    surfaceVariant = Color(0xFFE1EDF0),
    onSurfaceVariant = Color(0xFF445D66),
    surfaceContainer = Color(0xFFF6FBFC),
    surfaceContainerHigh = Color(0xFFECF4F6),
    surfaceContainerLow = Color(0xFFFFFFFF),
    outline = Color(0xFF6E858E),
    outlineVariant = Color(0xFFC5D6DC),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    inverseSurface = Color(0xFF263238),
    inverseOnSurface = Color(0xFFECF1F3),
)

private val AppTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.5.sp,
    ),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun WpsAuditTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
