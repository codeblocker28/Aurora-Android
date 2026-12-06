package dev.aurora.player.ui.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Test

class AuroraThemeTest {
    @Test fun approvedColorsMatchReference() {
        assertEquals(Color(0xFF0D0F12), AuroraColors.Background); assertEquals(Color(0xFF16191F), AuroraColors.Surface)
        assertEquals(Color(0xFF20242C), AuroraColors.Elevated); assertEquals(Color(0xFF64E6C3), AuroraColors.Accent)
        assertEquals(Color(0xFFF2F4F8), AuroraColors.Text); assertEquals(Color(0xFF9CA3AF), AuroraColors.SecondaryText)
        assertEquals(Color(0xFF5D6470), AuroraColors.Disabled); assertEquals(Color(0xFF292E37), AuroraColors.Divider)
        assertEquals(Color(0xFFFF6B6B), AuroraColors.Error); assertEquals(Color(0xFFF5B942), AuroraColors.Warning)
        assertEquals(AuroraColors.Accent, AuroraColors.Success)
    }
    @Test fun typographyAndTouchTargetsMatchHandoff() {
        assertEquals(24.sp, AuroraType.Display.fontSize); assertEquals(30.sp, AuroraType.Display.lineHeight)
        assertEquals(18.sp, AuroraType.Heading.fontSize); assertEquals(16.sp, AuroraType.Album.fontSize)
        assertEquals(14.sp, AuroraType.Track.fontSize); assertEquals(13.sp, AuroraType.Body.fontSize)
        assertEquals(11.sp, AuroraType.Technical.fontSize); assertEquals(0.88.sp, AuroraType.Caption.letterSpacing)
        assertEquals(48.dp, AuroraSpacing.TouchTarget)
    }
}
