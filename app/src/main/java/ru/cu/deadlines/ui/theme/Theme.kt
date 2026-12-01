package ru.cu.deadlines.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Палитра повторяет фирменные цвета LMS: тёплый красно-оранжевый акцент и почти чёрные поверхности.
private val CuAccent = Color(0xFFE63F07)
private val CuAccentDark = Color(0xFFFF6A3D)

private val LightColors = lightColorScheme(
    primary = CuAccent,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE4D9),
    onPrimaryContainer = Color(0xFF3B1300),
    secondary = Color(0xFF3D3D3D),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFFCFCFD),
    onBackground = Color(0xFF141414),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF141414),
    surfaceVariant = Color(0xFFF2F3F5),
    onSurfaceVariant = Color(0xFF4A4F55),
    outline = Color(0xFFD5D8DD),
    outlineVariant = Color(0xFFE6E8EB),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
)

private val DarkColors = darkColorScheme(
    primary = CuAccentDark,
    onPrimary = Color(0xFF241000),
    primaryContainer = Color(0xFF5A2109),
    onPrimaryContainer = Color(0xFFFFDBCA),
    secondary = Color(0xFFB0B0B0),
    onSecondary = Color(0xFF1A1A1A),
    background = Color(0xFF06090F),
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF141414),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF1F1F1F),
    onSurfaceVariant = Color(0xFFB6BBC2),
    outline = Color(0xFF3A3F46),
    outlineVariant = Color(0xFF2A2A2A),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

private val Base = Typography()

private val CuTypography = Typography(
    displaySmall = Base.displaySmall.copy(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineSmall = Base.headlineSmall.copy(
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.Medium, fontSize = 17.sp, lineHeight = 24.sp),
    bodyLarge = Base.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = Base.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp),
    labelLarge = Base.labelLarge.copy(fontWeight = FontWeight.Medium, fontSize = 14.sp),
    labelMedium = Base.labelMedium.copy(fontSize = 12.sp, letterSpacing = 0.4.sp),
)

val NumericStyle = TextStyle(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold)

@Composable
fun CuDeadlinesTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = CuTypography,
        content = content,
    )
}
