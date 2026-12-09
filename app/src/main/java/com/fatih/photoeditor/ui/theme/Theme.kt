package com.fatih.photoeditor.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Dark Professional palette. */
object PP {
    val Charcoal = Color(0xFF111214)
    val Canvas = Color(0xFF0A0B0C)
    val Panel = Color(0xFF1B1D20)
    val PanelHigh = Color(0xFF26292D)
    val Lime = Color(0xFFB4F000)
    val OnLime = Color(0xFF0E1100)
    val Text = Color(0xFFECEEF1)
    val TextDim = Color(0xFF8E959D)
    val Outline = Color(0xFF33373C)
    val Error = Color(0xFFFF6B6B)
}

private val Scheme = darkColorScheme(
    primary = PP.Lime,
    onPrimary = PP.OnLime,
    secondary = PP.Lime,
    onSecondary = PP.OnLime,
    secondaryContainer = Color(0xFF2B3608),
    onSecondaryContainer = PP.Lime,
    background = PP.Charcoal,
    onBackground = PP.Text,
    surface = PP.Panel,
    onSurface = PP.Text,
    surfaceVariant = PP.PanelHigh,
    onSurfaceVariant = PP.TextDim,
    outline = PP.Outline,
    outlineVariant = PP.Outline,
    error = PP.Error,
)

private val AppTypography = Typography(
    headlineLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 38.sp, letterSpacing = (-0.5).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 1.4.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.3.sp),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun PhotoEditorTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = AppTypography, shapes = AppShapes, content = content)
}
