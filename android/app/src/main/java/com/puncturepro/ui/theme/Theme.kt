package com.puncturepro.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object Brand {
    val ink = Color(0xFF0B0F14)
    val inkSoft = Color(0xFF111827)
    val panel = Color(0xFFFFFFFF).copy(alpha = 0.06f)
    val panelStrong = Color(0xFFFFFFFF).copy(alpha = 0.10f)
    val stroke = Color(0xFFFFFFFF).copy(alpha = 0.14f)
    val accent = Color(0xFF34D399)
    val accentSoft = Color(0xFF34D399).copy(alpha = 0.18f)
    val accent2 = Color(0xFF60A5FA)
    val amber = Color(0xFFFBBF24)
    val danger = Color(0xFFF87171)
    val violet = Color(0xFFA78BFA)
    val text = Color(0xFFF8FAFC)
    val muted = Color(0xFF94A3B8)
    val onAccent = Color(0xFF04130D)
}

private val DarkColors = darkColorScheme(
    primary = Brand.accent,
    onPrimary = Brand.onAccent,
    primaryContainer = Brand.accentSoft,
    onPrimaryContainer = Brand.text,
    secondary = Brand.accent2,
    onSecondary = Color(0xFF05203F),
    tertiary = Brand.amber,
    onTertiary = Color(0xFF221500),
    background = Brand.ink,
    onBackground = Brand.text,
    surface = Brand.inkSoft,
    onSurface = Brand.text,
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Brand.muted,
    outline = Brand.stroke,
    error = Brand.danger,
    onError = Color(0xFF300A0A),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF047857),
    onPrimary = Color.White,
    secondary = Color(0xFF2563EB),
    background = Color(0xFFF1F5F9),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
)

private val AppTypography = Typography(
    displaySmall = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 15.sp),
    bodyMedium = TextStyle(fontSize = 13.5.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 10.5.sp, fontWeight = FontWeight.Medium),
)

val CardShape = RoundedCornerShape(22.dp)

@Composable
fun PunctureTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = if (dark) DarkColors else DarkColors, // premium dark shop UI in both modes
        typography = AppTypography,
        shapes = MaterialTheme.shapes.copy(medium = CardShape, large = RoundedCornerShape(28.dp)),
        content = content,
    )
}
