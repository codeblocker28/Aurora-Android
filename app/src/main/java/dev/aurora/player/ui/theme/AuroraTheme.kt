package dev.aurora.player.ui.theme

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

/**
 * Authoritative Aurora color tokens matching the Figma design system.
 */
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
    val SelectedContainer = Accent.copy(alpha = 0.12f)
    val AccentBorder = Accent.copy(alpha = 0.30f)
    val WarningContainer = Warning.copy(alpha = 0.14f)
    val WarningBorder = Warning.copy(alpha = 0.35f)
    val ErrorContainer = Error.copy(alpha = 0.14f)
    val ErrorBorder = Error.copy(alpha = 0.35f)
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

/**
 * Aurora typography scale using system SansSerif and Monospace (tnum for audio telemetry & timestamps).
 */
object AuroraType {
    private val sans = FontFamily.SansSerif
    private val mono = FontFamily.Monospace

    val Display = TextStyle(
        fontFamily = sans,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.24).sp
    )
    val Heading = TextStyle(
        fontFamily = sans,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    )
    val Album = TextStyle(
        fontFamily = sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    )
    val Track = TextStyle(
        fontFamily = sans,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp
    )
    val Body = TextStyle(
        fontFamily = sans,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    )
    val Technical = TextStyle(
        fontFamily = mono,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum"
    )
    val TechnicalMedium = TextStyle(
        fontFamily = mono,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum"
    )
    val Caption = TextStyle(
        fontFamily = sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.88.sp
    )
}

val AuroraShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private val AuroraDarkColorScheme = darkColorScheme(
    primary = AuroraColors.Accent,
    onPrimary = AuroraColors.Background,
    primaryContainer = AuroraColors.SelectedContainer,
    onPrimaryContainer = AuroraColors.Accent,
    background = AuroraColors.Background,
    onBackground = AuroraColors.Text,
    surface = AuroraColors.Surface,
    onSurface = AuroraColors.Text,
    surfaceVariant = AuroraColors.Elevated,
    onSurfaceVariant = AuroraColors.SecondaryText,
    outline = AuroraColors.Divider,
    error = AuroraColors.Error,
    onError = AuroraColors.Background
)

private val AuroraTypography = Typography(
    displaySmall = AuroraType.Display,
    headlineSmall = AuroraType.Heading,
    titleLarge = AuroraType.Heading,
    titleMedium = AuroraType.Album,
    titleSmall = AuroraType.Track,
    bodyMedium = AuroraType.Body,
    bodySmall = AuroraType.Technical,
    labelSmall = AuroraType.Caption
)

@Composable
fun AuroraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AuroraDarkColorScheme,
        typography = AuroraTypography,
        shapes = AuroraShapes,
        content = content
    )
}
