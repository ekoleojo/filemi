package com.shiftandchangemedia.filemi.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Minimalist palette: neutral greys with a single calm accent.
val Accent = Color(0xFF2563EB)
val IndigoPrimary = Accent
val IndigoBright = Color(0xFF8B93A1)
val EmeraldCloud = Color(0xFF2563EB)
val AmberFolder = Color(0xFF2563EB)
val CyanAccent = Color(0xFF2563EB)
val RoseDanger = Color(0xFFDC2626)
val QuietGrey = Color(0xFF8B93A1)

private val FilemiDarkColors = darkColorScheme(
    primary = Color(0xFF7AA2FF),
    onPrimary = Color(0xFF0A0A0A),
    primaryContainer = Color(0xFF1C2433),
    onPrimaryContainer = Color(0xFFE6EDFF),
    secondary = Color(0xFF9AA0A6),
    onSecondary = Color(0xFF0A0A0A),
    secondaryContainer = Color(0xFF1E1E1E),
    onSecondaryContainer = Color(0xFFE6E6E6),
    tertiary = Color(0xFF9AA0A6),
    background = Color(0xFF0E0E0F),
    onBackground = Color(0xFFEDEDED),
    surface = Color(0xFF0E0E0F),
    onSurface = Color(0xFFEDEDED),
    surfaceVariant = Color(0xFF1A1A1C),
    onSurfaceVariant = Color(0xFF9A9AA0),
    outline = Color(0xFF2A2A2D),
    error = Color(0xFFF87171),
    onError = Color(0xFF1A0505)
)

private val FilemiLightColors = lightColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEAF0FF),
    onPrimaryContainer = Color(0xFF0B1B4D),
    secondary = Color(0xFF5F6368),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF1F1F2),
    onSecondaryContainer = Color(0xFF1F1F1F),
    tertiary = Color(0xFF5F6368),
    background = Color.White,
    onBackground = Color(0xFF111111),
    surface = Color.White,
    onSurface = Color(0xFF111111),
    surfaceVariant = Color(0xFFF4F4F5),
    onSurfaceVariant = Color(0xFF6B6B70),
    outline = Color(0xFFE4E4E7),
    error = RoseDanger
)

private val FilemiTypography = Typography(
    headlineMedium = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun FilemiTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) FilemiDarkColors else FilemiLightColors,
        typography = FilemiTypography,
        content = content
    )
}
