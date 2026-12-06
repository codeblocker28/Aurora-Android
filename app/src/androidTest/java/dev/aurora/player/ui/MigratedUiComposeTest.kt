package dev.aurora.player.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import dev.aurora.player.BuildConfig
import dev.aurora.player.domain.audio.ConnectionType
import dev.aurora.player.domain.audio.FidelityStatus
import dev.aurora.player.domain.audio.OutputDevice
import dev.aurora.player.domain.audio.SignalPath
import dev.aurora.player.domain.audio.SourceFormat
import dev.aurora.player.playback.PlaybackSnapshot
import dev.aurora.player.ui.components.AuroraShellBottomBar
import dev.aurora.player.ui.navigation.AuroraRoutes
import dev.aurora.player.ui.screens.AudioProfilesScreen
import dev.aurora.player.ui.screens.AudioSignalPathScreen
import dev.aurora.player.ui.screens.SettingsScreen
import dev.aurora.player.ui.theme.AuroraTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MigratedUiComposeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun shellBottomBarRendersFourTabsAndMiniPlayer() {
        var selectedRoute = ""
        val state = AuroraUiState(
            playback = PlaybackSnapshot(
                hasCurrentItem = true,
                currentTitle = "Aja",
                currentArtist = "Steely Dan",
                durationMs = 477_000L,
                positionMs = 120_000L,
                canPlayPause = true
            )
        )

        composeRule.setContent {
            AuroraTheme {
                AuroraShellBottomBar(
                    state = state,
                    selectedTab = AuroraRoutes.LIBRARY,
                    onTogglePlayPause = {},
                    onSkipNext = {},
                    onSelectTab = { selectedRoute = it },
                    showMiniPlayer = true
                )
            }
        }

        composeRule.onNodeWithText("Library").assertIsDisplayed()
        composeRule.onNodeWithText("Now Playing").assertIsDisplayed()
        composeRule.onNodeWithText("Queue").assertIsDisplayed()
        composeRule.onNodeWithText("Playlists").assertIsDisplayed()
        composeRule.onNodeWithTag("mini-player").assertIsDisplayed()

        composeRule.onNodeWithText("Queue").performClick()
        assertEquals(AuroraRoutes.QUEUE, selectedRoute)
    }

    @Test
    fun signalPathScreenReportsTruthfulStandardAndUnverifiedHardware() {
        val path = SignalPath(
            source = SourceFormat(container = "FLAC", codec = "audio/flac", sampleRateHz = 96_000, bitDepth = 24, channels = 2),
            output = OutputDevice(id = 12, name = "JCALLY JM7", type = ConnectionType.USB),
            availableOutputs = listOf(OutputDevice(id = 12, name = "JCALLY JM7", type = ConnectionType.USB)),
            fidelity = FidelityStatus.STANDARD,
            limitation = "Connected USB audio route. Direct USB transport is not implemented or hardware-validated."
        )

        composeRule.setContent {
            AuroraTheme {
                AudioSignalPathScreen(path = path, back = {})
            }
        }

        composeRule.onNodeWithText("Hardware Bit-Perfect Status").assertIsDisplayed()
        composeRule.onNodeWithText("STANDARD").assertIsDisplayed()
        composeRule.onNodeWithText("Connected USB audio route. Direct USB transport is not implemented or hardware-validated.").assertIsDisplayed()
        composeRule.onNodeWithText("BIT_PERFECT_VERIFIED").assertDoesNotExist()
    }

    @Test
    fun audioProfilesKeepsPureUnavailable() {
        composeRule.setContent {
            AuroraTheme {
                AudioProfilesScreen(back = {})
            }
        }

        composeRule.onNodeWithText("Standard").assertIsDisplayed()
        composeRule.onNodeWithText("Pure").assertIsDisplayed()
        composeRule.onNodeWithText("Unavailable: no distinct verified processing path").assertIsDisplayed()
    }

    @Test
    fun settingsScreenRespectsBuildConfigDebugGating() {
        composeRule.setContent {
            AuroraTheme {
                SettingsScreen(back = {}, navigate = {})
            }
        }

        composeRule.onNodeWithText("Music folders").assertIsDisplayed()
        composeRule.onNodeWithText("Audio profiles").assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Native FLAC Playback"))
        composeRule.onNodeWithText("Native FLAC Playback").assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Audio Signal Path"))
        composeRule.onNodeWithText("Audio Signal Path").assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("About Aurora"))
        composeRule.onNodeWithText("About Aurora").assertIsDisplayed()

        if (BuildConfig.DEBUG) {
            composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Diagnostics"))
            composeRule.onNodeWithText("Diagnostics").assertIsDisplayed()
        } else {
            composeRule.onNodeWithText("Diagnostics").assertDoesNotExist()
        }
    }
}
