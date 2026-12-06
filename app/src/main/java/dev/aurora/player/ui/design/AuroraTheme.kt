package dev.aurora.player.ui.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object AuroraColors {
    val Background = Color(0xFF0D0F12)
    val Surface = Color(0xFF16191F)
    val Elevated = Color(0xFF20242C)
    val Accent = Color(0xFF64E6C3)
    val Text = Color(0xFFF2F4F8)
    val SecondaryText = Color(0xFF9CA3AF)
    val Disabled = Color(0xFF5D6470)
    val Divider = Color(0xFF292E37)
    val Error = Color(0xFFFF6B6B)
    val Warning = Color(0xFFF5B942)
    val Success = Accent
    val Selected = Accent
    val SelectedContainer = Accent.copy(alpha = .12f)
}

object AuroraSpacing {
    val Tiny = 2.dp
    val Compact = 4.dp
    val Small = 8.dp
    val Medium = 16.dp
    val Large = 24.dp
    val ExtraLarge = 32.dp
    val TouchTarget = 48.dp
    val Divider = 1.dp
    val CardElevation = 0.dp
}

object AuroraType {
    private val sans = FontFamily.SansSerif
    val Display = TextStyle(fontFamily = sans, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.24).sp)
    val Heading = TextStyle(fontFamily = sans, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp)
    val Album = TextStyle(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp)
    val Track = TextStyle(fontFamily = sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp)
    val Body = TextStyle(fontFamily = sans, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp)
    val Technical = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 16.sp)
    // Callers supply localized uppercase text; typography itself must not change content.
    val Caption = TextStyle(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.88.sp)
}

val AuroraShapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp))
private val AuroraScheme = darkColorScheme(primary = AuroraColors.Accent, onPrimary = AuroraColors.Background,
    background = AuroraColors.Background, onBackground = AuroraColors.Text, surface = AuroraColors.Surface,
    onSurface = AuroraColors.Text, surfaceVariant = AuroraColors.Elevated, onSurfaceVariant = AuroraColors.SecondaryText,
    outline = AuroraColors.Divider, error = AuroraColors.Error, onError = AuroraColors.Background)
private val AuroraTypography = Typography(displaySmall = AuroraType.Display, headlineSmall = AuroraType.Heading,
    titleLarge = AuroraType.Heading, titleMedium = AuroraType.Album, titleSmall = AuroraType.Track,
    bodyMedium = AuroraType.Body, bodySmall = AuroraType.Technical, labelSmall = AuroraType.Caption)

@Composable
fun AuroraTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AuroraScheme, typography = AuroraTypography, shapes = AuroraShapes, content = content)
}
