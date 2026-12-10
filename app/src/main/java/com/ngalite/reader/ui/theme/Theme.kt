package com.ngalite.reader.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val BrandBlue = Color(0xFF3B6EA5)
val WarmPaper = Color(0xFFF6F6F8)
val Ink = Color(0xFF1B1B1F)

private val LightColors = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE8F7),
    onPrimaryContainer = Color(0xFF0F2A45),
    secondary = Color(0xFF5E6B7A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3E8EF),
    onSecondaryContainer = Color(0xFF1B2530),
    tertiary = Color(0xFF4C7A6B),
    background = WarmPaper,
    onBackground = Ink,
    surface = Color(0xFFFFFFFF),
    onSurface = Ink,
    surfaceVariant = Color(0xFFEFEFF3),
    onSurfaceVariant = Color(0xFF5A5D66),
    outline = Color(0xFFD9D9E0),
    outlineVariant = Color(0xFFE7E7EC),
    error = Color(0xFFB3261E),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8FBFEA),
    onPrimary = Color(0xFF0B2238),
    primaryContainer = Color(0xFF23425F),
    onPrimaryContainer = Color(0xFFD6E7FA),
    secondary = Color(0xFFAFC0D2),
    onSecondary = Color(0xFF1B2A3A),
    secondaryContainer = Color(0xFF2A3A4A),
    onSecondaryContainer = Color(0xFFDCE7F2),
    tertiary = Color(0xFF92C3B0),
    background = Color(0xFF0F1115),
    onBackground = Color(0xFFD5D8DE),
    surface = Color(0xFF171A1F),
    onSurface = Color(0xFFD5D8DE),
    surfaceVariant = Color(0xFF242830),
    onSurfaceVariant = Color(0xFFAEB4BE),
    outline = Color(0xFF3A3F47),
    outlineVariant = Color(0xFF2A2E35),
    error = Color(0xFFFFB4AB),
)

private val NgaTypography = Typography(
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 23.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 21.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 27.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = 12.5.sp, lineHeight = 19.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp),
    labelMedium = TextStyle(fontSize = 12.sp),
    labelSmall = TextStyle(fontSize = 11.sp),
)

private val NgaShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun NgaLiteTheme(
    darkTheme: Boolean,
    fontScale: Float = 1f,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val safeScale = fontScale.coerceIn(0.85f, 1.4f)
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale * safeScale),
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = NgaTypography,
            shapes = NgaShapes,
            content = content,
        )
    }
}
