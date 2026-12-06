package dev.aurora.player.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.aurora.player.domain.audio.ConnectionType
import dev.aurora.player.domain.audio.OutputDevice
import dev.aurora.player.ui.navigation.AuroraRoutes
import dev.aurora.player.ui.screens.libraryOutputBadgeLabel
import dev.aurora.player.ui.theme.AuroraColors
import dev.aurora.player.ui.theme.AuroraSpacing
import dev.aurora.player.ui.theme.AuroraType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigratedUiUnitTest {

    @Test
    fun themeTokensMatchFigmaSpecification() {
        assertEquals(Color(0xFF0D0F12), AuroraColors.Background)
        assertEquals(Color(0xFF16191F), AuroraColors.Surface)
        assertEquals(Color(0xFF20242C), AuroraColors.Elevated)
        assertEquals(Color(0xFF64E6C3), AuroraColors.Accent)
        assertEquals(Color(0xFFF2F4F8), AuroraColors.Text)
        assertEquals(Color(0xFF9CA3AF), AuroraColors.SecondaryText)
        assertEquals(Color(0xFF5D6470), AuroraColors.Disabled)
        assertEquals(Color(0xFF292E37), AuroraColors.Divider)
        assertEquals(Color(0xFFFF6B6B), AuroraColors.Error)
        assertEquals(Color(0xFFF5B942), AuroraColors.Warning)
        assertEquals(48.dp, AuroraSpacing.TouchTarget)
        assertEquals(11.sp, AuroraType.Technical.fontSize)
        assertEquals("tnum", AuroraType.Technical.fontFeatureSettings)
    }

    @Test
    fun navigationRoutesAreUniqueAndEncoded() {
        val routes = listOf(
            AuroraRoutes.LIBRARY,
            AuroraRoutes.NOW_PLAYING,
            AuroraRoutes.QUEUE,
            AuroraRoutes.PLAYLISTS,
            AuroraRoutes.SETTINGS,
            AuroraRoutes.MUSIC_FOLDERS,
            AuroraRoutes.PROFILES,
            AuroraRoutes.AUDIO_OUTPUT,
            AuroraRoutes.ABOUT,
            AuroraRoutes.SIGNAL_PATH,
            AuroraRoutes.SEARCH,
            AuroraRoutes.ONBOARDING,
            AuroraRoutes.ALBUM_DETAIL,
            AuroraRoutes.ARTIST_DETAIL,
            AuroraRoutes.TRACK_INFO
        )
        assertEquals(routes.size, routes.toSet().size)
        assertTrue(AuroraRoutes.albumDetail("Kind of Blue").startsWith("album/"))
        assertTrue(AuroraRoutes.artistDetail("Miles Davis").startsWith("artist/"))
        assertEquals("trackInfo/42", AuroraRoutes.trackInfo(42L))
    }

    @Test
    fun libraryOutputBadgeReflectsDeviceTypeTruthfully() {
        assertEquals("USB", libraryOutputBadgeLabel(OutputDevice(1, "JM7", ConnectionType.USB)))
        assertEquals("Bluetooth", libraryOutputBadgeLabel(OutputDevice(2, "Buds", ConnectionType.BLUETOOTH)))
        assertEquals("Wired", libraryOutputBadgeLabel(OutputDevice(3, "3.5mm", ConnectionType.WIRED)))
        assertEquals("Speaker", libraryOutputBadgeLabel(OutputDevice(4, "Phone", ConnectionType.SPEAKER)))
        assertEquals("Output", libraryOutputBadgeLabel(null))
    }
}
